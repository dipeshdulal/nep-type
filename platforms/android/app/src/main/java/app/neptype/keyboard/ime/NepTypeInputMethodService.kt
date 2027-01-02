package app.neptype.keyboard.ime

import android.Manifest
import android.app.KeyguardManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import app.neptype.keyboard.BuildConfig
import app.neptype.keyboard.app.MainActivity
import app.neptype.keyboard.app.MyWordsActivity
import app.neptype.keyboard.app.MicPermissionActivity
import app.neptype.keyboard.core.EnglishWord
import app.neptype.keyboard.core.LineState
import app.neptype.keyboard.core.InputSession
import app.neptype.keyboard.core.SwipeChoice
import app.neptype.keyboard.core.SwipeKey
import app.neptype.keyboard.core.KeyboardDays
import app.neptype.keyboard.core.KeyboardUse
import app.neptype.keyboard.core.KeyboardSettings
import app.neptype.keyboard.core.OneHanded
import app.neptype.keyboard.core.LearnedChoices
import app.neptype.keyboard.core.MyWords
import app.neptype.keyboard.core.SharedEngine
import app.neptype.keyboard.core.Shortcuts
import app.neptype.keyboard.core.UpdateNotice
import app.neptype.keyboard.core.TouchedWord
import app.neptype.keyboard.core.Transliterator
import app.neptype.keyboard.core.TypingLanguage
import app.neptype.keyboard.core.VoiceDictationNotes
import app.neptype.keyboard.core.WordReport
import app.neptype.keyboard.ui.KeyboardColors
import app.neptype.keyboard.ui.dp
import app.neptype.keyboard.ui.dpf
import app.neptype.keyboard.voice.MicCapture
import app.neptype.keyboard.voice.VoiceProcess
import app.neptype.keyboard.voice.VoiceState
import java.util.concurrent.Executors
import kotlin.math.sign

/**
 * Offline Nepali keyboard, a port of the iPhone keyboard.
 *
 * The keys are created once and kept on screen. A keystroke crosses into the engine
 * once, then only what changed is redrawn. All language decisions are made by the
 * shared Rust engine; this class owns the editor, shortcuts and safety guards.
 */
/** Private IME option the app sets on its typing pad, which converts the Roman text itself. */
const val ROMAN_INPUT_OPTION = "app.neptype.romanInput"

/** Replacing the English word before the caret with its emoji, and the space to write after it. */
data class EnglishEmojiReplacement(val typed: String, val space: String)

/**
 * A word inserted by a swipe, with other choices while the caret stays right after it. [before] is
 * the session right before the word, for another choice in its place; null in English mode.
 */
private class SwipedWord(val choice: SwipeChoice, val others: List<SwipeChoice>, val before: InputSession?, val generation: Int) {
    val word = choice.text
    val alternatives = others.map { it.text }
    var page = 0
    var seen = false
    /** The caret after it, once the app restarted the field after our edit. */
    var restartedAt: Int? = null
}

class NepTypeInputMethodService : InputMethodService(), KeyboardView.Listener {
    private enum class Shift { AUTOMATIC, ON, OFF, LOCKED }
    private enum class Page { LETTERS, SYMBOLS, MORE_SYMBOLS, EXTRA_LETTERS }

    private lateinit var prefs: SharedPreferences
    private lateinit var keyboardDays: KeyboardDays
    private lateinit var updateNotice: UpdateNotice
    private val handler = Handler(Looper.getMainLooper())

    // Typing state
    /**
     * The word being typed, with every letter converted. Reading it waits for letters still being
     * converted, so Space or a suggestion never acts on an older word. Code that runs on every
     * letter reads [isComposing], [shownText] and [convertedSession] instead, which never wait.
     */
    private var session: InputSession
        get() { finishConversion(); return convertedSession }
        set(value) { pending.clear(); convertedSession = value }
    /** The word as last converted, without the letters in [pending]. */
    private var convertedSession = InputSession()
    private val pending = PendingLetters(
        converter, { handler.post(it) }, { convertedSession.copy() },
        { word, letters -> word.also { it.append(letters) } }, ::showConversion,
    )
    private val isComposing get() = !pending.isEmpty || convertedSession.isComposing
    /** What the text field shows for the word. */
    private val shownText get() = if (pending.isEmpty) convertedSession.composingText else convertedSession.roman + pending.letters
    private var mode = TypingMode.NEPALI
    /** The keys type Nepali letters themselves, with no Roman conversion. */
    private val typesDirectly get() = mode == TypingMode.TRADITIONAL && !literalField
    private var shift = Shift.AUTOMATIC
    private var lastShiftTap = 0L
    private var page = Page.LETTERS
    /** The field the input view last started for, and when a key was last pressed; see [InputRestart]. */
    private var pageField: InputRestart.Field? = null
    private var lastKeyAt: Long? = null
    private var orderedCandidates: List<String> = emptyList()
    /** Whole words for the unfinished letters. Only a tap writes one, never Space. */
    private var completions: List<String> = emptyList()
    /** The emoji the word Space would write names, shown after its spellings. */
    private var suggestedEmoji: String? = null
    /** The last word looked up and its emoji, so a redraw does not ask the engine again. */
    private var emojiLookup: Pair<String, String?>? = null
    private val glyphs = android.graphics.Paint()
    /** Counts changes to the word being typed, so an answer for older letters is dropped. */
    @Volatile private var completionRequest = 0
    /** The last completion tapped, and the session before it, while the caret stays beside the word. */
    private var tapped: TappedCompletion? = null
    private var sessionBeforeTap: InputSession? = null
    private var candidatePage = 0
    /** A spelling picked by paging. Null means the first suggestion is accepted. */
    private var pagedChoice: String? = null
    /** A suggestion tap added the space after its word. */
    private var automaticSpace = false
    private var lastSpaceTap = 0L
    /** A finished word the caret touches, with other spellings for it. */
    private var caretWord: WordAtCaret? = null
    private var caretChoices: List<String> = emptyList()
    /** The word being typed continues one already in the text, and more text follows it. */
    private var textFollowsWord = false
    /** A finished word right after the one being typed, and the two read as one word. */
    private var joinedAfter: String? = null
    private var joinedValue: String? = null
    /** English mode: the word right before the caret and words to replace it with. */
    private var englishWord: EnglishWord? = null
    private var swiped: SwipedWord? = null
    /** A word a swipe wrote by itself, and its field. Going on to the next key or swipe says it was right. */
    private var swipedUse: Pair<SwipeChoice, Int>? = null
    @Volatile private var swipeRequest = 0
    private val swipeWarmed = HashSet<TypingLanguage>()
    private val swipeWarmPending = HashSet<TypingLanguage>()
    private var swipeStartInputGeneration = 0
    private var swipeStartMode = TypingMode.NEPALI
    private var swipeEligible = false
    private var selectionActive = false
    /** Nepali + EN: the optional English correction lookup for the Roman word being typed. */
    private var nepaliLookup: EnglishWord? = null
    /** The safe correction the next boundary will apply, when Auto-correct English is on. */
    private var pendingCorrection: PendingCorrection? = null
    /** English mode's owned word kept in pre-commit composing text while autocorrect is on. */
    private var englishComposition = ""
    private var englishBaseBefore = ""
    /** Restored typed words that must not be auto-corrected again in this session. */
    private val suppressedCorrections = HashSet<String>()
    private val lineParity = LineParityTracker()
    private var pendingCancelled = false
    private var pendingPaged = false
    private var pendingPagedCorrection: String? = null
    /** "।", with any space before it, and "." while the caret is right after one of them, the written one first. */
    private var fullStopChoices: List<String> = emptyList()
    private val engine = Transliterator()
    private var pendingCursor = 0
    private var pendingLines = 0
    private var cursorStepping = false
    private var cursorEnding = false
    private var lastCursorStep = 0L
    /** Roman typed for words committed this session. Memory only, never stored. */
    private val typedRoman = HashMap<String, String>()
    /**
     * Learned word choices. The engine owns the rule and the order; this only stores its
     * table on the phone. The two older maps are imported once, then removed.
     */
    private lateinit var learned: LearnedChoices
    /** The person's own words. The app saves to the same list, so the keyboard follows its changes. */
    private lateinit var myWords: MyWords
    private lateinit var myWordsPrefs: SharedPreferences
    private val myWordsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> loadMyWords() }

    /** The person's shortcuts, read when the list or the day changes and never on a key. */
    private lateinit var shortcuts: Shortcuts
    private lateinit var shortcutPrefs: SharedPreferences
    private val shortcutsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> shortcuts.load(); updateKeyboard() }
    private val shortcutEdge = ShortcutEdge()

    // Ownership of the composing word
    private var inputGeneration = 0
    private var compositionGeneration = -1
    private var lastOwnEdit = Long.MIN_VALUE / 2
    private var literalField = false
    private var emojiAllowed = false
    private var shortcutsAllowed = false
    private var rawKeyField = false
    private var editorInfo: EditorInfo? = null

    // Views
    private var root: FrameLayout? = null
    private var keyboard: KeyboardView? = null

    // MARK: Paste the last copy (#208). The text stays in memory only, never in logs or storage.
    private var clipboard: ClipboardManager? = null
    /** The offered clip's timestamp, and its text on one line (null for a sensitive clip). */
    private val pasteOffer = PasteOffer.Lifecycle()
    private val clipChanged = ClipboardManager.OnPrimaryClipChangedListener { refreshPasteOffer(); updateKeyboard() }
    private val clipExpired = Runnable { refreshPasteOffer(); updateKeyboard() }
    private var colors: KeyboardColors? = null
    private var dark: Boolean? = null
    private lateinit var pages: Map<Page, List<List<Key>>>
    /** The letter keys of Traditional, and its letters page with Shift and Delete. */
    private lateinit var directLetters: List<List<Key>>
    private lateinit var directRows: List<List<Key>>
    private lateinit var numberRow: List<Key>
    private var showsNumberRow = false
    private lateinit var numbersKey: Key
    private lateinit var emojiKey: Key
    private lateinit var shiftKey: Key
    private lateinit var moreSwitchKey: Key
    private lateinit var commaKey: Key
    private lateinit var stopKey: Key
    private lateinit var actionKey: Key
    private var globeShown: Boolean? = null
    /** Android draws navigation buttons under the keyboard, with its own switch-keyboard button. */
    private var systemSwitcher = false
    private var bottomRow: List<Key> = emptyList()
    private var shownPage: Page? = null
    private var shownDirect = false
    private var keypadKind: KeypadKind? = null
    private var keypadPage = KeypadPage.NUMBER
    private var numberPasswordField = false
    private var shownKeypad: Triple<KeypadKind, KeypadPage, Boolean>? = null
    private val keypadPages = HashMap<Triple<KeypadKind, KeypadPage, Boolean>, List<List<Key>>>()
    private var shownUppercase: Boolean? = null
    private var candidatePanel: CandidatePanel? = null
    private var emojiPanel: EmojiPanel? = null
    private var settingsPanel: SettingsPanel? = null
    private var addWordPanel: AddWordPanel? = null
    private var voicePanel: VoicePanel? = null
    private val panelOpen get() = emojiPanel != null || settingsPanel != null || addWordPanel != null || voicePanel != null
    private var deleting = false
    private var deletedWhileHeld = false
    // A slide left from Delete: where the caret was, the text before it, and the words selected
    private var sliding = false
    /** The word being typed when the slide let it go, and the Roman shown for it, to pick it up again. */
    private var slidWord: Pair<InputSession, String>? = null
    private var slidEnglish = ""
    private var swipeCaret = -1
    private var swipeBefore = ""
    private var swipeWords = 0
    private var deleteRepeatAt = 0L
    private val deleteRepeat = object : Runnable {
        override fun run() {
            if (!deleting) return
            deletedWhileHeld = true
            deleteKey()
            val now = SystemClock.uptimeMillis()
            deleteRepeatAt = maxOf(deleteRepeatAt + DELETE_REPEAT_INTERVAL, now)
            handler.postAtTime(this, deleteRepeatAt)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // The keyboard can run before the phone is first unlocked, so its settings live in
        // device storage. Android then skips its "can't start until you unlock" note at setup.
        val storage = createDeviceProtectedStorageContext()
        runCatching { storage.moveSharedPreferencesFrom(this, PREFS) }
        prefs = storage.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        KeyTaps.load(this)
        KeyPreview.load(this)
        keyboardDays = KeyboardDays(this)
        updateNotice = UpdateNotice(this)
        learned = LearnedChoices(prefs, LEARNED, savedKey = SPELLINGS, pendingKey = PENDING_SPELLINGS)
        InputSession.learned = learned.preferences
        myWordsPrefs = MyWords.preferences(this)
        myWords = MyWords(myWordsPrefs).also { it.load() }
        myWordsPrefs.registerOnSharedPreferenceChangeListener(myWordsChanged)
        shortcutPrefs = Shortcuts.preferences(this)
        shortcuts = Shortcuts(shortcutPrefs).also { it.load() }
        shortcutPrefs.registerOnSharedPreferenceChangeListener(shortcutsChanged)
        InputSession.purnabiramSpace = KeyboardSettings.purnabiramSpace(prefs)
        useMode(savedMode)
        clipboard = getSystemService(ClipboardManager::class.java)?.also { it.addPrimaryClipChangedListener(clipChanged) }
        // Load dictionary data before the first key rather than during it.
        background.execute { runCatching { InputSession().append("namaste") } }
    }

    // MARK: - Saved choices

    /** The mode last picked: a new keyboard starts in it. Literal fields never change it. */
    private val savedMode get() = TypingMode.ofSaved(prefs.getBoolean(ENGLISH, false), prefs.getString(NEPALI_MODE, null))

    private fun useMode(mode: TypingMode) {
        this.mode = mode
        session.setLanguage(mode.language)
    }

    // MARK: - Views

    /** Prepares the word lists of the typing mode once, in the background. */
    private fun warmSwipeLayout(view: KeyboardView) {
        val language = convertedSession.language
        if (!swipeEligible || language in swipeWarmed || language in swipeWarmPending) return
        val keys = view.letterKeys()
        if (keys.isEmpty()) return
        swipeWarmPending += language
        background.execute {
            val start = SystemClock.elapsedRealtimeNanos()
            val ready = runCatching { engine.swipeWarm(keys, language) }.getOrDefault(false)
            if (BuildConfig.DEBUG) {
                val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                android.util.Log.d("NepTypeSwipe", "warm %.2f ms ready=%s".format(ms, ready))
            }
            handler.post {
                swipeWarmPending -= language
                if (ready) swipeWarmed += language
            }
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        // Turning the phone makes a new view and does not end the input: nothing would show that the microphone is on.
        leaveVoice()
        val isDark = KeyboardColors.isDark(this)
        val palette = KeyboardColors(isDark, this)
        colors = palette
        dark = isDark
        buildKeys()
        val view = KeyboardView(this, KeyDecoder(dpf(3f))).also {
            it.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                if (right - left > 0 && bottom - top > 0) warmSwipeLayout(it)
            }
        }
        view.listener = this
        view.colors = palette
        keyboard = view
        showsNumberRow = savedNumberRow && numberRowFits
        view.showsNumberRow = showsNumberRow
        view.oneHanded = KeyboardSettings.oneHanded(prefs)
        val frame = FrameLayout(this)
        frame.setBackgroundColor(palette.background)
        frame.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // Keep the keys above the gesture bar or navigation buttons.
        frame.setOnApplyWindowInsetsListener { v, insets ->
            // The tappable inset covers the hide and switch-keyboard buttons Android draws under a keyboard.
            val bottom = if (Build.VERSION.SDK_INT >= 30)
                insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement()).bottom
            else @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            // Navigation buttons are 48dp tall. The gesture bar alone is shorter and has no switch button.
            val switcher = Build.VERSION.SDK_INT >= 30 && insets.getInsets(WindowInsets.Type.navigationBars() or
                WindowInsets.Type.tappableElement() or WindowInsets.Type.captionBar()).bottom >= dp(40)
            if (switcher != systemSwitcher) { systemSwitcher = switcher; v.post { updateKeyboard() } }
            view.spaceBelow = bottom
            if (v.paddingBottom != bottom) {
                v.setPadding(0, 0, 0, bottom)
                // On first show the window is already sized without this padding, which would
                // leave the bottom row under the gesture bar. A later pass resizes it.
                v.post { v.requestLayout() }
            }
            insets
        }
        root = frame
        globeShown = null
        shownPage = null
        shownKeypad = null
        keypadPages.clear()
        shownUppercase = null
        matchNavigationButtons(isDark)
        updateKeyboard()
        return frame
    }

    /** Android's hide and switch-keyboard buttons are white unless the keyboard says it is light. */
    private fun matchNavigationButtons(dark: Boolean) {
        val window = window?.window ?: return
        // The strip Android adds for contrast would wash the buttons out on our own background.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 30) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else light, light)
        } else @Suppress("DEPRECATION") {
            val light = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val flags = window.decorView.systemUiVisibility
            window.decorView.systemUiVisibility = if (dark) flags and light.inv() else flags or light
        }
    }

    private fun buildKeys() {
        fun character(value: String, size: Float) = Key(value, Key.Kind.CHARACTER, value).also { it.textSize = size }
        fun direct(value: String, size: Float) = NepaliKeyLayout.keycap(value).let { Key(it, Key.Kind.CHARACTER, it) }.also { it.output = value; it.textSize = size }
        fun rows(page: Page, rows: List<List<Key>>): List<List<Key>> = rows.mapIndexed { index, row ->
            val keys = ArrayList(row)
            if (index != 2) return@mapIndexed keys
            val leading = when (page) {
                Page.LETTERS -> shiftKey
                Page.SYMBOLS -> Key("=\\<", Key.Kind.IMMEDIATE, "More symbols", "more-symbols").also { it.textSize = 17f }
                Page.MORE_SYMBOLS -> Key("?123", Key.Kind.IMMEDIATE, "Basic symbols", "basic-symbols").also { it.textSize = 17f; moreSwitchKey = it }
                Page.EXTRA_LETTERS -> Key("?१२३", Key.Kind.IMMEDIATE, "Basic symbols", "basic-symbols").also { it.textSize = 17f }
            }
            leading.style = Key.Style.FUNCTION
            keys.add(0, leading)
            keys.add(Key("", Key.Kind.DELETE, "Delete", "delete").also { it.icon = Icon.DELETE; it.iconSize = 28f; it.style = Key.Style.FUNCTION })
            keys
        }
        fun characters(size: Float, vararg rows: String) = rows.map { row -> row.map { character(it.toString(), size) } }
        shiftKey = Key("", Key.Kind.IMMEDIATE, "Shift", "shift").also { it.icon = Icon.SHIFT; it.iconSize = 28f }
        pages = mapOf(
            // Gboard's letter size, in Roboto: smaller on the letter pages so capital letters clear the digit hints.
            Page.LETTERS to rows(Page.LETTERS, characters(22f, "qwertyuiop", "asdfghjkl", "zxcvbnm")),
            // Gboard's symbol pages: ?123 holds numbers and common marks, =\< the rest.
            Page.SYMBOLS to rows(Page.SYMBOLS, characters(24f, "1234567890", "@#\$_&-+()/", "*\"':;!?")),
            Page.MORE_SYMBOLS to rows(Page.MORE_SYMBOLS, characters(24f, "~`|•√π÷×§Δ", "£¢€¥^°={}\\", "%©®™✓[]")),
            Page.EXTRA_LETTERS to rows(Page.EXTRA_LETTERS, NepaliKeyLayout.extra.map { row -> row.map { direct(it, 22f) } }),
        )
        directLetters = NepaliKeyLayout.letters.map { row -> row.map { direct(it, 22f) } }
        directRows = rows(Page.LETTERS, directLetters).also { it[2].last().iconSize = 22f }
        // Built once; shown above the letters only while the setting is on.
        numberRow = "1234567890".map { character(it.toString(), 24f) }
        numbersKey = Key("?123", Key.Kind.IMMEDIATE, "Numbers and symbols", "numbers").also { it.textSize = 18f; it.style = Key.Style.PAGE }
        commaKey = Key(",", Key.Kind.CHARACTER, "Comma", "comma").also { it.style = Key.Style.FUNCTION; it.textSize = 24f }
        stopKey = Key(".", Key.Kind.CHARACTER, "Full stop", "stop").also { it.style = Key.Style.FUNCTION; it.textSize = 24f }
        emojiKey = Key("", Key.Kind.COMMAND, "Emoji", "emoji").also { it.icon = Icon.SMILE; it.iconSize = 26f }
        actionKey = Key("", Key.Kind.COMMAND, "Return", "return").also { it.icon = Icon.RETURN; it.iconSize = 26f; it.style = Key.Style.ACTION }
    }

    private fun buildBottomRow(globe: Boolean) {
        globeShown = globe
        val row = arrayListOf(numbersKey, commaKey)
        if (globe) row += Key("", Key.Kind.SYSTEM, "Next keyboard", "globe").also { it.icon = Icon.GLOBE; it.iconSize = 24f; it.style = Key.Style.FUNCTION }
        row += emojiKey
        row += Key("", Key.Kind.SPACE, "Space", "space")
        row += stopKey
        row += actionKey
        bottomRow = row
    }

    /** Whether the keyboard shows its own globe key because Android draws no switcher. */
    private fun showsOwnGlobe() = !systemSwitcher && Build.VERSION.SDK_INT >= 28 && shouldOfferSwitchingToNextInputMethod()

    private fun keypadRows(kind: KeypadKind, page: KeypadPage, globe: Boolean): List<List<Key>> =
        keypadPages.getOrPut(Triple(kind, page, globe)) {
            Keypad.rows(kind, page, showGlobe = globe).map { row -> row.map(::keypadKey) }
        }

    private fun keypadKey(spec: KeypadKey): Key {
        if (spec.id == "return") return actionKey
        val kind = when (spec.kind) {
            KeypadKeyKind.CHARACTER -> Key.Kind.CHARACTER
            KeypadKeyKind.ACTION -> Key.Kind.COMMAND
            KeypadKeyKind.DELETE -> Key.Kind.DELETE
            KeypadKeyKind.SPACE -> Key.Kind.SPACE
            KeypadKeyKind.GLOBE -> Key.Kind.SYSTEM
            KeypadKeyKind.TOGGLE -> Key.Kind.IMMEDIATE
        }
        val key = Key(spec.label, kind, spec.description, spec.id)
        key.output = spec.output
        key.subLabel = spec.subLabel
        key.held = spec.held
        key.style = when (spec.style) {
            KeypadKeyStyle.LETTER -> Key.Style.LETTER
            KeypadKeyStyle.FUNCTION -> Key.Style.FUNCTION
            KeypadKeyStyle.ACTION -> Key.Style.ACTION
        }
        key.letterFree = true
        key.textSize = when {
            spec.label == "Pause" || spec.label == "Wait" -> 19f
            spec.label == "* #" || spec.label == "123" -> 18f
            else -> 24f
        }
        when (spec.kind) {
            KeypadKeyKind.DELETE -> { key.icon = Icon.DELETE; key.iconSize = 28f }
            KeypadKeyKind.GLOBE -> { key.icon = Icon.GLOBE; key.iconSize = 24f }
            else -> Unit
        }
        return key
    }

    // MARK: - Input lifecycle

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        hostSnapshot = null
        keyboard?.cancelGlide()
        swipeKept = restarting && swipeSurvives(attribute)
        if (!swipeKept) dropSwipe()
        selectionActive = attribute != null && attribute.initialSelStart != attribute.initialSelEnd
        if (!restarting) {
            leaveVoice()
            inputGeneration++
        }
        val sameField = restarting && identity(editorInfo) == identity(attribute)
        editorInfo = attribute
        val type = attribute?.inputType ?: InputType.TYPE_NULL
        val romanPad = attribute?.packageName == packageName && attribute.privateImeOptions == ROMAN_INPUT_OPTION
        rawKeyField = type == InputType.TYPE_NULL
        literalField = requiresLiteralInput(type) || romanPad
        emojiAllowed = allowsEmoji(type, romanPad = romanPad)
        shortcutsAllowed = allowsShortcuts(type, romanPad = romanPad)
        if (!sameField) {
            shortcutEdge.end()
            keyboard?.resetShortcutScroll()
        }
        updateKeypadForInput(type, restarting)
        if (restarting) findUnmarkedWord(attribute?.initialSelStart ?: -1, attribute?.initialSelEnd ?: -1)
        when {
            !restarting || literalField -> history.reset()
            // Some apps restart the field after every character.
            sameField && !(history.tail.isNullOrEmpty() && history.marked.isEmpty()) -> checkHistory()
            else -> history.forget()
        }
        // A browser calls the move between two fields of a page a restart too.
        if (restarting) voiceTyping?.let { it.restarted(); scheduleVoice(it) }
        if (!restarting) {
            forgetComposition()
            forgetTapped()
            shift = Shift.AUTOMATIC
            lastSpaceTap = 0
            caretWord = null
            caretChoices = emptyList()
            englishWord = null
            nepaliLookup = null
            pendingCorrection = null
            englishComposition = ""
            englishBaseBefore = ""
            pendingCancelled = false
            pendingPaged = false
            pendingPagedCorrection = null
        }
        lineParity.reset()
        if (!emojiAllowed) hideEmoji()
        updateKeyboard()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        KeyboardUse.isShowing = true
        if (!restarting || !swipeKept) dropSwipe()
        keyboard?.cancelGlide()
        val isDark = KeyboardColors.isDark(this)
        val palette = KeyboardColors(isDark, this)
        // Rebuilt on a light/dark switch and when the system colors change (a new wallpaper).
        if (dark != isDark || colors?.sameAs(palette) != true) {
            dark = isDark
            colors = palette
            keyboard?.colors = palette
            root?.setBackgroundColor(palette.background)
            matchNavigationButtons(isDark)
            hideAllSuggestions(); hideEmoji(); hideSettings(); hideAddWord(); leaveVoice()
        }
        voiceLocked = voiceDevice.offered && getSystemService(KeyguardManager::class.java).isKeyguardLocked
        voiceUnlocked = voiceDevice.offered && getSystemService(UserManager::class.java).isUserUnlocked
        val field = (info ?: editorInfo)?.let { InputRestart.Field.of(it.packageName, it.fieldId, it.inputType) }
        val sinceKey = lastKeyAt?.let { SystemClock.uptimeMillis() - it }
        if (!InputRestart.keepsPage(restarting, pageField, field, sinceKey)) page = Page.LETTERS
        pageField = field
        updateKeypadForInput(info?.inputType ?: editorInfo?.inputType ?: InputType.TYPE_NULL, restarting)
        if (!restarting) useMode(savedMode)
        shortcuts.followDay()
        refreshPasteOffer()
        updateKeyboard()
    }

    /** Select the keypad and page for [type]; a same-field phone restart keeps its page. */
    private fun updateKeypadForInput(type: Int, restarting: Boolean) {
        val nextKind = Keypad.forInputType(type)
        val previousKind = keypadKind
        val previousPage = keypadPage
        keypadKind = nextKind
        numberPasswordField = Keypad.isNumberPassword(type)
        keypadPage = Keypad.pageForInput(previousKind, previousPage, nextKind, restarting) ?: keypadPage
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        hideAllSuggestions()
        stopDeleting()
        hideEmoji()
        hideSettings()
        hideAddWord()
        leaveVoice()
        keyboard?.cancelTouches()
        dropSwipe()
        stopCursor()
        releaseComposition()
        releaseEnglishComposition()
        shortcutEdge.end()
        history.forget()
        super.onFinishInputView(finishingInput)
        KeyboardUse.isShowing = false
    }

    override fun onFinishInput() {
        leaveVoice()
        hostSnapshot = null
        dropSwipe()
        keyboard?.cancelGlide()
        releaseComposition()
        releaseEnglishComposition()
        history.reset()
        keypadKind?.let { keypadPage = Keypad.defaultPage(it) }
        lineParity.reset()
        super.onFinishInput()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // The app moved the text after a restart: look for the word again.
        if (unmarkedWord?.let { newSelStart != newSelEnd || newSelStart != it.caret } == true) findUnmarkedWord(newSelStart, newSelEnd)
        // Editors also report our own edits, sometimes late. Only a change that moved away
        // from our word ends it; typing always continues.
        val moved = oldSelStart != newSelStart || oldSelEnd != newSelEnd
        swiped?.let { if (it.restartedAt != null) it.restartedAt = newSelEnd }
        val grace = withinOwnEditGrace
        selectionActive = newSelStart != newSelEnd
        // The saved read is kept only when the editor reports exactly our own edit: same
        // selection and the composing span we set. Anything else is read again.
        val ownedLength = if (englishComposition.isNotEmpty()) englishComposition.length
            else if (isComposing) convertedSession.roman.length + pending.letters.length else 0
        val ownedTail = if (englishComposition.isEmpty() && isComposing) convertedSession.tail else 0
        val ownEcho = HostEcho.confirms(
            hostSnapshot, grace, newSelStart, newSelEnd, candidatesStart, candidatesEnd, ownedLength, ownedTail)
        if (!ownEcho) hostSnapshot = null
        hostSnapshotEchoed = ownEcho
        var changed = false
        if (moved || newSelStart != newSelEnd) shortcutEdge.moved(own = grace)
        if (SwipeRules.selectionEchoInvalidates(moved, ownEcho)) {
            swipeRequest++
            if (!grace) dropSwipe()
        }
        if (isComposing) {
            val showsWord = unmarkedWord != null || candidatesStart >= 0 && newSelStart == newSelEnd && newSelEnd == candidatesEnd - convertedSession.tail &&
                candidatesEnd - candidatesStart == convertedSession.roman.length + pending.letters.length
            if (compositionGeneration != inputGeneration || literalField) {
                forgetComposition(); lineParity.reset(); changed = true
            } else if (!showsWord && !grace) {
                releaseComposition(); lineParity.reset(); changed = true
            }
        } else if (!grace) {
            if (session.context.isNotEmpty() || moved) session.reset()
            automaticSpace = false
            lineParity.reset()
            if (moved || newSelStart != newSelEnd) forgetTapped()
            changed = true
        }
        // The English owned composing word is dropped when the caret/selection/document moves.
        if (englishComposition.isNotEmpty() && !grace) {
            val selection = newSelStart != newSelEnd
            if (moved || selection || !englishOwnershipValid()) {
                dropEnglishComposition()
                lineParity.reset()
                forgetTapped()
                changed = true
            }
        }
        // Within the grace period the check at its end decides.
        if (!grace && !sliding) {
            if (newSelStart != newSelEnd) history.forget() else if (moved) checkHistory()
        }
        voiceTyping?.let { it.fieldChanged(); scheduleVoice(it) }
        // Our own composing edit already refreshed the bar; skip the duplicate callback pass.
        if (!HostEcho.skipsBarUpdate(ownEcho, changed)) updateKeyboard()
    }

    // MARK: - Editor access

    private val ic: InputConnection? get() = currentInputConnection
    /** The last bounded editor read, reused within a bar update and across our own selection echo. */
    private var hostSnapshot: HostSnapshot? = null
    /** True once the editor's own report confirmed [hostSnapshot]; a new key trusts only that. */
    private var hostSnapshotEchoed = false

    /** Null when there is no editor or it did not answer: that is not the same as empty text. */
    private fun readHostSnapshot(maxBefore: Int, maxAfter: Int): HostSnapshot? {
        val connection = ic ?: return null
        if (Build.VERSION.SDK_INT >= 31) {
            val surrounding = runCatching { connection.getSurroundingText(maxBefore, maxAfter, 0) }.getOrNull()
            val text = surrounding?.text?.toString()
            if (surrounding != null && text != null) {
                val start = surrounding.selectionStart
                val end = surrounding.selectionEnd
                if (start >= 0 && end >= start && end <= text.length) {
                    val beforeText = text.substring(0, start)
                    val afterText = text.substring(end)
                    val offset = surrounding.offset
                    return HostSnapshot(
                        before = if (beforeText.length > maxBefore) beforeText.takeLast(maxBefore) else beforeText,
                        after = if (afterText.length > maxAfter) afterText.take(maxAfter) else afterText,
                        maxBefore = maxBefore,
                        maxAfter = maxAfter,
                        hasSelection = start != end,
                        absoluteSelectionStart = offset.takeIf { it >= 0 }?.plus(start),
                        absoluteSelectionEnd = offset.takeIf { it >= 0 }?.plus(end),
                    )
                }
            }
        }
        val beforeText = connection.getTextBeforeCursor(maxBefore, 0)?.toString() ?: return null
        val afterText = connection.getTextAfterCursor(maxAfter, 0)?.toString() ?: return null
        val selected = connection.getSelectedText(0)
        return HostSnapshot(beforeText, afterText, maxBefore, maxAfter, !selected.isNullOrEmpty())
    }

    private fun hostSnapshotFor(maxBefore: Int, maxAfter: Int): HostSnapshot {
        val current = hostSnapshot
        if (current != null && current.serves(maxBefore, maxAfter)) return current
        hostSnapshotEchoed = false
        val read = readHostSnapshot(maxBefore, maxAfter)
        hostSnapshot = read
        // A failed read answers this one lookup as empty, as before, but is never kept.
        return read ?: HostSnapshot("", "", maxBefore, maxAfter, false)
    }

    /** Send, Search and other actions can change the field without an edit of ours. */
    private fun performAction(action: Int) {
        hostSnapshot = null
        shortcutEdge.end()
        history.forget()
        ic?.performEditorAction(action)
        hostSnapshot = null
    }

    private fun before(count: Int = 64): String {
        val snapshot = hostSnapshot
        if (snapshot != null && snapshot.servesBefore(count)) return snapshot.beforeSuffix(count)
        return ic?.getTextBeforeCursor(count, 0)?.toString() ?: ""
    }

    private fun after(count: Int = 64): String {
        val snapshot = hostSnapshot
        if (snapshot != null && snapshot.servesAfter(count)) return snapshot.afterPrefix(count)
        return ic?.getTextAfterCursor(count, 0)?.toString() ?: ""
    }

    private fun hasSelection(): Boolean {
        val snapshot = hostSnapshot
        if (snapshot != null) return snapshot.hasSelection
        return !ic?.getSelectedText(0).isNullOrEmpty()
    }

    /**
     * Where the word being typed stands after a restart ended its marked text; see [findUnmarkedWord].
     * It is marked again only together with the edit that replaces it. Marked earlier, it could stay
     * marked after the word is let go, when another restart drops our edits, and the next letter
     * would replace it.
     */
    private var unmarkedWord: InputRestart.Region? = null

    /**
     * Every write goes through here, so Undo of typing knows of it. [typed] is text a key writes
     * straight into the field, and [deletes] is a Delete.
     */
    private inline fun edit(typed: String? = null, deletes: Boolean = false, operation: (InputConnection) -> Unit): Boolean {
        hostSnapshot = null
        val connection = beginRecording(ic ?: return false, typed, deletes)
        if (editDepth == 1) shortcutEdge.edited()
        val unmarked = unmarkedWord
        unmarkedWord = null
        if (unmarked != null) {
            connection.beginBatchEdit()
            connection.setComposingRegion(unmarked.start, unmarked.end)
        }
        operation(connection)
        if (unmarked != null) connection.endBatchEdit()
        hostSnapshot = null
        lastOwnEdit = SystemClock.uptimeMillis()
        endRecording()
        return true
    }

    private val withinOwnEditGrace get() = SystemClock.uptimeMillis() - lastOwnEdit < OWN_EDIT_GRACE_MS

    private fun insert(text: String) = edit(typed = text) { connection ->
        if (rawKeyField) text.forEach { sendKeyChar(it) } else connection.commitText(text, 1)
    }

    // MARK: - Undo and redo of typing

    private val history = EditHistory()
    /** An edit can write through another one, as when a word is taken up again. */
    private var editDepth = 0
    /** Undo or Redo was tapped last: the buttons stay until the next key. */
    private var historyStays = false
    private val historyCheck = Runnable { checkHistory(pause = true) }

    private fun beginRecording(connection: InputConnection, typed: String?, deletes: Boolean): InputConnection {
        if (literalField || rawKeyField) return connection.also { editDepth++ }
        if (editDepth++ == 0) {
            historyStays = false
            if (!deletes) settleDeletes()
            if (!history.known && history.marked.isEmpty()) HistoryEditor.read(connection, history)?.let(history::start)
            history.prepare(typed, deletes)
        }
        return RecordingConnection(connection, history, sliding)
    }

    private fun endRecording() {
        if (--editDepth > 0) return
        history.close()
        handler.removeCallbacks(historyCheck)
        if (history.known) handler.postDelayed(historyCheck, OWN_EDIT_GRACE_MS)
    }

    /** What a run of Delete took is up to the app, so it is read before anything else happens. */
    private fun settleDeletes() { if (history.deleting) history.settle(HistoryEditor.read(ic, history)) }

    private fun endStep() { settleDeletes(); history.end() }

    /** The mark about to be typed takes the place of the space that ends the last step. */
    private fun joinStep() { settleDeletes(); history.join() }

    /** Forgets the history when the app's text is no longer what the keyboard left there. */
    private fun checkHistory(pause: Boolean = false) {
        if (!history.known || sliding) return
        val shown = history.canUndo to history.canRedo
        history.settle(HistoryEditor.read(ic, history), pause)
        if (shown != history.canUndo to history.canRedo) updateKeyboard()
    }

    override fun onHistoryTap(undo: Boolean) = afterCursorSteps {
        if (!literalField && !isComposing && englishComposition.isEmpty()) {
            hostSnapshot = null
            if (HistoryEditor.change(undo, ic, history)) {
                lastOwnEdit = SystemClock.uptimeMillis()
                handler.removeCallbacks(historyCheck)
                handler.postDelayed(historyCheck, OWN_EDIT_GRACE_MS)
                historyStays = true
                shortcutEdge.end()
                // The next key acts on the text as it is now, as after a paste.
                dropSwipe()
                session.reset()
                lineParity.reset()
                automaticSpace = false
                lastSpaceTap = 0
                forgetTapped()
                pendingCorrection = null
                englishWord = null
                caretWord = null
                if (shift != Shift.LOCKED) shift = Shift.AUTOMATIC
            }
            updateKeyboard()
        }
    }

    // MARK: - Updating views

    private val uppercase: Boolean get() {
        when (shift) {
            Shift.ON, Shift.LOCKED -> return true
            Shift.OFF -> return false
            Shift.AUTOMATIC -> Unit
        }
        // Shift letters in Traditional are other letters, not capitals.
        if (isComposing || typesDirectly) return false
        val info = editorInfo ?: return false
        val connection = ic ?: return false
        return connection.getCursorCapsMode(info.inputType) != 0
    }

    private fun updateKeyboard() {
        val view = keyboard ?: return
        val literal = literalField
        val keypad = keypadKind != null
        view.keypadMode = keypad
        view.previewSuppressed = keypad && numberPasswordField
        if (!emojiAllowed) hideEmoji()
        if (literal) { hideSettings(); hideAddWord() }
        if (emojiKey.enabled != emojiAllowed) {
            emojiKey.enabled = emojiAllowed
            view.notifyAccessibilityChanged()
        }
        val language = convertedSession.language // a letter never changes it
        view.spaceIndicator = if (keypad) "" else shownMode.shortName
        // While letters are being converted the bar waits; showConversion brings it up to date.
        if (pending.isEmpty || literal) updateBar(view, literal)
        swipeEligible = SwipeRules.canStart(
            settingOn = KeyboardSettings.swipeTyping(prefs), literal = literal, lettersPage = page == Page.LETTERS,
            typesDirectly = typesDirectly, insideWord = convertedSession.tail != 0, selection = selectionActive,
            suggestions = suggestionsAllowed(inputType),
        )
        // On Gboard's =\< page the bottom row's comma and full stop become < and >.
        if (page == Page.MORE_SYMBOLS) {
            commaKey.label = "<"
            commaKey.description = "Less than"
            stopKey.label = ">"
            stopKey.description = "Greater than"
        } else {
            commaKey.label = ","
            commaKey.description = "Comma"
            // The engine still picks the mark: short forms such as डा. keep the plain full stop.
            // In Traditional the letters page has the purnabiram and the other pages the full stop, each typed as shown.
            val nepaliStop = !literal && language != TypingLanguage.ENGLISH && (!typesDirectly || page == Page.LETTERS)
            stopKey.label = if (nepaliStop) "।" else "."
            stopKey.description = if (nepaliStop) "Purnabiram" else "Full stop"
        }
        moreSwitchKey.label = if (typesDirectly) ".,?" else "?123"
        moreSwitchKey.description = if (typesDirectly) "Punctuation" else "Basic symbols"
        val digitRow = when {
            keypad -> emptyList()
            page == Page.SYMBOLS -> pages.getValue(Page.SYMBOLS).first()
            page == Page.LETTERS && showsNumberRow -> numberRow
            else -> emptyList()
        }
        val digitKeys = digitKeysForUpdate()
        if (digitRow.isNotEmpty()) {
            for (key in digitRow) {
                val index = digitIndex(key.id) ?: continue
                val digit = digitKeys[index].toString()
                key.label = digit
                key.description = digit
                // The corner shows what a hold types: the same digit in the other script.
                key.hint = HeldKeys.digit(digit, literal)?.choices?.first()
            }
        }
        updatePage(view)
        updateCase()
        if (!keypad) updateHints(digitKeys)
        updateActionKey()
        view.refreshKeys()
        warmSwipeLayout(view)
    }

    /** Fields that must stay plain letters show English, and keep the mode for the next field. */
    private val shownMode get() = if (literalField) TypingMode.ENGLISH else mode

    private fun suggestionInput(
        page: List<String>,
        accepted: String,
        original: String?,
        source: SuggestionSource?,
        emoji: String?,
        totalCount: Int,
    ): SuggestionInput? {
        if (page.isEmpty()) return null
        val items = Completions.centered(page, accepted).map { value ->
            val p = Prediction(value, value == accepted, value == original, typedPart(value))
            BarSuggestion(p.value, p.selected, p.original, p.typed)
        }
        return SuggestionInput(items = items, totalCount = totalCount, emoji = emoji, source = source)
    }

    private fun updateBar(view: KeyboardView, literal: Boolean) {
        // The English word lookup reads the editor once; the caret and full-stop checks
        // below reuse that snapshot instead of each reading the editor again.
        updateEnglishWord(literal)
        updateCaretWord(literal)
        updateFullStopChoices(literal)
        if (!EnglishAutocorrect.restoreOffered(autoCorrectEnglish, tapped?.autoCorrected == true) && tapped?.autoCorrected == true) forgetTapped()
        val pending = pendingCorrection
        val undo = tappedAtCaret(literal)
        val swipeChoice = if (literal) null else swipeAtCaret(literal)
        val swipePage = if (swipeChoice == null) emptyList() else Completions.page(swipeChoice.word, swipeChoice.alternatives, emptyList(), swipeChoice.page)
        val swipeActive = swipePage.isNotEmpty()
        val english = if (!literal && !swipeActive) englishPage() else emptyList()
        val composingPage = if (!literal && session.isComposing) displayedCandidates() else emptyList()
        val restore = if (swipeActive) null else undo?.takeIf { it.autoCorrected && !literal && !session.isComposing }
        val restoreTyped = restore?.typed?.takeIf { it.isNotEmpty() }
        val all = allSuggestions(literal)
        val allCount = all?.first?.size ?: 0
        candidatePanel?.let { panel ->
            if (all == null || allCount <= 1) hideAllSuggestions()
            else { panel.show(all.first, all.second, all.third, completionParts()); showRows(panel, literal) }
        }
        val suggestionsOpen = candidatePanel != null

        // The composer picks one source by precedence; prepare its inputs from the same facts.
        val composingAccepted = if (composingPage.isNotEmpty()) acceptedText else ""
        val englishAccepted = when {
            session.language == TypingLanguage.ENGLISH && pending != null -> pending.correction
            english.isNotEmpty() -> englishWord?.word ?: ""
            else -> ""
        }
        val fullStopAccepted = fullStopChoices.firstOrNull() ?: ""
        val caretAccepted = caretWord?.text ?: ""
        val manualRestoreAccepted = undo?.value ?: ""
        val original: String? = if (swipeActive || restore != null) null else if (session.isComposing) session.roman
            else englishWord?.takeIf { english.isNotEmpty() }?.word ?: undo?.typed ?: caretRoman
        val wordForEmoji = if (restoreTyped != null || pending != null || swipeActive) null
            else emojiWord(session.language, session.isComposing, acceptedText, englishWord, literal)
        suggestedEmoji = if (wordForEmoji == null) null else emojiFor(wordForEmoji)
        val pendingSource = pending != null && !pendingCancelled
        val composingSource = if (pendingSource) SuggestionSource.PendingCorrection else SuggestionSource.Composing
        val englishSource = if (session.language == TypingLanguage.ENGLISH && pendingSource) SuggestionSource.PendingCorrection else SuggestionSource.English
        val manualRestorePage = if (!literal && !session.isComposing && restoreTyped == null && !swipeActive && undo != null) listOf(undo.value, undo.typed) else emptyList()
        val pastePreview = if (!literal) pasteOffer.displayPreview() else null
        val swipeInput = if (swipeActive) suggestionInput(
            swipePage, swipeChoice?.word ?: "", "", SuggestionSource.Swipe, null, allCount,
        ) else null
        // A dictated phrase that can be put back takes the place of everything about its last word.
        val voiceRestore = !literal && !session.isComposing && voiceTyping?.offersRestore() == true
        val inputs = BarInputs(
            literal = literal,
            modeShort = shownMode.shortName,
            modeFull = mode.title,
            composingActive = session.isComposing || englishComposition.isNotEmpty(),
            composing = if (composingPage.isNotEmpty()) suggestionInput(
                composingPage, composingAccepted, original, composingSource,
                if (composingSource != SuggestionSource.PendingCorrection) suggestedEmoji else null, allCount,
            ) else null,
            swipe = swipeInput,
            fullStop = if (restoreTyped == null && fullStopChoices.isNotEmpty() && !session.isComposing) suggestionInput(
                fullStopChoices, fullStopAccepted, original, SuggestionSource.FullStop, null, 0,
            ) else null,
            caretWord = if (restoreTyped == null && !voiceRestore && !session.isComposing) {
                val caret = caretPage()
                suggestionInput(caret, caretAccepted, original, SuggestionSource.CaretWord, null, allCount)
            } else null,
            english = if (restoreTyped == null && !voiceRestore) suggestionInput(
                english, englishAccepted, original, englishSource,
                if (englishSource != SuggestionSource.PendingCorrection) suggestedEmoji else null, allCount,
            ) else null,
            manualRestore = suggestionInput(
                manualRestorePage, manualRestoreAccepted, original, SuggestionSource.Restore, null, 0,
            ),
            autoCorrectRestore = restoreTyped,
            voiceRestore = voiceRestore,
            emojiOnly = if (restoreTyped == null && !voiceRestore && pending == null && !swipeActive) suggestedEmoji else null,
            undoRedo = if (history.canUndo || history.canRedo) BarContent.UndoRedo(history.canUndo, history.canRedo) else null,
            undoRedoStays = historyStays,
            pastePreview = pastePreview,
            pasteSensitive = pasteOffer.sensitive,
            updateAvailable = updateNotice.isActive,
            barCovered = panelOpen,
            allSuggestionsPanelOpen = suggestionsOpen,
            micAvailable = voiceUnavailable == null,
            shortcutsAllowed = shortcutsAllowed,
            shortcuts = shortcuts.labels,
            shortcutsVersion = shortcuts.version,
        )
        view.setBarState(BarStateComposer.compose(inputs))
    }

    /**
     * Offers text copied in the last five minutes and not yet pasted or set aside. A clip the
     * copying app marked sensitive (a password manager, Android 13+) is shown masked.
     */
    private fun refreshPasteOffer() {
        handler.removeCallbacks(clipExpired)
        val description = runCatching { clipboard?.primaryClipDescription }.getOrNull()
        val hasText = description != null &&
            (description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML))
        val copiedAt = description?.timestamp ?: 0L
        val now = System.currentTimeMillis()
        val sensitive = description?.extras?.getBoolean(CLIP_SENSITIVE, false) == true
        // The copied text is read only for a new clip that qualifies, not each time the keyboard opens.
        if (!pasteOffer.refresh(hasText, copiedAt, prefs.getLong(PASTE_USED, 0L), now, sensitive, ::clipText)) return
        handler.postDelayed(clipExpired, pasteOffer.remaining(now) + 500)
    }

    private fun clipText(): String? = runCatching {
        clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
    }.getOrNull()

    private fun clearPasteOffer() {
        pasteOffer.clear()
        handler.removeCallbacks(clipExpired)
    }

    private fun setPasteAside() {
        prefs.edit().putLong(PASTE_USED, pasteOffer.copiedAt).apply()
        clearPasteOffer()
    }

    private fun consumePasteOffer(use: PasteOffer.Use) {
        if (pasteOffer.consume(literalField, use)) {
            prefs.edit().putLong(PASTE_USED, pasteOffer.copiedAt).apply()
            handler.removeCallbacks(clipExpired)
        }
    }

    override fun onPasteTap() {
        hostSnapshot = null
        clearSwipeChoice()
        if (!pasteOffer.offered || literalField || session.isComposing) return
        val description = runCatching { clipboard?.primaryClipDescription }.getOrNull()
        // The clip changed since the chip was drawn: offer the new one instead of pasting.
        if (!pasteOffer.matches(description?.timestamp ?: 0L)) { refreshPasteOffer(); updateKeyboard(); return }
        val text = clipText()
        setPasteAside()
        if (!text.isNullOrEmpty()) {
            commitOwnedEnglishForInsertion()
            endStep()
            edit { it.commitText(text, 1) }
            history.endPaste()
            if (session.context.isNotEmpty()) session.reset()
            lineParity.reset()
            automaticSpace = false
            forgetTapped()
        }
        updateKeyboard()
    }

    // MARK: - Shortcuts

    override fun onShortcutTap(version: Int, index: Int) {
        val field = inputGeneration
        afterCursorSteps {
            hostSnapshot = null
            val drawn = shortcutsAllowed && !panelOpen && field == inputGeneration && version == shortcuts.version
            val text = if (drawn) shortcuts.buttons.getOrNull(index)?.let(shortcuts::text) else null
            if (text != null) typeShortcut(text) else shortcuts.load()
            shortcuts.followDay()
            updateKeyboard()
        }
    }

    private fun typeShortcut(text: String) {
        clearSwipeChoice()
        automaticSpace = false
        lastSpaceTap = 0
        if (literalField) { forgetComposition(); insert(text); return }
        commitOwnedEnglishForInsertion()
        // A letter typed since the bar was last drawn can make another correction of the word, or none.
        if (isComposing) refreshEnglishForBoundary()
        commitAccepted(keepContext = false)
        endStep()
        edit { it.commitText(text, 1) }
        history.endPaste()
        session.reset()
        lineParity.reset()
        forgetTapped()
        pendingCorrection = null
        englishWord = null
        if (shift != Shift.LOCKED) shift = Shift.AUTOMATIC
        shortcutEdge.set(text)
    }

    /** The cursor is right after a shortcut's text, or after the letters typed against it. */
    private fun atShortcut(): Boolean = shortcutEdge.isSet && shortcutEdge.holds(
        before(shortcutEdge.reach), marked = isComposing || englishComposition.isNotEmpty(), own = withinOwnEditGrace)

    private fun updatePage(view: KeyboardView) {
        val kind = keypadKind
        if (kind != null) {
            val page = if (kind == KeypadKind.PHONE) keypadPage else KeypadPage.NUMBER
            val shown = Triple(kind, page, showsOwnGlobe())
            if (shownKeypad == shown) return
            shownKeypad = shown
            shownPage = null
            view.show(keypadRows(kind, page, shown.third))
            return
        }
        if (shownKeypad != null) {
            shownKeypad = null
            shownPage = null
        }
        // A second globe would take room from Space, so ours shows only when Android draws none.
        val globe = showsOwnGlobe()
        if (globeShown != globe) { buildBottomRow(globe); shownPage = null }
        val direct = typesDirectly
        if (shownPage == page && shownDirect == direct) return
        val pageRows = (if (direct && page == Page.LETTERS) directRows else pages[page]) ?: return
        shownPage = page
        shownDirect = direct
        shiftKey.iconSize = if (direct) 22f else 28f // a narrower key
        val letters = page == Page.LETTERS
        numbersKey.label = if (direct) { if (letters) "?१२३" else "कख" } else if (letters) "?123" else "ABC"
        numbersKey.description = if (letters) "Numbers and symbols" else "Letters"
        shownUppercase = null
        view.show((if (letters && showsNumberRow) listOf(numberRow) else emptyList()) + pageRows + listOf(bottomRow))
        warmSwipeLayout(view)
    }

    private fun updateCase() {
        if (keypadKind != null || page != Page.LETTERS) return
        val upper = uppercase
        shiftKey.icon = if (shift == Shift.LOCKED) Icon.CAPS_LOCK else if (upper) Icon.SHIFT_FILL else Icon.SHIFT
        shiftKey.description = "Shift, " + if (shift == Shift.LOCKED) "caps lock" else if (upper) "on" else "off"
        if (shownUppercase == upper) return
        shownUppercase = upper
        if (typesDirectly) {
            // The same keys for both sets of letters, so a finger already on one keeps it.
            for ((keys, texts) in directLetters.zip(if (upper) NepaliKeyLayout.shifted else NepaliKeyLayout.letters)) for ((key, text) in keys.zip(texts)) {
                key.output = text
                key.label = NepaliKeyLayout.keycap(text)
                key.description = key.label
            }
            // Other letters, not the same ones in capitals: TalkBack must read what the key now writes.
            keyboard?.notifyAccessibilityChanged()
            return
        }
        for (key in pages[Page.LETTERS].orEmpty().flatten()) {
            if (key.kind != Key.Kind.CHARACTER) continue
            key.label = if (upper) key.label.uppercase() else key.label.lowercase()
            key.description = key.label
        }
    }

    /**
     * Digits in the corners of q to p, for a held letter. Never while the number row shows:
     * the same digits would then sit on two rows.
     */
    private fun updateHints(digitKeys: String) {
        val digits = if (page == Page.LETTERS && !showsNumberRow) digitKeys else null
        for ((column, key) in pages[Page.LETTERS].orEmpty().first().withIndex())
            key.hint = digits?.get((column + 1) % 10)?.toString()
        if (typesDirectly && page == Page.LETTERS) for ((row, keys) in directLetters.withIndex()) for ((column, key) in keys.withIndex()) {
            key.hint = NepaliKeyLayout.digit(uppercase, row, column, showsNumberRow)
            key.held = NepaliKeyLayout.held(uppercase, row, column, showsNumberRow)
        }
    }

    /** Return shows the editor's action, as on Gboard: an app's own label, else search, send, next, done. */
    private fun updateActionKey() {
        val info = editorInfo
        val options = info?.imeOptions ?: 0
        val custom = actionLabel(info?.actionLabel, info?.actionId ?: 0, options)
        if (custom != null) {
            actionKey.icon = null
            actionKey.label = custom.toString()
            actionKey.textSize = 17f
            actionKey.description = custom.toString()
            return
        }
        val action = editorAction(options)
        val (icon, name) = when (action) {
            EditorInfo.IME_ACTION_SEARCH -> Icon.SEARCH to "Search"
            EditorInfo.IME_ACTION_SEND -> Icon.SEND to "Send"
            EditorInfo.IME_ACTION_GO -> Icon.ARROW_RIGHT to "Go"
            EditorInfo.IME_ACTION_NEXT -> Icon.ARROW_RIGHT to "Next"
            EditorInfo.IME_ACTION_PREVIOUS -> Icon.ARROW_LEFT to "Previous"
            EditorInfo.IME_ACTION_DONE -> Icon.CHECK to "Done"
            else -> Icon.RETURN to "Return"
        }
        actionKey.icon = icon
        actionKey.label = ""
        actionKey.textSize = 22f
        actionKey.description = name
    }

    // MARK: - Settings (the gear in the bar)

    /** Opens over the keys, so the app and its text field stay as they are. */
    private fun showSettings() {
        val frame = root ?: return
        val view = keyboard ?: return
        val palette = colors ?: return
        if (settingsPanel != null || !BarStateComposer.settingsAvailable(literalField, session.isComposing || englishComposition.isNotEmpty())) return
        hideAllSuggestions()
        view.cancelTouches()
        val updateAvailable = view.currentBarState.updateAvailable
        swipeRequest++
        swiped = null
        val panel = SettingsPanel(this, palette, view.barHeight.toInt(), mode,
            if (view.oneHandedOffered) KeyboardSettings.oneHanded(prefs) else null, view.oneHandedApplies, savedNumberRow,
            updateAvailable, KeyboardSettings.autoCorrectEnglish(prefs), KeyboardSettings.swipeTyping(prefs), KeyboardSettings.purnabiramSpace(prefs),
            if (voiceDevice.offered) SettingsPanel.VoiceChoices(KeyboardSettings.voiceTyping(prefs), KeyboardSettings.voiceLoanwords(prefs),
                KeyboardSettings.voiceDigits(prefs)) else null, object : SettingsPanel.Listener {
            // Back to the keys right away, so the new mode is what the person sees next.
            override fun onMode(mode: TypingMode) { setMode(mode); hideSettings() }
            override fun onOneHanded(side: OneHanded) { this@NepTypeInputMethodService.onOneHanded(side); hideSettings() }
            override fun onNumberRow(on: Boolean) { KeyboardSettings.setNumberRow(prefs, on) }
            override fun onAutoCorrectEnglish(on: Boolean) {
                KeyboardSettings.setAutoCorrectEnglish(prefs, on)
                swipeRequest++
                updateKeyboard()
            }
            override fun onSwipeTyping(on: Boolean) {
                KeyboardSettings.setSwipeTyping(prefs, on)
                dropSwipe()
                swipeWarmed.clear()
                swipeWarmPending.clear()
                keyboard?.cancelGlide()
                updateKeyboard()
                if (on) keyboard?.let { warmSwipeLayout(it) }
            }
            override fun onPurnabiramSpace(on: Boolean) {
                KeyboardSettings.setPurnabiramSpace(prefs, on)
                InputSession.purnabiramSpace = on
                updateKeyboard()
            }
            override fun onVoice(key: String, on: Boolean) { KeyboardSettings.setVoice(prefs, key, on); updateKeyboard() }
            override fun onSwitchKeyboard() { hideSettings(); onGlobeHold() }
            override fun onOpenApp() = openApp()
            override fun onClose() = hideSettings()
        })
        frame.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, view.height))
        view.keysHidden = true
        view.roundButtonsCovered = true
        settingsPanel = panel
        coverBar(view)
        updateKeyboard()
    }

    private fun hideSettings() {
        val panel = settingsPanel ?: return
        root?.removeView(panel)
        settingsPanel = null
        applyNumberRowChoice()
        keyboard?.keysHidden = false
        keyboard?.roundButtonsCovered = false
        uncoverBar()
    }

    /** Hide the bar synchronously when a panel opens, even while letters are still converting. */
    private fun coverBar(view: KeyboardView) = view.setBarState(view.currentBarState.hidden())

    /**
     * A closed panel shows the bar for the text as it is now, never the bar from before the
     * panel opened. Letters still converting are taken in first, so the bar does not wait.
     */
    private fun uncoverBar() {
        finishConversion()
        updateKeyboard()
    }

    private val savedNumberRow get() = KeyboardSettings.numberRow(prefs)
    /** On a phone held sideways, one more row would cover the text being typed. Rotating rebuilds the keyboard. */
    private val numberRowFits get() = resources.configuration.let {
        it.orientation != Configuration.ORIENTATION_LANDSCAPE || it.smallestScreenWidthDp >= 600
    }

    /** Applies a Number row choice made while the panel covered the keys. */
    private fun applyNumberRowChoice() {
        val wanted = savedNumberRow && numberRowFits
        if (showsNumberRow == wanted) return
        showsNumberRow = wanted
        // The row lives on the letters page; show it if it was turned on from 123.
        if (wanted) page = Page.LETTERS
        shownPage = null
        keyboard?.showsNumberRow = wanted
    }

    /**
     * From the settings or a round button. Only the bar, the keys and an open page move: the text, the word
     * being typed and a swipe still being worked out stay as they are.
     */
    override fun onOneHanded(side: OneHanded) {
        KeyboardSettings.setOneHanded(prefs, side)
        val view = keyboard ?: return
        view.oneHanded = side
        emojiPanel?.dismissTones()
        for (page in listOf(emojiPanel, voicePanel)) page?.layoutParams = view.pagePlace(belowBar = false)
        candidatePanel?.layoutParams = view.pagePlace(belowBar = true)
    }

    private fun openApp() {
        hideSettings()
        // Before the phone is first unlocked the app cannot open, and the keyboard carries on.
        runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // MARK: - Voice typing (the microphone in the bar)

    private val voiceDevice get() = VoiceSupport.device(this)
    /** Read when the keyboard opens. Unlocking the phone opens it again. */
    private var voiceLocked = false
    private var voiceUnlocked = false
    /** Made at the first tap on the microphone, so a keyboard that only types holds nothing of it. */
    private var voiceTyping: VoiceTyping? = null
    private var voiceEngine: SharedEngine? = null
    private val voiceTick = Runnable { voiceTimer.ran(); voiceTyping?.let { it.tick(); scheduleVoice(it) } }
    private val voiceTimer: VoiceTimer = VoiceTimer(SystemClock::elapsedRealtime, { handler.postDelayed(voiceTick, it) }, { handler.removeCallbacks(voiceTick) })

    /** Why there is no microphone key now, or null when there is one. */
    private val voiceUnavailable: VoiceAvailability.Reason? get() {
        val device = voiceDevice
        // Asked for every key typed, and this answers it for phones without voice typing.
        if (!device.offered) return VoiceAvailability.Reason.NOT_BUILT
        return VoiceAvailability.reason(VoiceFacts(
            switchedOn = KeyboardSettings.voiceTyping(prefs), device = device, unlocked = voiceUnlocked, screenLocked = voiceLocked,
            literalField = literalField, imeOptions = editorInfo?.privateImeOptions, language = session.language,
            loadFailed = VoiceProcess.get(this).loadFailed,
        ))
    }

    override fun onMicTap() {
        if (voiceUnavailable != null || panelOpen) return
        val voice = voiceTyping ?: makeVoiceTyping().also { voiceTyping = it }
        history.forget()
        voice.tap(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED, VoiceSupport.shortOfMemory(this))
    }

    override fun onVoiceRestore() {
        voiceTyping?.restore()
        updateKeyboard()
    }

    private fun makeVoiceTyping(): VoiceTyping {
        val process = VoiceProcess.get(this)
        val notes = VoiceDictationNotes(this)
        prefs.registerOnSharedPreferenceChangeListener(voiceSwitch)
        return VoiceTyping(voiceHost, SystemClock::elapsedRealtime, MicCapture(this), process,
            modelId = { process.modelId ?: BuildConfig.VOICE_MODEL_ID }, note = notes::note)
    }

    /** The switch is also in the app's Help, which can be open beside the keyboard. */
    private val voiceSwitch = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == KeyboardSettings.VOICE_TYPING) {
            if (!KeyboardSettings.voiceTyping(prefs)) voiceTyping?.cancel()
            updateKeyboard()
        }
    }

    /** What tells the fields of a page apart. */
    private fun identity(info: EditorInfo?) = info?.let {
        listOf(it.packageName, it.fieldId, it.fieldName, it.inputType, it.privateImeOptions, it.hintText?.toString())
    }

    private val voiceHost = object : VoiceTyping.Host {
        override val field get() = inputGeneration
        override val identity get() = identity(editorInfo)
        override val writable get() = ic != null && !literalField && !VoiceAvailability.hostOptsOut(editorInfo?.privateImeOptions)
        // Another app's text can have changed at any moment, so each phrase reads it again.
        override fun before(count: Int): String { hostSnapshot = null; return this@NepTypeInputMethodService.before(count) }
        override fun after(count: Int): String { hostSnapshot = null; return this@NepTypeInputMethodService.after(count) }
        override fun hasSelection() = this@NepTypeInputMethodService.hasSelection()
        override val editPending get() = withinOwnEditGrace
        override fun replace(delete: Int, text: String) {
            edit { connection ->
                connection.beginBatchEdit()
                if (delete > 0) connection.deleteSurroundingText(delete, 0)
                connection.commitText(text, 1)
                connection.endBatchEdit()
            }
            history.forget() // dictation has its own Undo
            if (session.context.isNotEmpty()) session.reset()
            forgetTapped()
            lineParity.reset()
        }
        override fun settleWord() = settleWordForVoice()
        override val language get() = session.language
        override val loanwords get() = KeyboardSettings.voiceLoanwords(prefs)
        override val digits get() = KeyboardSettings.voiceDigits(prefs)
        override val nepaliDigits get() = mode.nepaliDigits
        override val purnabiramSpace get() = InputSession.purnabiramSpace
        override val privateField get() = ((editorInfo?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        override fun convert(transcript: String, before: String, after: String, mode: Int, flags: Int): Array<String>? {
            val engine = voiceEngine ?: SharedEngine("").also { voiceEngine = it }
            return engine.voiceText(transcript, before, after, mode, flags)
        }
        override fun show(state: VoiceState) = showVoice(state)
        override fun say(text: String) = announce(text)
        override fun tick() { keyboard?.tapFeedback() }
        override val screenReader get() = getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled
    }

    /** As before an emoji: the word being typed is written as it stands, without a space. */
    private fun settleWordForVoice() {
        hostSnapshot = null
        hideAllSuggestions()
        dropSwipe()
        automaticSpace = false
        lastSpaceTap = 0
        commitOwnedEnglishForInsertion()
        commitAccepted(keepContext = false)
        history.forget()
        forgetTapped()
        lineParity.reset()
    }

    private fun showVoice(state: VoiceState) {
        val voice = voiceTyping ?: return
        if (state == VoiceState.Idle) return hideVoice()
        var panel = voicePanel
        if (panel == null) {
            val frame = root ?: return
            val view = keyboard ?: return
            val palette = colors ?: return
            view.cancelTouches()
            panel = VoicePanel(this, palette, object : VoicePanel.Listener {
                override fun onAllow() { voice.controller.notNow(); askForMicrophone() }
                override fun onNotNow() = voice.controller.notNow()
                override fun onCancel() = voice.cancel()
                override fun onDone() = voice.controller.done()
                override fun onClose() = voice.controller.closeProblem()
            })
            frame.addView(panel, view.pagePlace(belowBar = false))
            view.keysHidden = true
            voicePanel = panel
            page = Page.LETTERS
            coverBar(view)
            updateKeyboard()
        }
        if (state == VoiceState.Listening) panel.level(voice.controller.level)
        panel.show(voice.controller)
        scheduleVoice(voice)
    }

    private fun hideVoice() {
        val panel = voicePanel ?: return
        root?.removeView(panel)
        voicePanel = null
        keyboard?.keysHidden = false
        voiceTyping?.let(::scheduleVoice)
        uncoverBar()
    }

    private fun scheduleVoice(voice: VoiceTyping) = voiceTimer.want(voice.nextTick)

    /** Ends a dictation when its field, the keyboard or the screen goes away. */
    private fun leaveVoice() {
        val voice = voiceTyping ?: return
        val screenOff = voice.controller.active && (!getSystemService(PowerManager::class.java).isInteractive ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        voice.leave(interrupted = screenOff)
        scheduleVoice(voice)
    }

    /** Android's own question needs an activity. The person taps the microphone again afterwards. */
    private fun askForMicrophone() {
        runCatching { startActivity(Intent(this, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Only hiding the keyboard is no reason to load the model again for the next phrase.
        if (level != TRIM_MEMORY_UI_HIDDEN && voiceTyping != null) VoiceProcess.get(this).release()
    }

    // MARK: - Emoji

    private fun showEmoji() {
        val frame = root ?: return
        val view = keyboard ?: return
        val palette = colors ?: return
        if (emojiPanel != null || !emojiAllowed) return
        swipeRequest++
        hideAllSuggestions()
        view.cancelTouches()
        val panel = EmojiPanel(this, palette, EmojiMemory(prefs), { insertEmoji(it) }, { hideEmoji() }, ::onDeleteDown, ::onDeleteUp)
        frame.addView(panel, view.pagePlace(belowBar = false))
        view.keysHidden = true
        emojiPanel = panel
        page = Page.LETTERS
        coverBar(view)
        updateKeyboard()
    }

    private fun hideEmoji() {
        val panel = emojiPanel ?: return
        stopDeleting()
        panel.dismissTones()
        root?.removeView(panel)
        emojiPanel = null
        keyboard?.keysHidden = candidatePanel != null
        uncoverBar()
    }

    private fun insertEmoji(emoji: String) {
        hostSnapshot = null
        useSwiped()
        clearSwipeChoice()
        if (!emojiAllowed) { hideEmoji(); return }
        consumePasteOffer(PasteOffer.Use.EMOJI_PICK)
        automaticSpace = false
        lastSpaceTap = 0
        commitOwnedEnglishForInsertion()
        commitAccepted(emoji, keepContext = false)
        lineParity.reset()
        updateKeyboard()
    }

    // MARK: - Suggestions

    /** What Space, Return and the highlighted suggestion insert. */
    private val acceptedText get() = selectedCandidate()

    private fun selectedCandidate(): String {
        finishConversion()
        if (session.language == TypingLanguage.NEPALI && session.isComposing) {
            val pending = pendingCorrection
            if (pending != null && candidatePage == 0 && !pendingCancelled && !pendingPaged && pagedChoice == null) return pending.correction
            if (pendingPaged) {
                if (candidatePage == 0) return orderedCandidates.firstOrNull() ?: session.roman
                return pagedChoice ?: displayedCandidates().getOrNull(1) ?: session.roman
            }
        }
        if (candidatePage == 0) return orderedCandidates.firstOrNull() ?: session.roman
        return pagedChoice ?: displayedCandidates().getOrNull(1) ?: session.roman
    }

    private fun refreshCandidates() {
        candidatePage = 0
        pagedChoice = null
        pendingCancelled = false
        pendingPaged = false
        pendingPagedCorrection = null
        completions = emptyList()
        completionRequest++
        if (!session.isComposing) { orderedCandidates = emptyList(); joinedAfter = null; joinedValue = null; return }
        // The engine already puts a learned word first.
        val values = session.candidates.take(30).toMutableList()
        addJoinedWord(values)
        orderedCandidates = values
        requestCompletions()
    }

    // MARK: - Converting in the background

    /**
     * Whether [value] goes into the text field at once and is converted after. A letter of a new
     * word only shows as typed, so nothing it writes depends on the engine. Other keys, English
     * and words taken up again from the text are converted first.
     */
    private fun convertsLater(value: String): Boolean {
        val word = convertedSession
        return value.length == 1 && value[0].lowercaseChar() in 'a'..'z' && word.language != TypingLanguage.ENGLISH &&
            word.tail == 0 && !word.continuesNepali && joinedAfter == null && word.composingText == word.roman
    }

    /** Takes in the pending letters now, waiting for their lookup when it is already running. */
    private fun finishConversion() {
        convertedSession = pending.finish() ?: return
        refreshCandidates()
        // The emoji on screen may name the word before these letters.
        suggestedEmoji = emojiFor(acceptedText)
    }

    private fun showConversion() {
        finishConversion()
        updateKeyboard()
    }

    /**
     * The emoji [word] names: the chosen Nepali spelling, the English word Nepali + EN keeps, or
     * the word typed in English mode. Never in password, email and link fields, and only an emoji
     * this phone can draw.
     */
    private fun emojiFor(word: String): String? {
        if (literalField) return null
        emojiLookup?.let { (looked, emoji) -> if (looked == word) return emoji }
        val emoji = runCatching { engine.emoji(word) }.getOrNull()?.takeIf { glyphs.hasGlyph(it) }
        emojiLookup = word to emoji
        return emoji
    }

    /** The emoji takes the place of the word. Tapping the typed letters after it brings them back. */
    private fun chooseEmoji(value: String) {
        hostSnapshot = null
        consumePasteOffer(PasteOffer.Use.EMOJI_PICK)
        clearSwipeChoice()
        hideAllSuggestions()
        confirmOwnership()
        if (literalField || value != suggestedEmoji) { updateKeyboard(); return }
        if (!session.isComposing) { chooseEnglishEmoji(value); return }
        val before = session.copy()
        val space = if (textFollowsWord) "" else " "
        session.cancel()
        endComposition()
        edit { it.commitText(value + space, 1) }
        tapped = TappedCompletion(value, before.roman, joined = shortcutEdge.joined)
        sessionBeforeTap = before
        automaticSpace = space.isNotEmpty()
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    /** Replaces the English word before the caret with its emoji. The typed word stays one tap away. */
    private fun chooseEnglishEmoji(value: String) {
        val plan = englishEmojiReplacement(session.language, englishWord, before(), after(1)) ?: run { updateKeyboard(); return }
        confirmOwnership()
        forgetTapped()
        edit { connection ->
            connection.beginBatchEdit()
            connection.deleteSurroundingText(plan.typed.length, 0)
            connection.commitText(value + plan.space, 1)
            connection.endBatchEdit()
        }
        tapped = TappedCompletion(value, plan.typed, joined = shortcutEdge.joined)
        englishWord = null
        automaticSpace = plan.space.isNotEmpty()
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    /** Only for a new word at the end of the text, never while a word already there is changed. */
    private val mayComplete get() = session.isComposing && !literalField && session.language != TypingLanguage.ENGLISH &&
        session.tail == 0 && !session.continuesNepali && !textFollowsWord && joinedAfter == null && session.composingText == session.roman && alternatives.isNotEmpty()

    /** Looked up off the main thread, so the typed letter and its spellings never wait for it. */
    private fun requestCompletions() {
        if (!mayComplete) return
        val request = completionRequest
        val roman = session.roman
        val language = session.language
        background.execute {
            if (request != completionRequest) return@execute
            val found = runCatching { engine.completions(roman, language) }.getOrDefault(emptyList())
            if (found.isNotEmpty()) handler.post { showCompletions(request, found) }
        }
    }

    private fun showCompletions(request: Int, found: List<String>) {
        // Pages already turned stay as they are.
        if (request != completionRequest || !mayComplete || candidatePage != 0) return
        completions = found.filter { it != session.roman && it !in alternatives }
        keyboard?.let { updateBar(it, literalField) }
    }

    /** How much of a completion is typed already; null for a spelling. */
    private fun typedPart(value: String) = if (value in completions) Completions.typedLength(value, alternatives) else null

    /**
     * Letters typed right before a word may be a new word or the start of that one (m before
     * aile). The new word comes first; both read as one is the next choice.
     */
    private fun addJoinedWord(values: MutableList<String>) {
        joinedValue = null
        val after = joinedAfter ?: return
        val whole = InputSession()
        whole.setLanguage(session.language)
        if (!whole.resume("", after, typedRoman[after] ?: "") || !whole.append(session.roman)) return
        val value = whole.candidates.firstOrNull() ?: return
        if (value in values) return
        joinedValue = value
        val first = values.indexOfFirst { it != session.roman }
        values.add(if (first < 0) values.size else first + 1, value)
    }

    private val alternatives: List<String> get() { finishConversion(); return orderedCandidates.filter { it != session.roman } }
    private fun pendingExtras(): List<String> {
        val typed = session.roman
        val listed = orderedCandidates.toSet()
        return nepaliLookup?.suggestions.orEmpty()
            .filter { it != typed && it !in listed && it != pendingPagedCorrection }
            .distinct()
    }

    /** English suggestions for a word Nepali + EN keeps in English, when no correction is pending or paged. */
    private fun englishOffers(): List<String> {
        if (session.language != TypingLanguage.NEPALI || !session.isComposing || pendingPaged || pendingCorrection != null) return emptyList()
        return EnglishAutocorrect.nepaliEnglishOffers(nepaliLookup, session.roman, alternatives)
    }

    private fun displayedCandidates(): List<String> {
        if (session.language == TypingLanguage.NEPALI && session.isComposing) {
            val pending = pendingCorrection
            if (pending != null && candidatePage == 0 && !pendingCancelled && !pendingPaged && pagedChoice == null) {
                return EnglishAutocorrect.nepaliPendingSlots(session.roman, pending.correction, session.candidates)
            }
            if (pendingPaged && candidatePage > 0) {
                return EnglishAutocorrect.nepaliPendingNextPage(
                    session.roman, alternatives, completions, pendingExtras(), pendingPagedCorrection, candidatePage - 1)
            }
        }
        val offers = englishOffers()
        if (offers.isNotEmpty()) {
            return EnglishAutocorrect.nepaliEnglishPage(session.roman, alternatives, completions, offers, candidatePage)
        }
        return Completions.page(session.roman, alternatives, completions, candidatePage)
    }

    private fun changeCandidatePage(offset: Int) {
        val swipeChoice = swipeAtCaret(literalField)
        if (!session.isComposing && !literalField && swipeChoice != null) {
            val count = Completions.pageCount(swipeChoice.alternatives.size, 0)
            swipeChoice.page = (swipeChoice.page + offset + count) % count
            updateKeyboard()
            return
        }
        if (!session.isComposing && caretWord != null && !literalField) {
            val pages = maxOf(1, (caretOthers().size + 1) / 2)
            candidatePage = (candidatePage + offset + pages) % pages
            pagedChoice = null
            updateKeyboard()
            return
        }
        if (!session.isComposing || literalField) return
        val pending = pendingCorrection
        if (pending != null && candidatePage == 0 && !pendingCancelled && !pendingPaged && pagedChoice == null) {
            pendingCancelled = true
            pendingPaged = true
            pendingPagedCorrection = pending.correction
        }
        if (session.language == TypingLanguage.NEPALI && pendingPaged) {
            val extras = pendingExtras()
            val count = EnglishAutocorrect.nepaliPendingPageCount(
                alternatives.size, completions.size, extras.size, correctionPresent = true)
            candidatePage = (candidatePage + offset + count) % count
            pagedChoice = if (candidatePage == 0) null else EnglishAutocorrect.nepaliPendingNextPage(
                session.roman, alternatives, completions, extras, pendingPagedCorrection, candidatePage - 1).getOrNull(1)
            updateKeyboard()
            return
        }
        val offers = englishOffers()
        val count = if (offers.isNotEmpty()) EnglishAutocorrect.nepaliEnglishPageCount(alternatives, completions)
            else Completions.pageCount(alternatives.size, completions.size)
        candidatePage = (candidatePage + offset + count) % count
        // The accepted word must always be one the user can see.
        val page = displayedCandidates()
        pagedChoice = if (candidatePage == 0) null else page.getOrNull(1)
        updateKeyboard()
    }

    private fun choose(value: String) {
        hostSnapshot = null
        consumePasteOffer(PasteOffer.Use.SUGGESTION_TAP)
        hideAllSuggestions()
        val swipeChoice = swipeAtCaret(literalField)
        if (!session.isComposing && swipeChoice != null && (value == swipeChoice.word || value in swipeChoice.alternatives)) {
            chooseSwipe(value)
            return
        }
        swipeRequest++
        swiped = null
        val pending = pendingCorrection
        if (session.isComposing && session.language == TypingLanguage.NEPALI) {
            if (pending != null) {
                when (value) {
                    pending.correction -> {
                        if (applyPendingBoundary(" ")) {
                            automaticSpace = true
                            lastSpaceTap = 0
                            shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
                        }
                        updateKeyboard()
                        return
                    }
                    pending.typed, session.roman -> {
                        commitPendingTyped()
                        return
                    }
                }
            }
            val lookup = nepaliLookup
            if (EnglishAutocorrect.isNepaliEnglishChoice(lookup, value, session.roman)) {
                chooseNepaliEnglish(lookup!!, value)
                return
            }
        }
        if (!session.isComposing && tapped?.autoCorrected == true && value == tapped?.typed) {
            restoreTypedLetters()
            return
        }
        if (!session.isComposing && value in fullStopChoices) { replaceFullStop(value); return }
        val english = englishWord
        if (!session.isComposing && englishSuggestionsEnabled && english != null && (value == english.word || value in english.suggestions)) { chooseEnglish(english, value); return }
        if (!session.isComposing && value == tapped?.typed) { restoreTypedLetters(); return }
        if (!session.isComposing) { replaceCaretWord(value); return }
        confirmOwnership()
        if (session.isComposing && value in completions) { complete(value); return }
        if (literalField || !session.isComposing || value !in listOf(session.roman) + alternatives) { updateKeyboard(); return }
        val after = joinedAfter
        if (after != null && value == joinedValue) { joinWords(after, value); return }
        // Reported after the word is written: the order of the suggestions must not change under it.
        val roman = session.roman
        val learns = !session.continuesNepali
        // A tap on the suggestion already shown first chose nothing new: it counts as a use.
        val shownFirst = orderedCandidates.firstOrNull()
        val space = if (textFollowsWord) "" else " "
        commit(value, space, keepContext = true)
        if (learns) remember(roman, value, picked = value != shownFirst)
        automaticSpace = space.isNotEmpty()
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    /** Commits a paged/All-suggestions English lookup choice over the owned Roman composition. */
    private fun chooseNepaliEnglish(lookup: EnglishWord, value: String) {
        if (literalField || !session.isComposing || value == session.roman || lookup.word != session.roman) {
            updateKeyboard(); return
        }
        if (!confirmOwnership()) { pendingCorrection = null; updateKeyboard(); return }
        val typed = session.roman
        val active = shownText.dropLast(convertedSession.tail)
        if (convertedSession.tail != 0 || !active.endsWith(typed) || !before(active.length + 1).endsWith(active)) {
            releaseComposition()
            pendingCorrection = null
            updateKeyboard()
            return
        }
        val leading = active.dropLast(typed.length)
        val space = if (textFollowsWord) "" else " "
        edit { it.commitText(leading + value + space, 1) }
        pending.clear()
        session.cancel()
        endComposition()
        pendingCorrection = null
        nepaliLookup = null
        tapped = TappedCompletion(value, typed, space, autoCorrected = true, joined = shortcutEdge.joined)
        automaticSpace = space.isNotEmpty()
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    /** Tapping the left typed Roman slot in Nepali + EN keeps the word as typed, no correction. */
    private fun commitPendingTyped() {
        if (!session.isComposing || literalField) { updateKeyboard(); return }
        if (!confirmOwnership()) { pendingCorrection = null; updateKeyboard(); return }
        val typed = session.roman
        val space = if (textFollowsWord) "" else " "
        session.cancel()
        endComposition()
        edit { it.commitText(typed + space, 1) }
        lineParity.typed(space)
        pendingCorrection = null
        nepaliLookup = null
        automaticSpace = space.isNotEmpty()
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    /**
     * Writes a whole word for unfinished letters. They are not a spelling of it, so they go into
     * neither the saved spellings nor typedRoman.
     */
    private fun complete(value: String) {
        val before = session.copy()
        if (!mayComplete || !session.complete(value)) { updateKeyboard(); return }
        endComposition()
        edit { it.commitText("$value ", 1) }
        tapped = TappedCompletion(value, before.roman, joined = shortcutEdge.joined)
        sessionBeforeTap = before
        automaticSpace = true
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    private fun forgetTapped() { tapped = null; sessionBeforeTap = null }

    /** The completion or correction just applied, while the caret is still beside it. */
    private fun tappedAtCaret(literal: Boolean): TappedCompletion? {
        val word = tapped ?: return null
        val settingOff = !EnglishAutocorrect.restoreOffered(autoCorrectEnglish, word.autoCorrected)
        if (literal || session.isComposing || hasSelection() || settingOff ||
            word.written(before(), after(1)) == null) forgetTapped()
        return tapped
    }

    /** A wrong tap or automatic correction: the typed letters come back as the word being typed. */
    private fun restoreTypedLetters() {
        hostSnapshot = null
        val word = tappedAtCaret(literalField)
        val typed = sessionBeforeTap
        val beforeText = before()
        val written = word?.written(beforeText, after(1))
        if (typed == null && word != null && written != null &&
            (session.language == TypingLanguage.ENGLISH || word.autoCorrected)) {
            val restored = word.restored(written)
            val auto = word.autoCorrected
            forgetTapped()
            automaticSpace = false
            lastSpaceTap = 0
            if (auto) suppressedCorrections += word.typed.lowercase()
            edit { connection ->
                connection.beginBatchEdit()
                connection.deleteSurroundingText(written.length, 0)
                connection.commitText(restored, 1)
                connection.endBatchEdit()
            }
            lineParity.replace(written, restored)
            pendingCorrection = null
            updateKeyboard()
            return
        }
        forgetTapped()
        if (typed == null || written == null) { updateKeyboard(); return }
        session = typed
        compositionGeneration = inputGeneration
        automaticSpace = false
        edit { connection ->
            connection.beginBatchEdit()
            connection.deleteSurroundingText(written.length, 0)
            refreshMarked()
            connection.endBatchEdit()
        }
        lineParity.reset()
        refreshCandidates()
        updateKeyboard()
    }

    /** Everything the bar could show for the word being typed or the word at the caret. */
    private fun allSuggestions(literal: Boolean): Triple<List<String>, String, String>? {
        if (literal) return null
        if (session.isComposing) {
            val pending = pendingCorrection
            val includeLookup = pending != null || pendingPaged
            val values = EnglishAutocorrect.nepaliAllSlots(
                roman = session.roman,
                alternatives = alternatives,
                completions = completions,
                lookupSuggestions = if (includeLookup) nepaliLookup?.suggestions.orEmpty() else englishOffers(),
                correction = pending?.correction,
            )
            return Triple(values, acceptedText, session.roman)
        }
        swipeAtCaret(literal)?.let { return Triple(listOf(it.word) + it.alternatives, it.word, "") }
        if (englishSuggestionsEnabled) englishWord?.let {
            val pending = pendingCorrection
            val selected = if (session.language == TypingLanguage.ENGLISH && pending != null) pending.correction else it.word
            if (it.suggestions.isNotEmpty() || pending != null) {
                return Triple((listOf(it.word) + it.suggestions).distinct(), selected, it.word)
            }
        }
        val word = caretWord ?: return null
        val others = caretOthers()
        return if (others.isEmpty()) null else Triple(listOf(word.text) + others, word.text, tapped?.typed ?: caretRoman)
    }

    private fun completionParts() = completions.associateWith { typedPart(it) ?: 0 }

    private fun toggleAllSuggestions() {
        if (candidatePanel != null) { hideAllSuggestions(); updateKeyboard(); return }
        swipeRequest++
        val all = allSuggestions(literalField) ?: return
        val frame = root ?: return
        val view = keyboard ?: return
        val palette = colors ?: return
        view.cancelTouches()
        val panel = CandidatePanel(this, palette, { choose(it) }, { openMyWord() }, { reportWord() })
        frame.addView(panel, view.pagePlace(belowBar = true))
        panel.show(all.first, all.second, all.third, completionParts())
        showRows(panel, literalField)
        candidatePanel = panel
        view.keysHidden = true
        updateKeyboard()
    }

    /**
     * Opens the form in the browser with this word filled in. Only the word and its spellings go there,
     * never the rest of the message, and nothing is sent until Send is pressed on the form.
     */
    private fun reportWord() {
        val (values, gave, typed) = allSuggestions(literalField) ?: return
        // A word from My words is never reported: the report would carry it.
        if (savedEntry(literalField) != null) return
        val report = WordReport(swipeAtCaret(literalField)?.choice?.roman ?: typed, gave, values, language = session.language)
        hideAllSuggestions()
        updateKeyboard()
        report.open(this)
    }

    private fun hideAllSuggestions() {
        val panel = candidatePanel ?: return
        root?.removeView(panel)
        candidatePanel = null
        keyboard?.keysHidden = panelOpen
    }

    // MARK: - My words

    /** The list changed, here or in the app: the word being typed and the one at the caret are looked up again. */
    private fun loadMyWords() {
        myWords.load()
        caretWord = null
        caretChoices = emptyList()
        if (session.isComposing) { session.refresh(); refreshCandidates() }
        updateKeyboard()
    }

    /** The entry the word in the full list comes from. Asked while that list is open, not on each key. */
    private fun savedEntry(literal: Boolean): MyWords.Entry? {
        val shown = if (session.language == TypingLanguage.ENGLISH) null else allSuggestions(literal)
        if (shown == null) return null
        swipeAtCaret(literal)?.let { last ->
            // The other choices may hold a saved word too, from another spelling of the same path.
            return myWords.entry(last.choice.roman, last.word, session.language)
                ?: last.others.firstNotNullOfOrNull { other -> myWords.entry(other.roman, other.text, session.language)?.takeIf { it.word in other.text } }
        }
        if (!session.isComposing) {
            // The suggestions of a finished word are for the Roman it was looked up by, known or not.
            val word = caretWord?.text ?: shown.second
            return myWords.entry(WordRow.finished(caretRoman, word), word, session.language)
        }
        // A word taken up again is known by what stands in the text, too.
        return myWords.entry(session.roman, if (session.continuesNepali) shown.second else "", session.language)
    }
    private fun spellingToAdd(literal: Boolean) =
        WordRow.spelling(session.roman, literal, typesDirectly, session.continuesNepali, session.language)

    private fun showRows(panel: CandidatePanel, literal: Boolean) {
        val entry = savedEntry(literal)
        panel.showRows(WordRow.of(entry, spellingToAdd(literal), editorInfo?.imeOptions ?: 0), reports = entry == null)
    }

    private fun openMyWord() {
        val entry = savedEntry(literalField)
        if (entry != null) { hideAllSuggestions(); updateKeyboard(); openMyWords(entry.roman); return }
        val roman = spellingToAdd(literalField) ?: return
        val frame = root ?: return
        val view = keyboard ?: return
        val palette = colors ?: return
        // Whole words offered for unfinished letters, and the word after joined to this one, are not spellings of it.
        val choices = alternatives.filter { it != joinedValue && it.length <= 64 } + roman
        hideAllSuggestions()
        view.cancelTouches()
        swipeRequest++
        val panel = AddWordPanel(this, palette, view.barHeight.toInt(), roman, choices,
            onSave = { value -> myWords.change(saving = MyWords.Entry(roman, value))?.message.also { if (it == null) hideAddWord() } },
            onOther = { hideAddWord(); openMyWords(roman) }, onClose = { hideAddWord() })
        frame.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, view.height))
        view.keysHidden = true
        view.roundButtonsCovered = true
        addWordPanel = panel
        coverBar(view)
        updateKeyboard()
    }
    private fun hideAddWord() {
        val panel = addWordPanel ?: return
        root?.removeView(panel)
        addWordPanel = null
        keyboard?.keysHidden = false
        keyboard?.roundButtonsCovered = false
        uncoverBar()
    }
    /** The form for [roman] in the app. The spelling goes only to NepType's own screen. */
    private fun openMyWords(roman: String) {
        // Before the phone is first unlocked the app cannot open, and the keyboard carries on.
        runCatching { startActivity(MyWordsActivity.intent(this, roman).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // MARK: - Changing a finished word

    private val caretRoman: String get() {
        val word = caretWord ?: return ""
        return if (word.isRoman) word.text else typedRoman[word.text] ?: ""
    }

    private fun updateCaretWord(literal: Boolean) {
        val word = if (literal || typesDirectly || session.isComposing || session.language == TypingLanguage.ENGLISH || atShortcut() || hasSelection()) null
        else WordAtCaret.find(before(48), after(48))
        if (word == null) {
            if (caretWord != null) { caretWord = null; caretChoices = emptyList(); candidatePage = 0; pagedChoice = null }
            return
        }
        if (word == caretWord) return
        if (word.text != caretWord?.text) {
            candidatePage = 0
            pagedChoice = null
            val roman = if (word.isRoman) word.text else typedRoman[word.text] ?: WordAtCaret.romanize(word.text)
            val lookup = InputSession()
            lookup.setLanguage(session.language)
            val found = (if (roman.isEmpty() || !lookup.append(roman)) emptyList() else lookup.candidates.take(30))
                .filter { it != word.text && !(it == roman && typedRoman[word.text] == null) }
            val own = if (word.isRoman) word.text else typedRoman[word.text] ?: ""
            caretChoices = found.filter { it != own }
        }
        caretWord = word
    }

    /** The Roman typed for the word at the caret, then its other spellings. */
    private fun caretOthers(): List<String> {
        val word = caretWord ?: return emptyList()
        return (listOfNotNull(tapped?.typed, caretRoman.ifEmpty { null }) + caretChoices).distinct().filter { it != word.text }
    }

    /** The word as it is, then other spellings; a word with none shows nothing. */
    private fun caretPage(): List<String> {
        val word = caretWord ?: return emptyList()
        val others = caretOthers()
        if (others.isEmpty()) return emptyList()
        return listOf(word.text) + others.drop(candidatePage * 2).take(2)
    }

    /** Replaces the word under the caret in one batch, only if it is still there. */
    private fun replaceCaretWord(value: String) {
        val word = caretWord
        if (literalField || word == null || value == word.text || WordAtCaret.find(before(48), after(48)) != word) { updateKeyboard(); return }
        val roman = caretRoman.ifEmpty { if (word.isRoman) word.text else WordAtCaret.romanize(word.text) }
        replaceText(word.before, word.after, value, roman)
    }

    private fun replaceText(before: String, after: String, value: String, roman: String) {
        edit { connection ->
            connection.beginBatchEdit()
            connection.deleteSurroundingText(before.length, after.length)
            connection.commitText(value, 1)
            connection.endBatchEdit()
        }
        if (value != roman && roman.isNotEmpty() && typedRoman.size < 400) typedRoman[value] = roman
        session.reset()
        lineParity.reset()
        automaticSpace = false
        caretWord = null
        updateKeyboard()
    }

    /** The word being typed and the one right after it become one word. */
    private fun joinWords(after: String, value: String) {
        val before = session.roman
        val rest = typedRoman[after] ?: if (after.all { it.code < 128 }) after else WordAtCaret.romanize(after)
        edit { // both edits are one step
            releaseComposition()
            if (before(before.length).endsWith(before) && after(after.length).startsWith(after)) replaceText(before, after, value, before + rest)
        }
        updateKeyboard()
    }

    /**
     * A letter typed against a finished word corrects that word: the whole word is composed
     * again with the new letter at the caret, so the suggestions are for all of it. Returns
     * false when the letter starts a new word.
     */
    private fun correctTouchedWord(value: String): Boolean {
        if (literalField || isComposing || session.language == TypingLanguage.ENGLISH) return false
        if (value.length != 1 || value[0].lowercaseChar() !in 'a'..'z' || hasSelection()) return false
        val following = after()
        val word = TouchedWord.find(if (atShortcut()) "" else before(), following) ?: return false
        if (word.before.isEmpty()) {
            if (word.editable) joinedAfter = word.after
            return false
        }
        if (!word.editable) {
            // Part of an email, a link or code: only the letter goes in.
            insert(value)
            return true
        }
        session.reset()
        if (!session.resume(word.before, word.after, typedRoman[word.text] ?: "")) return false
        session.append(value)
        val next = following.getOrNull(word.after.length)
        textFollowsWord = next != null && next != '\n'
        compositionGeneration = inputGeneration
        refreshCandidates()
        edit { connection ->
            connection.beginBatchEdit()
            connection.deleteSurroundingText(word.before.length, word.after.length)
            refreshMarked()
            connection.endBatchEdit()
        }
        return true
    }

    // MARK: - English words and automatic correction

    private val inputType get() = editorInfo?.inputType ?: InputType.TYPE_NULL
    private val autoCorrectEnglish get() = KeyboardSettings.autoCorrectEnglish(prefs)

    // MARK: - Swipe typing

    private var swipeKept = false

    /** Whether our own edit made the app restart the same field, with the swiped word still at the caret. */
    private fun swipeSurvives(next: EditorInfo?): Boolean {
        val last = swiped ?: return false
        val fields = listOf(editorInfo, next).map { it?.let { f -> InputRestart.Field.of(f.packageName, f.fieldId, f.inputType) } }
        if (!InputRestart.keepsPage(true, fields[0], fields[1], SystemClock.uptimeMillis() - lastOwnEdit)) return false
        val caret = next?.initialSelEnd ?: -1
        val written = last.word + " "
        if (caret < written.length || next?.initialSelStart != caret || !before(written.length).endsWith(written)) return false
        last.restartedAt = caret
        return true
    }

    private fun clearSwipeChoice() {
        swipeRequest++
        swiped = null
    }

    /** The swiped word was undone, or the caret, field or mode changed: it does not count as used. */
    private fun dropSwipe() {
        clearSwipeChoice()
        swipedUse = null
    }

    /** The person went on after a swipe, so a learned word it wrote counts as used. */
    private fun useSwiped() {
        val (choice, generation) = swipedUse ?: return
        swipedUse = null
        if (generation == inputGeneration) remember(choice.roman, choice.text, picked = false)
    }

    /** The swiped word while the caret is still right after the word and space we inserted. */
    private fun swipeAtCaret(literal: Boolean): SwipedWord? {
        val choice = swiped ?: return null
        if (literal || page != Page.LETTERS || isComposing || hasSelection() || !suggestionsAllowed(inputType) || inputGeneration != choice.generation) {
            swiped = null
            return null
        }
        val tail = choice.word + " "
        val there = before(tail.length).endsWith(tail)
        if (there) choice.seen = true
        if (!there && (choice.seen || !withinOwnEditGrace)) { swiped = null; return null }
        return swiped
    }

    private fun swipePage(): List<String> {
        val choice = swipeAtCaret(literalField) ?: return emptyList()
        return Completions.page(choice.word, choice.alternatives, emptyList(), choice.page)
    }

    private fun swipeLetterCase(hasTypedComposition: Boolean): String =
        SwipeRules.letterCase(shift == Shift.LOCKED, shift == Shift.ON, hasTypedComposition, uppercase)

    override fun canSwipe(): Boolean = swipeEligible

    override fun onKeyTouchStart() {
        clearSwipeChoice()
    }

    override fun onSwipeStart() {
        swipeRequest++
        swipeStartInputGeneration = inputGeneration
        swipeStartMode = mode
    }

    /** Whether a swipe may be decoded here now. */
    private fun maySwipe() = KeyboardSettings.swipeTyping(prefs) && !literalField && !typesDirectly &&
        convertedSession.tail == 0 && !hasSelection() && suggestionsAllowed(inputType) && page == Page.LETTERS

    /**
     * What a swipe writes for the Nepali + EN or All Nepali word being typed: the choice Space would
     * write, but never an English correction, as when the person taps their own word.
     */
    private val wordBeforeSwipe: String get() = when {
        !isComposing -> ""
        pendingCorrection == null -> acceptedText
        else -> session.roman
    }

    override fun onSwipe(points: List<Pair<Float, Float>>, keys: List<SwipeKey>) {
        if (!maySwipe() || inputGeneration != swipeStartInputGeneration || mode != swipeStartMode) return
        showConversion() // the swipe follows every letter typed before it
        val request = ++swipeRequest
        val generation = inputGeneration
        val startMode = mode
        val expectedComposition = englishComposition
        val expectedWord = session.roman to wordBeforeSwipe
        val letterCase = swipeLetterCase(expectedComposition.isNotEmpty() || isComposing)
        val sentence = session.copy()
        if (sentence.isComposing) sentence.select(expectedWord.second)
        background.execute {
            val start = SystemClock.elapsedRealtimeNanos()
            val choices = if (sentence.language == TypingLanguage.ENGLISH) engine.swipe(points, keys, letterCase).map { SwipeChoice(it, it) }
                else sentence.swipe(points, keys, letterCase)
            if (BuildConfig.DEBUG) {
                val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                android.util.Log.d("NepTypeSwipe", "decode %.2f ms ok=%s".format(ms, choices.isNotEmpty()))
            }
            if (choices.isEmpty()) return@execute
            handler.post {
                if (request != swipeRequest) return@post
                val drop = SwipeRules.dropReason(
                    requestStale = false,
                    literal = literalField,
                    insideWord = convertedSession.tail != 0,
                    selection = hasSelection(),
                    lettersPage = page == Page.LETTERS,
                    sameMode = mode == startMode,
                    settingOn = KeyboardSettings.swipeTyping(prefs),
                    suggestions = suggestionsAllowed(inputType),
                    generationChanged = inputGeneration != generation,
                    compositionChanged = englishComposition != expectedComposition || session.roman to wordBeforeSwipe != expectedWord,
                    compositionOwnerInvalid = expectedComposition.isNotEmpty() && !englishOwnershipValid(),
                )
                if (drop == null) applySwipe(choices)
            }
        }
    }

    /** Finishes the word being typed, if there is one, and writes the swiped word and a space. */
    private fun applySwipe(choices: List<SwipeChoice>) {
        val connection = ic ?: return
        endStep()
        connection.beginBatchEdit()
        try {
            val finished = englishComposition.isNotEmpty() || isComposing
            beforeSwiped = ""
            if (englishComposition.isNotEmpty()) {
                if (!commitEnglishBoundary(" ")) return
            } else if (isComposing) {
                if (!confirmOwnership()) return
                val word = wordBeforeSwipe
                val shown = shownText.length
                val space = if (SwipeRules.needsLeadingSpace(before(shown + 2).dropLast(shown) + word)) " " else ""
                if (word == acceptedText) commitAccepted(space, keepContext = true) else commit(word, space, keepContext = true)
            }
            useSwiped()
            val prefix = if (!finished && SwipeRules.needsLeadingSpace(before(2))) " " else ""
            val before = if (session.language == TypingLanguage.ENGLISH) null else session.copy()
            if (!writeSwiped(choices.first(), choices.drop(1), prefix, before)) return
            if (before != null) swipedUse = choices.first() to inputGeneration
        } finally {
            beforeSwiped?.let { word -> if (word.isNotEmpty()) edit { it.commitText(word, 1) } }
            beforeSwiped = null
            connection.endBatchEdit()
            updateKeyboard()
        }
    }

    /**
     * Writes a swiped word and its space over the last [replacing] characters, and gives the next
     * word the same sentence as if the word had been typed.
     */
    private fun writeSwiped(choice: SwipeChoice, others: List<SwipeChoice>, prefix: String, before: InputSession?, replacing: Int = 0, caret: Int? = null): Boolean {
        forgetTapped()
        englishWord = null
        pendingCorrection = null
        nepaliLookup = null
        val text = "$prefix${choice.text} "
        val finished = beforeSwiped.orEmpty()
        beforeSwiped = null
        if (!edit { connection ->
            connection.beginBatchEdit()
            // Marked and replaced in one edit where the app would drop a second one.
            if (replacing > 0 && caret != null) connection.replaceBefore(caret, replacing)
            else if (replacing > 0) connection.deleteSurroundingText(replacing, 0)
            connection.commitWords(finished, text)
            connection.endBatchEdit()
        }) return false
        if (before != null) {
            session = before.copy().also { it.swiped(choice) }
            if (choice.text != choice.roman && typedRoman.size < 400) typedRoman[choice.text] = choice.roman
        }
        swiped = SwipedWord(choice, others, before, inputGeneration)
        automaticSpace = true
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        lineParity.typed(text)
        return true
    }

    /** Tapping an alternative replaces the swiped word and its space. */
    private fun chooseSwipe(value: String) {
        val last = swipeAtCaret(literalField) ?: return
        val choice = last.others.firstOrNull { it.text == value }
        val written = last.word + " "
        if (choice == null || value == last.word || !before(written.length).endsWith(written) ||
            after(1).firstOrNull()?.isLetterOrDigit() == true) { updateKeyboard(); return }
        dropSwipe()
        val others = SwipeRules.alternativesAfterReplace(last.choice, last.others, choice)
        if (writeSwiped(choice, others, "", last.before, replacing = written.length, caret = last.restartedAt) && last.before != null) remember(choice.roman, value)
        updateKeyboard()
    }

    /**
     * Looks up English suggestions for the active word, in English and (when Auto-correct
     * English is on) Nepali + EN, using the full line and the keyboard's owned word once.
     */
    private fun updateEnglishWord(literal: Boolean) {
        val language = convertedSession.language
        val type = inputType
        val autoOn = autoCorrectEnglish
        val suggestionsOn = suggestionsAllowed(type)
        // Skip the editor read entirely when this field/mode can never show an English word.
        val mayLookup = (language == TypingLanguage.ENGLISH && !literal) ||
            (language == TypingLanguage.NEPALI && autoOn && !literal && suggestionsOn)
        if (!mayLookup) {
            englishWord = null
            nepaliLookup = null
            pendingCorrection = null
            return
        }
        var activeNepali: InputSession? = null
        if (language == TypingLanguage.NEPALI) {
            if (isComposing) {
                val current = session
                if (current.isComposing && current.tail == 0 && current.language == TypingLanguage.NEPALI) activeNepali = current
            }
            // Nepali + EN only looks up a correction for the active Roman word at its end.
            if (activeNepali == null) {
                englishWord = null
                nepaliLookup = null
                pendingCorrection = null
                return
            }
        }
        val ownedLength = if (language == TypingLanguage.ENGLISH && autoOn && englishComposition.isNotEmpty() && !literal)
            englishComposition.length else 0
        val limits = OwnedWordContext.readLimits(language, lineParity.state?.startKnown == true, ownedLength)
        var snapshot = hostSnapshotFor(limits.before, limits.after)
        if (OwnedWordContext.needsWiderEnglishRead(snapshot.before, limits)) {
            snapshot = hostSnapshotFor(OwnedWordContext.LINE_CAP, limits.after)
        }
        val selection = snapshot.hasSelection
        selectionActive = selection
        val allowEnglish = EnglishField.englishSuggestionsAllowed(language, literal, type) && !selection
        val allowNepali = autoOn && language == TypingLanguage.NEPALI && !literal && !selection && suggestionsOn
        // Main's English emoji suggestion still needs the word when suggestions are off or a
        // composition/selection is active; automatic correction stays off in those cases.
        val allowEmojiWord = language == TypingLanguage.ENGLISH && !literal && !selection
        if (!allowEnglish && !allowNepali && !allowEmojiWord) {
            englishWord = null
            nepaliLookup = null
            pendingCorrection = null
            return
        }
        val ownedBefore = when (language) {
            TypingLanguage.ENGLISH -> if (autoOn && englishComposition.isNotEmpty() && !literal) englishComposition else ""
            else -> activeNepali?.romanBeforeCaret ?: ""
        }
        val ownedAfter = if (language == TypingLanguage.NEPALI) activeNepali?.let { it.roman.takeLast(it.tail) } ?: "" else ""
        val hostBefore = snapshot.before
        val hostAfter = snapshot.after
        val clipped = OwnedWordContext.clippedBefore(hostBefore)
        var context = OwnedWordContext.build(hostBefore, hostAfter, ownedBefore, ownedAfter, clipped)
        if (atShortcut()) {
            val apart = shortcutEdge.apart(context.before)
            if (apart == null) {
                englishWord = null
                nepaliLookup = null
                pendingCorrection = null
                return
            }
            context = context.copy(before = apart)
        }
        val state = lineParity.ensure(context.before, context.clippedBefore)
        val mode = if (language == TypingLanguage.ENGLISH) TypingLanguage.ENGLISH else TypingLanguage.NEPALI
        val romanBefore = if (language == TypingLanguage.NEPALI && activeNepali != null) {
            OwnedWordContext.withRomanContext(activeNepali.context, activeNepali.romanBeforeCaret)
        } else null
        val engineBefore = romanBefore ?: context.before
        val engineClipped = if (romanBefore != null) false else context.clippedBefore
        val engineState = EnglishAutocorrect.engineStateForRomanContext(state, substituted = romanBefore != null)
        val result = runCatching {
            // What this session writes for the word: the engine offers English beside it only when that is the word itself.
            engine.englishSuggestions(engineBefore, context.after, mode, engineClipped, engineState,
                written = activeNepali?.candidates?.firstOrNull())
        }.getOrNull()
        if (language == TypingLanguage.ENGLISH) {
            englishWord = if (allowEnglish || allowEmojiWord) result else null
            nepaliLookup = null
            if (allowEmojiWord && !suggestionsOn) {
                pendingCorrection = null
                return
            }
        } else {
            nepaliLookup = if (allowNepali) result else null
            englishWord = null
        }
        val ownedWord = when (language) {
            TypingLanguage.ENGLISH -> if (autoOn && englishComposition.isNotEmpty() && !literal) englishComposition else null
            TypingLanguage.NEPALI -> activeNepali?.romanBeforeCaret
            else -> null
        }
        val lookup = if (language == TypingLanguage.ENGLISH) englishWord else nepaliLookup
        val computed = if (!allowEnglish && !allowNepali) null else EnglishAutocorrect.pending(
            lookup = lookup,
            enabled = autoOn,
            language = language,
            inputType = type,
            literalField = literal,
            hasSelection = selection,
            suppressed = suppressedCorrections,
            ownedWord = ownedWord,
            atWordEnd = if (language == TypingLanguage.NEPALI) activeNepali?.tail == 0 else true,
        )
        pendingCorrection = if (language == TypingLanguage.NEPALI &&
            (pendingCancelled || pendingPaged || candidatePage != 0 || pagedChoice != null)) null else computed
    }
    /** Converts pending letters and refreshes the pending correction before a boundary acts. */
    private fun refreshEnglishForBoundary(): PendingCorrection? {
        // Re-read the editor before a boundary acts, so a moved caret or changed document is seen.
        hostSnapshot = null
        return AutocorrectBoundary.pending(
            hasPendingLetters = !pending.isEmpty,
            finishConversion = ::finishConversion,
            updateEnglishWord = { if (!literalField) updateEnglishWord(literalField) },
            readPending = { pendingCorrection },
        )
    }

    /** Preserves an active English composition/restore text before an emoji or paste insertion. */
    private fun commitOwnedEnglishForInsertion() {
        if (englishComposition.isNotEmpty()) {
            val word = EnglishAutocorrect.composedTextForInsertion(englishComposition, englishOwnershipValid())
            if (word != null) edit { it.commitText(word, 1) }
            else { edit { it.finishComposingText() }; lineParity.reset() }
            clearEnglishCompositionState()
        }
        if (tapped?.autoCorrected == true) forgetTapped()
    }

    /** The host can turn word suggestions off, though the word at the caret is still known for its emoji. */
    private val englishSuggestionsEnabled get() = suggestionsAllowed(editorInfo?.inputType ?: 0)

    /** The typed word, then the two best suggestions; pending correction uses exact three slots. */
    private fun englishPage(): List<String> {
        if (session.language == TypingLanguage.ENGLISH && pendingCorrection != null) {
            return EnglishAutocorrect.englishPage(englishWord, pendingCorrection)
        }
        return englishPageValues(englishSuggestionsEnabled, englishWord)
    }

    /**
     * A tap on a suggestion replaces the typed word with it and a space; a tap on the typed
     * word keeps it and adds the space. The typed word stays one tap away afterwards.
     */
    private fun chooseEnglish(english: EnglishWord, value: String) {
        if (literalField || hasSelection()) { updateKeyboard(); return }
        val pending = pendingCorrection?.takeIf { it.typed == english.word && session.language == TypingLanguage.ENGLISH }
        if (englishComposition.isNotEmpty()) {
            if (!englishOwnershipValid() || englishComposition != english.word || after(1).firstOrNull()?.isLetterOrDigit() == true) {
                dropEnglishComposition()
                updateKeyboard()
                return
            }
            val space = if (after(1).firstOrNull()?.isWhitespace() == true) "" else " "
            confirmOwnership()
            forgetTapped()
            edit { connection -> connection.commitText(value + space, 1) }
            val typedWord = english.word
            englishComposition = ""
            englishBaseBefore = ""
            englishWord = null
            pendingCorrection = null
            lineParity.typed(value + space)
            if (value != typedWord) {
                tapped = TappedCompletion(value, typedWord, boundary = space,
                    autoCorrected = pending != null && value == pending.correction, joined = shortcutEdge.joined)
            }
            automaticSpace = space.isNotEmpty()
            lastSpaceTap = 0
            shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
            updateKeyboard()
            return
        }
        if (!before(english.word.length).endsWith(english.word) || after(1).firstOrNull()?.isLetterOrDigit() == true) { updateKeyboard(); return }
        val space = if (after(1).firstOrNull()?.isWhitespace() == true) "" else " "
        confirmOwnership()
        forgetTapped()
        edit { connection ->
            connection.beginBatchEdit()
            if (value != english.word) connection.deleteSurroundingText(english.word.length, 0)
            connection.commitText(if (value == english.word) space else value + space, 1)
            connection.endBatchEdit()
        }
        if (value != english.word) tapped = TappedCompletion(value, english.word, boundary = space, joined = shortcutEdge.joined)
        englishWord = null
        pendingCorrection = null
        automaticSpace = space.isNotEmpty()
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        updateKeyboard()
    }

    // MARK: - Purnabiram or full stop

    private fun updateFullStopChoices(literal: Boolean) {
        val context = if (literal || typesDirectly || session.isComposing || atShortcut()) "" else before(48)
        fullStopChoices = if ((context.endsWith("।") || context.endsWith(".")) && !hasSelection()) engine.fullStopChoices(context, session.language) else emptyList()
    }

    /** Nepali uses both marks, so the one just written can be swapped for the other. */
    private fun replaceFullStop(mark: String) {
        val written = fullStopChoices.firstOrNull()
        val length = if (written == null) 0 else PickedWord.swapped(before(written.length), written)
        if (literalField || mark == written || length == 0) { updateKeyboard(); return }
        edit { connection ->
            connection.beginBatchEdit()
            connection.deleteSurroundingText(length, 0)
            connection.commitText(mark, 1)
            connection.endBatchEdit()
        }
        automaticSpace = false
        lastSpaceTap = 0
        updateKeyboard()
    }

    /**
     * Reports a tap on a suggestion to the engine's learning; [picked] is false when the
     * first suggestion was written without a tap. Literal fields never learn, nor do fields
     * that ask keyboards not to, as incognito ones do.
     */
    private fun remember(roman: String, value: String, picked: Boolean = true) {
        if (!LearnedChoices.mayLearn(literalField, editorInfo?.imeOptions ?: 0)) return
        if (picked) learned.pick(roman, value, session.language, keyboard = true)
        else learned.use(roman, value, session.language)
        InputSession.learned = learned.preferences
    }

    // MARK: - Composition

    private fun refreshMarked() {
        val text = shownText
        val tail = convertedSession.tail
        edit { connection ->
            connection.setComposingText(text, 1)
            if (text.isEmpty()) connection.finishComposingText()
            else if (tail > 0) {
                // The caret stays where the letter was typed, inside the word.
                val caret = connection.getExtractedText(ExtractedTextRequest(), 0)?.let { it.startOffset + it.selectionEnd }
                if (caret != null) { connection.setSelection(caret - tail, caret - tail); history.cursorInMarked(tail) }
            }
        }
    }

    /** Replaces the composing word and ends the composition, boundary included. */
    private fun commit(value: String, boundary: String, keepContext: Boolean) {
        if (!session.isComposing) return
        if (value != session.roman && value != session.composingText && typedRoman.size < 400) typedRoman[value.trim { isPunctuation(it) || it == '\u00a0' }] = session.roman.trim(::isPunctuation)
        if (session.select(value)) session.commit(keepContext, keepContext) else session.cancel()
        endComposition()
        commitWord(value + boundary)
    }

    /**
     * The finished word while a swipe is written after it, or null. Both go into the field in one
     * edit: an app that restarts the field after every edit would drop the second.
     */
    private var beforeSwiped: String? = null

    private fun commitWord(text: String): Boolean {
        if (beforeSwiped == null) return edit { it.commitText(text, 1) }
        beforeSwiped = text
        return true
    }

    private fun commitAccepted(boundary: String = "", keepContext: Boolean) {
        confirmOwnership()
        // A word typed elsewhere must never be written into a protected field.
        if (literalField) forgetComposition()
        if (session.isComposing) {
            val roman = session.roman
            val written = acceptedText
            val first = candidatePage == 0 && !session.continuesNepali && written == orderedCandidates.firstOrNull()
            commit(written, boundary, keepContext)
            if (first) remember(roman, written, picked = false)
        } else if (boundary.isNotEmpty()) insert(boundary)
    }

    private fun endComposition() {
        compositionGeneration = -1
        textFollowsWord = false
        refreshCandidates()
    }

    /** Stop tracking the word without writing anything. */
    private fun forgetComposition() {
        unmarkedWord = null
        pending.clear()
        session.reset()
        automaticSpace = false
        endComposition()
    }

    /** Leave the Roman word where it is and stop tracking it. */
    private fun releaseComposition() {
        if (!isComposing) return
        forgetComposition()
        edit { it.finishComposingText() }
    }

    /**
     * A restart ends the marked text in the field, so the next letter would write the whole word
     * again after itself. Remember where the word stands, or leave it as typed if it moved.
     */
    private fun findUnmarkedWord(selectionStart: Int, selectionEnd: Int) {
        val english = englishComposition.isNotEmpty()
        if (literalField || (!english && !isComposing)) return
        hostSnapshot = null
        val word = if (english) englishComposition else shownText
        val tail = if (english) 0 else convertedSession.tail
        val region = InputRestart.wordRegion(word, tail, selectionStart, selectionEnd, before(word.length - tail), after(tail))
        when {
            region != null -> unmarkedWord = region
            english -> releaseEnglishComposition()
            else -> releaseComposition()
        }
    }

    /** Called before every edit: is the word still the one we are composing? */
    private fun confirmOwnership(): Boolean {
        if (!isComposing) return true
        if (compositionGeneration != inputGeneration) { forgetComposition(); history.forget(); return false }
        // Reads are answered after our earlier edits, so this sees the editor as it is.
        val composingPrefix = shownText.dropLast(convertedSession.tail)
        if (!before(composingPrefix.length + 1).endsWith(composingPrefix) || hasSelection()) {
            releaseComposition()
            return false
        }
        return true
    }

    // MARK: - Owned English word and boundary corrections

    private fun isEnglishWordChar(c: Char): Boolean =
        c.code < 128 && (c.isLetter() || c == '\'' || c == '’')

    /** Seed line parity before the first tracked character, without failing closed on a clipped line. */
    private fun ensureLineState(): LineState {
        lineParity.state?.let { return it }
        val snapshot = hostSnapshotFor(OwnedWordContext.LINE_CAP, OwnedWordContext.AFTER_CAP)
        return lineParity.seed(snapshot.before, OwnedWordContext.clippedBefore(snapshot.before))
    }

    /** True while the composing word is still exactly the text before the caret. */
    private fun englishOwnershipValid(): Boolean {
        if (englishComposition.isEmpty()) return true
        if (hasSelection()) return false
        val host = before(englishComposition.length + 1)
        if (host.endsWith(englishComposition)) return true
        // Some hosts omit composing text from surrounding context: the unchanged prefix remains.
        val expected = englishBaseBefore.takeLast(minOf(englishBaseBefore.length, englishComposition.length + 1))
        return host == expected
    }

    /** The word is no longer where it was typed. */
    private fun dropEnglishComposition() {
        clearEnglishCompositionState()
        history.forget()
    }

    private fun clearEnglishCompositionState() {
        unmarkedWord = null
        englishComposition = ""
        englishBaseBefore = ""
        englishWord = null
        pendingCorrection = null
    }

    /** Leaves whatever is in the field as typed and stops tracking the English composition. */
    private fun releaseEnglishComposition() {
        if (englishComposition.isEmpty()) return
        unmarkedWord = null
        englishComposition = ""
        englishBaseBefore = ""
        englishWord = null
        pendingCorrection = null
        edit { it.finishComposingText() }
    }

    private fun appendEnglish(value: String) {
        if (englishComposition.isNotEmpty() && !englishOwnershipValid()) dropEnglishComposition()
        if (englishComposition.isEmpty()) {
            englishBaseBefore = before(OwnedWordContext.AFTER_CAP)
        }
        shortcutEdge.letter(value)
        englishComposition += value
        edit { it.setComposingText(englishComposition, 1) }
        lineParity.typed(value)
    }

    /** Commits the typed English word plus boundary without a correction, replacing composing text once. */
    private fun commitEnglishBoundary(boundary: String): Boolean {
        hostSnapshot = null
        val word = englishComposition
        if (word.isEmpty()) return false
        if (!englishOwnershipValid()) {
            dropEnglishComposition()
            lineParity.reset()
            return false
        }
        if (!commitWord(word + boundary)) return false
        englishComposition = ""
        englishBaseBefore = ""
        englishWord = null
        pendingCorrection = null
        lineParity.typed(boundary)
        return true
    }

    /** Commits the typed English word plus a non-word character without applying a correction. */
    private fun commitEnglishRaw(value: String) {
        hostSnapshot = null
        val word = englishComposition
        if (word.isEmpty()) { insert(value); return }
        if (!englishOwnershipValid()) {
            dropEnglishComposition()
            lineParity.reset()
            return
        }
        edit { it.commitText(word + value, 1) }
        englishComposition = ""
        englishBaseBefore = ""
        englishWord = null
        pendingCorrection = null
        lineParity.typed(value)
    }

    private fun enterRestore(pending: PendingCorrection, boundary: String) {
        tapped = TappedCompletion(pending.correction, pending.typed, boundary, autoCorrected = true, joined = shortcutEdge.joined)
        sessionBeforeTap = null
        englishWord = null
        nepaliLookup = null
        pendingCorrection = null
        automaticSpace = boundary == " "
        lastSpaceTap = 0
        shift = if (shift == Shift.LOCKED) Shift.LOCKED else Shift.AUTOMATIC
        if (boundary != "") lineParity.typed(boundary)
    }

    /**
     * Applies the pending correction with [boundary] on the keyboard's own composing span.
     * Returns false when no correction is pending; true when handled (including fail-closed).
     */
    private fun applyPendingBoundary(boundary: String): Boolean {
        val pendingWord = pendingCorrection ?: return false
        if (!autoCorrectEnglish || literalField || EnglishField.hasNoSuggestions(inputType)) {
            pendingCorrection = null
            return false
        }
        if (hasSelection()) {
            pendingCorrection = null
            return true
        }
        val language = convertedSession.language
        if (language == TypingLanguage.ENGLISH) {
            if (englishComposition.isEmpty() || !englishOwnershipValid() || englishComposition != pendingWord.typed) {
                dropEnglishComposition()
                lineParity.reset()
                return true
            }
            edit { it.commitText(pendingWord.correction + boundary, 1) }
            englishComposition = ""
            englishBaseBefore = ""
            enterRestore(pendingWord, boundary)
            return true
        }
        if (language == TypingLanguage.NEPALI && isComposing) {
            if (!confirmOwnership()) { pendingCorrection = null; return true }
            val active = shownText.dropLast(convertedSession.tail)
            if (convertedSession.tail != 0 || !active.endsWith(pendingWord.typed) ||
                !before(active.length + 1).endsWith(active)) {
                releaseComposition()
                pendingCorrection = null
                return true
            }
            val leading = active.dropLast(pendingWord.typed.length)
            edit { it.commitText(leading + pendingWord.correction + boundary, 1) }
            pending.clear()
            session.cancel()
            endComposition()
            enterRestore(pendingWord, boundary)
            return true
        }
        pendingCorrection = null
        return true
    }

    private fun performReturnChoice(choice: AutocorrectReturn.Choice) {
        when (choice) {
            is AutocorrectReturn.Choice.EditorAction -> performAction(choice.action)
            is AutocorrectReturn.Choice.CustomAction -> choice.actionId?.let { performAction(it) }
            is AutocorrectReturn.Choice.RawKey -> edit { history.forget(); sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
            is AutocorrectReturn.Choice.Newline -> Unit
        }
    }

    // MARK: - Keys

    override fun onKey(key: Key) = afterCursorSteps { pressed(key) }

    private var lastDigitKeys = "0123456789"
    /**
     * The digit keys for one keyboard update. While a held Delete repeats (every 50ms) the last
     * answer stands, so the text before the caret is not read on every repeat; the lift reads it again.
     * It also stands while letters are being converted.
     */
    private fun digitKeysForUpdate(): String {
        if (pending.isEmpty && !(deleting && deletedWhileHeld)) lastDigitKeys = activeDigitKeys()
        return lastDigitKeys
    }

    private fun activeDigitKeys(): String {
        if (literalField || !mode.nepaliDigits)
            return "0123456789"
        if (typesDirectly) return NepaliKeyLayout.DIGITS
        val preceding = before(129)
        return session.digitKeys(preceding, clippedBefore = preceding.length >= 129)
    }

    private fun digitIndex(id: String): Int? =
        id.singleOrNull()?.takeIf { it in '0'..'9' }?.let { it - '0' }

    private fun pressed(key: Key) {
        historyStays = false
        lastKeyAt = SystemClock.uptimeMillis()
        when (key.id) {
            "shift" -> toggleShift()
            "numbers" -> { clearSwipeChoice(); page = if (page == Page.LETTERS) Page.SYMBOLS else Page.LETTERS; shift = Shift.AUTOMATIC; updateKeyboard() }
            "more-symbols" -> { clearSwipeChoice(); page = Page.MORE_SYMBOLS; updateKeyboard() }
            "basic-symbols" -> { clearSwipeChoice(); page = if (typesDirectly && page == Page.MORE_SYMBOLS) Page.EXTRA_LETTERS else Page.SYMBOLS; updateKeyboard() }
            "emoji" -> showEmoji()
            "space" -> spaceKey()
            "return" -> returnKey()
            "delete" -> deleteKey()
            // The engine picks the mark, so this key behaves like "." on the symbols page,
            // and types > in the =< page's bottom row.
            "stop" -> typeKey(if (typesDirectly) key.label else if (page == Page.MORE_SYMBOLS) ">" else ".")
            "globe" -> if (Build.VERSION.SDK_INT >= 28) switchToNextInputMethod(false)
            Keypad.TOGGLE_SYMBOLS_ID, Keypad.TOGGLE_PHONE_ID -> {
                if (keypadKind == KeypadKind.PHONE) {
                    val next = Keypad.pageAfterToggle(keypadPage, key.id)
                    if (next != null) keypadPage = next
                }
                updateKeyboard()
            }
            else -> if (key.kind == Key.Kind.CHARACTER) typeKey(key.output ?: key.label, digitIndex(key.id))
        }
    }

    private fun typeKey(title: String, digitIndex: Int? = null) {
        keyboardDays.note()
        if (typesDirectly) { typeDirect(title); return }
        // The saved read is from the last key. Unless the editor has confirmed it since,
        // check the word against the editor itself, so a change by the app is seen.
        if (!hostSnapshotEchoed) hostSnapshot = null
        consumePasteOffer(PasteOffer.Use.TYPED_CHARACTER)
        confirmOwnership()
        useSwiped()
        clearSwipeChoice()
        ensureLineState()
        if (tapped?.autoCorrected == true) forgetTapped()
        // Keep the ASCII key in the owned composition, even while it shows Nepali digits.
        // If the next key is a letter, the engine can leave the entire token literal.
        var value = if (digitIndex == null) title else ('0' + digitIndex).toString()
        val localizeDigit = digitIndex != null && activeDigitKeys()[digitIndex].toString() != value
        val language = convertedSession.language
        val type = inputType
        if (language == TypingLanguage.ENGLISH && !literalField && englishComposition.isNotEmpty()) {
            when {
                value.isNotEmpty() && value.all { isEnglishWordChar(it) } -> { appendEnglish(value); finishTypingKey(); return }
                EnglishAutocorrect.isClosingBoundary(value) -> {
                    hostSnapshot = null
                    if (pendingCorrection == null || !applyPendingBoundary(value)) commitEnglishBoundary(value)
                    finishTypingKey()
                    return
                }
                else -> { commitEnglishRaw(value); finishTypingKey(); return }
            }
        }
        if (language == TypingLanguage.NEPALI && EnglishAutocorrect.isClosingBoundary(value)) {
            refreshEnglishForBoundary()
            if (pendingCorrection != null && applyPendingBoundary(value)) {
                finishTypingKey()
                return
            }
        }
        // After a finished Nepali word the engine writes a full stop as it does inside a typed
        // word: the purnabiram, or a full stop after a short form such as डा.
        val stop = if (value == "." && !literalField && !isComposing) engine.fullStop(before(48), session.language) else null
        // A mark takes the place of the space a suggestion added. The engine was asked with it there.
        if (automaticSpace) {
            automaticSpace = false
            if (stop == null && value in listOf(".", ",", "?", "!", ";", ":", ")", "।") && before(1) == " ") { joinStep(); edit { it.deleteSurroundingText(1, 0) } }
        }
        if (stop != null) {
            // The space that ends a shortcut's text is part of it.
            val keepsSpace = atShortcut()
            if (stop.replacesSpace && !keepsSpace) { joinStep(); edit { it.deleteSurroundingText(1, 0) } }
            value = if (stop.replacesSpace && keepsSpace) stop.mark.trimStart(' ', '\u00a0') else stop.mark
        }
        if (EnglishField.englishCompositionAllowed(autoCorrectEnglish, language, literalField, type) &&
            value.isNotEmpty() && value.all { isEnglishWordChar(it) } && !hasSelection()) {
            appendEnglish(value)
            finishTypingKey()
            return
        }
        when {
            literalField -> { forgetComposition(); insert(value) }
            stop != null -> { insert(value); if (PickedWord.endsSentence(value)) session.reset() }
            finishPick(value) -> Unit
            // Punctuation inside a corrected word finishes it.
            convertedSession.tail > 0 && !value.all { it.isLetter() } -> commitAccepted(value, keepContext = false)
            correctTouchedWord(value) -> Unit
            convertsLater(value) -> {
                if (compositionGeneration < 0) compositionGeneration = inputGeneration
                completionRequest++ // whole words for the older letters no longer fit
                pending.add(value)
                shortcutEdge.letter(value)
                refreshMarked()
            }
            session.append(value, localizeDigit) -> {
                if (compositionGeneration < 0) compositionGeneration = inputGeneration
                // Show the letter first, then rebuild suggestions, so typing feels immediate.
                shortcutEdge.letter(value)
                refreshMarked()
                refreshCandidates()
            }
            else -> {
                if (value.isNotEmpty() && value.all(::isEnglishWordChar)) shortcutEdge.letter(value)
                commitAccepted(value, keepContext = false)
            }
        }
        lineParity.typed(value)
        finishTypingKey()
    }

    /** Traditional's keys hold the final text, so they never start a Roman word. */
    private fun typeDirect(text: String) {
        hostSnapshot = null
        consumePasteOffer(PasteOffer.Use.TYPED_CHARACTER)
        clearSwipeChoice()
        ensureLineState()
        forgetTapped()
        val stop = if (text == "।") engine.purnabiram(before(48), session.language) else null
        val keepsSpace = atShortcut()
        if (stop?.replacesSpace == true && !keepsSpace) { joinStep(); edit { it.deleteSurroundingText(1, 0) } }
        val value = if (stop?.replacesSpace == true && keepsSpace) text else stop?.mark ?: text
        automaticSpace = false
        lastSpaceTap = 0
        commitAccepted(value, keepContext = false)
        lineParity.typed(value)
        finishTypingKey()
    }

    private fun finishTypingKey() {
        if (shift != Shift.LOCKED) shift = Shift.AUTOMATIC
        lastShiftTap = 0
        updateKeyboard()
    }

    /** Punctuation typed after a spelling was picked by paging: the picked word is written with the mark. */
    private fun finishPick(text: String): Boolean {
        if (!PickedWord.finishes(text) || pagedChoice == null) return false
        finishConversion() // letters typed since the pick drop it
        val word = pagedChoice ?: return false
        if (!session.isComposing || session.tail > 0 || word == joinedValue) return false
        val mark = PickedWord.mark(text, before(), shownText, word) { engine.fullStop(it, session.language)?.mark }
        if (word in completions && mayComplete && session.complete(word)) {
            endComposition()
            edit { it.commitText(word + mark, 1) }
        } else {
            commit(word, mark, keepContext = true)
        }
        if (PickedWord.endsSentence(mark)) session.reset()
        lastSpaceTap = 0
        return true
    }

    private fun spaceKey() {
        hostSnapshot = null
        useSwiped()
        clearSwipeChoice()
        val now = SystemClock.uptimeMillis()
        if (automaticSpace) {
            // The suggestion already added this space. After a correction the person's own Space wrote it.
            automaticSpace = false
            if (lastSpaceTap == 0L && DoubleSpace.endsWithSpace(before(1))) {
                lastSpaceTap = now
                updateKeyboard()
                return
            }
        }
        confirmOwnership()
        ensureLineState()
        if (tapped?.autoCorrected == true) forgetTapped()
        refreshEnglishForBoundary()
        if (pendingCorrection != null && applyPendingBoundary(" ")) {
            lastSpaceTap = now
            if (keypadKind == null && page != Page.LETTERS) page = Page.LETTERS
            updateKeyboard()
            return
        }
        if (convertedSession.language == TypingLanguage.ENGLISH && !literalField && englishComposition.isNotEmpty()) {
            commitEnglishBoundary(" ")
            lastSpaceTap = now
            if (keypadKind == null && page != Page.LETTERS) page = Page.LETTERS
            updateKeyboard()
            return
        }
        val context = before(48)
        val mark = DoubleSpace.decide(
            context, session.isComposing, literalField,
            if (lastSpaceTap == 0L) -1L else now - lastSpaceTap,
        )
        if (mark != null) {
            joinStep()
            edit { it.deleteSurroundingText(1, 0) }
            val written = if (mark == DoubleSpace.Mark.PURNABIRAM) engine.purnabiram(context, session.language)?.mark ?: "।" else "."
            insert(written + " ")
            session.reset()
            lastSpaceTap = 0
        } else {
            // After a letter changed inside a word, Space accepts the word; its space is there.
            commitAccepted(if (session.tail > 0 && textFollowsWord) "" else " ", keepContext = true)
            lastSpaceTap = now
        }
        if (keypadKind == null && page != Page.LETTERS) page = Page.LETTERS
        updateKeyboard()
    }

    private fun returnKey() {
        hostSnapshot = null
        useSwiped()
        clearSwipeChoice()
        automaticSpace = false
        ensureLineState()
        if (tapped?.autoCorrected == true) forgetTapped()
        refreshEnglishForBoundary()
        val info = editorInfo
        val choice = AutocorrectReturn.plan(
            info?.imeOptions ?: 0, info?.actionLabel, info?.actionId ?: 0, rawKeyField)
        val boundary = AutocorrectReturn.boundary(choice)
        if (pendingCorrection != null && applyPendingBoundary(boundary)) {
            performReturnChoice(choice)
            session.reset() // An unmatched single backtick cannot carry onto the next line.
            updateKeyboard()
            return
        }
        if (convertedSession.language == TypingLanguage.ENGLISH && !literalField && englishComposition.isNotEmpty()) {
            commitEnglishBoundary(boundary)
            performReturnChoice(choice)
            session.reset()
            updateKeyboard()
            return
        }
        when (choice) {
            is AutocorrectReturn.Choice.EditorAction -> {
                commitAccepted(keepContext = false)
                performAction(choice.action)
            }
            is AutocorrectReturn.Choice.CustomAction -> {
                commitAccepted(keepContext = false)
                choice.actionId?.let { performAction(it) }
            }
            is AutocorrectReturn.Choice.RawKey -> {
                commitAccepted(keepContext = false)
                edit { history.forget(); sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
            }
            is AutocorrectReturn.Choice.Newline -> {
                commitAccepted("\n", keepContext = false)
                lineParity.typed("\n")
            }
        }
        session.reset() // An unmatched single backtick cannot carry onto the next line.
        updateKeyboard()
    }

    private fun deleteKey() {
        lastKeyAt = SystemClock.uptimeMillis()
        hostSnapshot = null
        dropSwipe()
        automaticSpace = false
        confirmOwnership()
        ensureLineState()
        if (literalField && isComposing) forgetComposition()
        shortcutEdge.backspace()
        // Auto-correct restore: Delete removes the single trailing boundary first and keeps the
        // offer; deleting into the corrected word itself clears the offer.
        val restore = tapped?.takeIf {
            it.autoCorrected && EnglishAutocorrect.restoreOffered(autoCorrectEnglish, it.autoCorrected) &&
                !literalField && !isComposing && englishComposition.isEmpty() && !hasSelection()
        }
        if (restore != null) {
            val beforeText = before()
            val afterText = after(1)
            if (restore.boundaryPresent(beforeText, afterText) && restore.written(beforeText, afterText) != null) {
                val removed = restore.boundary.lastOrNull()
                edit(deletes = true) { history.deleteKey(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
                lineParity.backspace(removed)
                updateKeyboard()
                return
            }
            forgetTapped()
        }
        if (englishComposition.isNotEmpty() && convertedSession.language == TypingLanguage.ENGLISH && !literalField) {
            if (!englishOwnershipValid()) {
                dropEnglishComposition()
                lineParity.reset()
                updateKeyboard()
                return
            }
            val removed = englishComposition.lastOrNull()
            englishComposition = englishComposition.dropLast(1)
            if (englishComposition.isEmpty()) englishBaseBefore = ""
            edit { connection ->
                connection.setComposingText(englishComposition, 1)
                if (englishComposition.isEmpty()) connection.finishComposingText()
            }
            lineParity.backspace(removed)
            updateKeyboard()
            return
        }
        if (!pending.isEmpty) {
            // Not converted yet, so the letter just goes away.
            val removed = pending.letters.lastOrNull()
            pending.removeLast()
            lineParity.backspace(removed)
            refreshMarked()
            if (pending.isEmpty) refreshCandidates()
            if (!isComposing) endComposition()
        } else {
            val wasComposing = session.isComposing
            val removed = if (wasComposing) session.romanBeforeCaret.lastOrNull() else before(1).lastOrNull()
            if (session.backspace()) {
                // Show the deletion first, then rebuild suggestions, so typing feels immediate.
                lineParity.backspace(removed)
                refreshMarked()
                refreshCandidates()
                if (!session.isComposing) endComposition()
            } else {
                releaseComposition() // the caret is at the start of a corrected word
                edit(deletes = true) { history.deleteKey(); sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
                lineParity.backspace(removed)
            }
        }
        updateKeyboard()
    }

    /**
     * As on Gboard, a tap deletes when the finger lifts, so a slide left can select words
     * without first losing a letter. Holding still repeats after a moment.
     */
    private fun startDeleting() {
        deleting = true
        deletedWhileHeld = false
        handler.removeCallbacks(deleteRepeat)
        deleteRepeatAt = SystemClock.uptimeMillis() + DELETE_REPEAT_DELAY
        handler.postAtTime(deleteRepeat, deleteRepeatAt)
    }
    private fun stopDeleting() { deleting = false; handler.removeCallbacks(deleteRepeat) }

    private val deletePresses = DeletePresses()
    override fun onDeleteDown() {
        val press = deletePresses.down()
        afterCursorSteps { if (deletePresses.mayRepeat(press)) startDeleting() }
    }
    override fun onDeleteUp(deletes: Boolean) = afterCursorSteps {
        val repeated = deletedWhileHeld
        stopDeleting()
        if (deletes && !repeated) deleteKey()
        if (repeated) updateKeyboard() // the digits shown may change with the text that is left
    }

    override fun onDeleteSwipeStart(): Boolean {
        if (deletedWhileHeld || rawKeyField || hasSelection()) return false
        // Check first that the editor can show a selection: a refused swipe must leave the word being
        // typed as it is, so the lift deletes one of its letters (namaste → namast).
        val ready = ic?.getExtractedText(ExtractedTextRequest(), 0) ?: return false
        if (ready.selectionStart != ready.selectionEnd || ready.selectionStart < 0) return false
        // The slide takes over this press: a start still waiting behind a cursor drag must not repeat.
        deletePresses.slide()
        stopDeleting()
        dropCursorSteps()
        // Nothing is touched until the slide selects a word, so a slide that ends where it
        // started leaves the word being typed as it was, still in Roman.
        sliding = true
        swipeCaret = -1
        swipeWords = 0
        swipeBefore = ""
        keyboard?.deletePreview = ""
        return true
    }

    /** The slide reached its first word: from here the caret and the text before it are fixed. */
    private fun beginSelecting(): Boolean {
        // The word being typed is let go as typed (Roman, not converted), so the selection covers
        // what is on screen. If the slide deletes nothing, the word is picked up again.
        slidWord = if (session.isComposing && session.tail == 0) session.copy() to session.composingText else null
        slidEnglish = englishComposition
        releaseComposition()
        releaseEnglishComposition()
        endStep()
        val extracted = ic?.getExtractedText(ExtractedTextRequest(), 0)
        // If the editor stops answering now, the slide selects nothing and the lift deletes nothing.
        if (extracted == null || extracted.selectionStart != extracted.selectionEnd || extracted.selectionStart < 0) {
            sliding = false
            keyboard?.deletePreview = ""
            resumeSlidWord()
            updateKeyboard()
            return false
        }
        swipeCaret = extracted.startOffset + extracted.selectionEnd
        swipeBefore = before(SWIPE_REACH)
        updateKeyboard()
        return true
    }

    override fun onDeleteSwipe(words: Int): Int {
        if (!sliding) return 0
        if (words == 0) {
            if (swipeCaret >= 0 && swipeWords != 0) {
                swipeWords = 0
                edit { it.setSelection(swipeCaret, swipeCaret) }
                keyboard?.deletePreview = ""
            }
            return 0
        }
        if (swipeCaret < 0 && !beginSelecting()) return 0
        val actual = DeleteSwipe.available(swipeBefore, words)
        if (actual == swipeWords) return actual
        swipeWords = actual
        val span = DeleteSwipe.span(swipeBefore, actual)
        val start = swipeCaret - span
        edit { it.setSelection(start, swipeCaret) }
        // The chip above the keys shows the tail of what the slide covers, struck through.
        keyboard?.deletePreview = DeleteSwipe.preview(swipeBefore, span, DELETE_PREVIEW_CHARS)
        return actual
    }

    override fun onDeleteSwipeEnd(cancelled: Boolean) {
        dropSwipe()
        stopDeleting() // whatever happened during the slide, nothing repeats after the lift
        keyboard?.deletePreview = ""
        if (!sliding) return
        if (swipeCaret < 0) { sliding = false; updateKeyboard(); return } // no word was ever selected: nothing changed
        val caret = swipeCaret
        val span = DeleteSwipe.span(swipeBefore, swipeWords)
        val selected = swipeWords > 0 && span > 0
        swipeCaret = -1
        swipeWords = 0
        swipeBefore = ""
        // A cancelled touch deletes nothing: the selection collapses back to where the caret was.
        if (selected) edit(deletes = !cancelled) {
            if (cancelled) it.setSelection(caret, caret) else { it.commitText("", 1); history.remove(span) }
        }
        sliding = false
        session.reset()
        lineParity.reset()
        // Nothing deleted (back at the start, or cancelled): the word being typed carries on in Roman.
        if (!selected || cancelled) resumeSlidWord() else { slidWord = null; slidEnglish = "" }
        updateKeyboard()
    }

    /** Picks up the word the slide let go, if it is still right before the caret as it was shown. */
    private fun resumeSlidWord() {
        val english = slidEnglish
        slidEnglish = ""
        if (english.isNotEmpty() && before(english.length).endsWith(english) && !hasSelection()) {
            englishBaseBefore = before(OwnedWordContext.AFTER_CAP + english.length).dropLast(english.length)
            englishComposition = english
            joinStep()
            edit { connection ->
                connection.beginBatchEdit()
                connection.deleteSurroundingText(english.length, 0)
                connection.setComposingText(english, 1)
                connection.endBatchEdit()
            }
            return
        }
        val (typed, shown) = slidWord ?: return
        slidWord = null
        if (shown.isEmpty() || !before(shown.length).endsWith(shown) || hasSelection()) return
        session = typed
        compositionGeneration = inputGeneration
        automaticSpace = false
        lineParity.reset()
        joinStep()
        edit { connection ->
            connection.beginBatchEdit()
            connection.deleteSurroundingText(shown.length, 0)
            refreshMarked()
            connection.endBatchEdit()
        }
        refreshCandidates()
    }

    // MARK: - Held keys

    override fun heldMenu(key: Key): HeldMenu? {
        // Keypad and Traditional keys hold their own choices.
        if (keypadKind != null || key.output != null) return key.held
        if (page == Page.MORE_SYMBOLS) return null
        if (page != Page.LETTERS && key.id != "stop" && key.id != "comma" && digitIndex(key.id) == null) return null
        val english = literalField || session.language == TypingLanguage.ENGLISH
        // The digit keys, on the symbols page and in the number row.
        if (digitIndex(key.id) != null) return HeldKeys.digit(key.label, literalField)
        return when {
            key.id == "stop" -> HeldKeys.stop(nepali = key.label == "।")
            key.id == "comma" -> HeldKeys.comma
            key.letter != null -> HeldKeys.letter(key.label[0], key.label[0].isUpperCase(), showsNumberRow, english, activeDigitKeys())
            else -> null
        }
    }

    override fun onHeldChoice(key: Key, choice: String) = afterCursorSteps {
        lastKeyAt = SystemClock.uptimeMillis()
        historyStays = false
        clearSwipeChoice()
        when {
            choice == HeldKeys.SETTINGS -> showSettings()
            typesDirectly -> typeKey(choice)
            choice.length == 1 && choice[0].isDigit() -> {
                // The digit its key types goes through the key, so the engine can still keep a code literal.
                // The other script is written as chosen: the engine keeps one script per word.
                val digit = Character.digit(choice[0], 10)
                if (HeldKeys.typedByKey(choice, activeDigitKeys())) typeKey(('0' + digit).toString(), digit)
                else {
                    // The word is finished as typed: a digit is no place to apply an English correction
                    // that Backspace could not then undo. Converting the last letters clears the flag, so that comes first.
                    finishConversion()
                    pendingCancelled = true
                    typeMark(choice)
                }
            }
            choice.any { it.isLetter() } -> typeKey(choice)
            else -> typeMark(choice)
        }
    }

    /** Punctuation or an other-script digit from a held key, typed as shown: a full stop stays a full stop. */
    private fun typeMark(value: String) {
        hostSnapshot = null
        consumePasteOffer(PasteOffer.Use.TYPED_CHARACTER)
        useSwiped()
        clearSwipeChoice()
        confirmOwnership()
        ensureLineState()
        if (tapped?.autoCorrected == true) forgetTapped()
        refreshEnglishForBoundary()
        if (pendingCorrection != null && EnglishAutocorrect.isClosingBoundary(value) && applyPendingBoundary(value)) {
            finishTypingKey()
            return
        }
        // An English word being typed is the editor's composing text: written alone, the mark would replace it.
        if (englishComposition.isNotEmpty()) {
            commitEnglishRaw(value)
            finishTypingKey()
            return
        }
        if (automaticSpace) {
            automaticSpace = false
            if (value in listOf(".", ",", "?", "!", ";", ":", ")") && before(1) == " ") { joinStep(); edit { it.deleteSurroundingText(1, 0) } }
        }
        commitAccepted(value, keepContext = false)
        lineParity.typed(value)
        if (shift != Shift.LOCKED) shift = Shift.AUTOMATIC
        updateKeyboard()
    }

    private fun toggleShift() {
        clearSwipeChoice()
        val now = SystemClock.uptimeMillis()
        shift = when {
            shift == Shift.LOCKED -> { lastShiftTap = 0; Shift.OFF }
            now - lastShiftTap < 300 -> { lastShiftTap = 0; Shift.LOCKED }
            else -> { lastShiftTap = now; if (uppercase) Shift.OFF else Shift.ON }
        }
        updateKeyboard()
    }

    // MARK: - Language

    /** The mode name in the bar steps through the typing modes. */
    override fun onModeTap() = setMode(mode.next)

    override fun onSettingsTap() = showSettings()

    /** Picks a typing mode and keeps it across apps and keyboard restarts. */
    private fun setMode(newMode: TypingMode) {
        if (literalField) return
        hostSnapshot = null
        dropSwipe()
        keyboard?.cancelGlide()
        if (englishComposition.isNotEmpty()) commitEnglishBoundary("")
        commitAccepted(keepContext = false)
        endStep()
        forgetTapped()
        pendingCorrection = null
        prefs.edit().putBoolean(ENGLISH, newMode == TypingMode.ENGLISH)
            .apply { if (newMode != TypingMode.ENGLISH) putString(NEPALI_MODE, newMode.saved) }.apply()
        if (mode.swapsKeys(newMode)) {
            page = Page.LETTERS
            shift = Shift.AUTOMATIC
            lastShiftTap = 0
            lastSpaceTap = 0
        }
        useMode(newMode)
        updateKeyboard()
        announce(newMode.title)
    }

    private fun announce(text: String) { keyboard?.announceForAccessibility(text) }

    override fun onGlobeHold() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    override fun onPrediction(value: String) = afterCursorSteps { choose(value) }
    override fun onEmojiSuggestion(value: String) = afterCursorSteps { chooseEmoji(value) }
    override fun onSwipePredictions(direction: Int) = changeCandidatePage(direction)
    override fun onMoreTap() = toggleAllSuggestions()

    /** The word typed so far, for settling taps between two letter keys. */
    override fun letterContext(): CharSequence? {
        if (keypadKind != null || shownPage != Page.LETTERS || literalField) return null
        if (!pending.isEmpty) return shownText
        if (shortcutEdge.isSet) return shortcutEdge.word
        if (session.isComposing) return session.romanBeforeCaret
        return before(24).takeLastWhile { it.code < 128 && it.isLetter() }
    }

    /** Never waits for a conversion: a letter never changes the mode. */
    override fun letterModel(): KeyLetterModel = KeyLetterModel.load(this).forLanguage(convertedSession.language)

    // MARK: - Cursor (hold Space and slide)

    override fun onCursorStart() {
        historyStays = false
        dropSwipe()
        // The caret cannot leave a composing word, so finish it first.
        commitAccepted(keepContext = false)
        updateKeyboard()
    }

    /** One step per frame: some apps read the caret once a frame and lose arrow keys sent faster. */
    override fun onCursorMove(letters: Int, lines: Int) {
        dropSwipe()
        pendingCursor += letters
        pendingLines += lines
        if (cursorStepping) return
        cursorStepping = true
        stepCursor()
    }

    private fun stepCursor() {
        val started = SystemClock.uptimeMillis()
        if (pendingLines != 0) {
            val direction = pendingLines.sign
            pendingLines -= direction
            moveLine(direction)
        } else if (pendingCursor != 0) {
            val direction = pendingCursor.sign
            pendingCursor -= direction
            moveCursor(direction)
        } else {
            cursorStepping = false
            if (cursorEnding) stopCursor()
            return
        }
        lastCursorStep = SystemClock.uptimeMillis()
        handler.postAtTime({ stepCursor() }, started + 20)
    }

    /** A quick slide ends before its last step; the caret still goes as far as the finger did. */
    override fun onCursorEnd() {
        if (cursorStepping) cursorEnding = true else stopCursor()
    }

    /**
     * Some apps redraw after an arrow key with the text they had before it, which would erase a
     * letter typed in between. So a key pressed right after a step stops the steps still to come
     * and waits for the last one to settle. Keys pressed meanwhile keep their order.
     */
    private fun afterCursorSteps(work: () -> Unit) {
        dropCursorSteps()
        val settled = lastCursorStep + CURSOR_SETTLE_MS
        if (SystemClock.uptimeMillis() >= settled) work() else handler.postAtTime(work, settled)
    }

    private fun dropCursorSteps() {
        pendingCursor = 0
        pendingLines = 0
    }

    private fun stopCursor() {
        dropCursorSteps()
        cursorEnding = false
        handler.postDelayed({ updateKeyboard() }, 30)
    }

    private fun moveCursor(direction: Int) {
        if (session.isComposing || atTextEdge(direction)) return
        edit { history.forget(); sendDownUpKeyEvents(if (direction < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT) }
        session.reset()
        lineParity.reset()
        forgetTapped()
        automaticSpace = false
    }

    /** The app knows where its lines wrap, so it moves the caret. One-line fields have no other line. */
    private fun moveLine(direction: Int) {
        val multiline = (editorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (session.isComposing || !(multiline || rawKeyField) || atTextEdge(direction)) return
        edit { history.forget(); sendDownUpKeyEvents(if (direction < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN) }
        session.reset()
        lineParity.reset()
        forgetTapped()
        automaticSpace = false
    }

    /** An arrow key pressed at the end of the text would move focus to another control in the app. */
    private fun atTextEdge(direction: Int): Boolean {
        if (rawKeyField) return false
        val next = if (direction < 0) ic?.getTextBeforeCursor(1, 0) else ic?.getTextAfterCursor(1, 0)
        return next?.isEmpty() == true && !hasSelection()
    }

    override fun onDestroy() {
        KeyboardUse.isShowing = false
        leaveVoice()
        if (voiceTyping != null) {
            VoiceProcess.get(this).release()
            prefs.unregisterOnSharedPreferenceChangeListener(voiceSwitch)
        }
        voiceEngine?.close()
        clipboard?.removePrimaryClipChangedListener(clipChanged)
        myWordsPrefs.unregisterOnSharedPreferenceChangeListener(myWordsChanged)
        shortcutPrefs.unregisterOnSharedPreferenceChangeListener(shortcutsChanged)
        handler.removeCallbacksAndMessages(null)
        pending.clear()
        super.onDestroy()
    }

    companion object {
        private const val PREFS = KeyboardSettings.FILE
        private const val CURSOR_SETTLE_MS = 60L
        /** Editors report our own edits late; a change within this time may be one of them. */
        private const val OWN_EDIT_GRACE_MS = 400L
        private const val LEARNED = "neptype.keyboard.learned.v1"
        private const val SPELLINGS = "neptype.keyboard.spellings.v2"
        private const val PENDING_SPELLINGS = "neptype.keyboard.spellings.pending"
        /** The timestamp of the last clip pasted or set aside: never its text. */
        private const val PASTE_USED = "neptype.keyboard.paste.used"
        /** ClipDescription.EXTRA_IS_SENSITIVE (Android 13); password managers set it on older versions too. */
        private const val CLIP_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        private const val DELETE_REPEAT_DELAY = 400L
        private const val DELETE_REPEAT_INTERVAL = 50L
        private const val NEPALI_MODE = "neptype.keyboard.nepaliMode"
        private const val ENGLISH = "neptype.keyboard.english"
        /** How much text before the caret a Delete slide can reach; within what Undo can restore. */
        private const val SWIPE_REACH = DeleteSwipe.REACH
        /** How much of the slide's text the chip above the keys is given; it shows the tail that fits. */
        private const val DELETE_PREVIEW_CHARS = 160
        /** Loads the dictionary, then looks up completions. */
        private val background = Executors.newSingleThreadExecutor()
        /** Converts typed letters. Space can wait for it, so it runs at the main thread's priority. */
        private val converter = Executors.newSingleThreadExecutor { work ->
            Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY); work.run() }, "neptype-converter")
        }

        /** The word an emoji is looked up for: the word being composed, or the English word at the caret. */
        fun emojiWord(language: TypingLanguage, composing: Boolean, accepted: String, english: EnglishWord?, literal: Boolean = false): String? =
            if (literal) null else if (composing) accepted else if (language == TypingLanguage.ENGLISH) english?.word else null

        fun tracksEnglishWord(literal: Boolean, composing: Boolean, language: TypingLanguage, hasSelection: Boolean): Boolean =
            !literal && !composing && language == TypingLanguage.ENGLISH && !hasSelection

        fun suggestionsAllowed(inputType: Int): Boolean = (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0

        fun englishPageValues(enabled: Boolean, word: EnglishWord?): List<String> {
            if (!enabled || word == null || word.suggestions.isEmpty()) return emptyList()
            return listOf(word.word) + word.suggestions.take(2)
        }

        /** The English word to replace with its emoji, when the caret is still right after it. */
        fun englishEmojiReplacement(language: TypingLanguage, english: EnglishWord?, before: String, after: String): EnglishEmojiReplacement? {
            if (language != TypingLanguage.ENGLISH || english == null || !before.endsWith(english.word)) return null
            val next = after.firstOrNull()
            if (next?.isLetterOrDigit() == true) return null
            return EnglishEmojiReplacement(english.word, if (next?.isWhitespace() == true) "" else " ")
        }

        /**
         * The editor's explicit action, even in a multi-line field: apps such as Snapchat
         * ask for Send on a field that also accepts new lines, and Gboard shows it. Only
         * IME_FLAG_NO_ENTER_ACTION or an unset action means the Return key.
         */
        fun editorAction(imeOptions: Int): Int? {
            if ((imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return null
            val action = imeOptions and EditorInfo.IME_MASK_ACTION
            return if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) null else action
        }

        /**
         * An app's own action label, when it asks for one and the enter action is not disabled.
         * A label with no action to run (actionId 0 and no action in imeOptions) is ignored, so
         * the key stays Return and types a new line instead of doing nothing.
         */
        fun actionLabel(label: CharSequence?, actionId: Int, imeOptions: Int): CharSequence? {
            if ((imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return null
            if (actionId == 0 && editorAction(imeOptions) == null) return null
            return label?.takeIf { it.isNotEmpty() }
        }

        /**
         * Emoji stay available in web-search/URI and ordinary text fields, while passwords,
         * email addresses and non-text fields keep the emoji picker off.
         */
        fun allowsEmoji(type: Int, romanPad: Boolean = false): Boolean {
            if (romanPad || type == InputType.TYPE_NULL) return false
            if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
            return when (type and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> false
                else -> true
            }
        }

        /**
         * Shortcuts are for ordinary text, email and link fields: never for a password, a number, a
         * phone number, a date, raw keys or the typing pad, which takes Roman letters.
         */
        fun allowsShortcuts(type: Int, romanPad: Boolean = false): Boolean {
            if (romanPad || (type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
            return when (type and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
                else -> true
            }
        }

        /**
         * Sensitive or structured fields get literal input. Editors can misdeclare their
         * type, so this is a guard, not a security guarantee.
         */
        fun requiresLiteralInput(type: Int): Boolean {
            if (type == InputType.TYPE_NULL) return true
            val cls = type and InputType.TYPE_MASK_CLASS
            if (cls != InputType.TYPE_CLASS_TEXT) return true
            return when (type and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> true
                else -> false
            }
        }

        private fun isPunctuation(c: Char) = when (Character.getType(c).toByte()) {
            Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
            Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION -> true
            else -> false
        }
    }
}
