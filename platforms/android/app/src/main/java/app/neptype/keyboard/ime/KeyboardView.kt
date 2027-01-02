package app.neptype.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import app.neptype.keyboard.core.OneHanded
import app.neptype.keyboard.core.SwipeKey
import app.neptype.keyboard.ui.KeyboardColors
import app.neptype.keyboard.ui.SetupStyle
import app.neptype.keyboard.ui.dpf
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** One key. Kinds behave as on iPhone: characters, commands and space act on release. */
class Key(var label: String, val kind: Kind, var description: String, val id: String = label) {
    enum class Kind { CHARACTER, COMMAND, SPACE, IMMEDIATE, DELETE, SYSTEM }
    /** Gboard's colours: letters, then the tinted keys beside them, ?123 and ABC, and the editor action. */
    enum class Style { LETTER, FUNCTION, PAGE, ACTION }
    var style = Style.LETTER
    var icon: Icon? = null
    /** The small character in the corner: the digit a held top-row letter types. */
    var hint: String? = null
    /** A smaller label drawn beside the main label, such as a phone key's ABC group or 0+. */
    var subLabel: String? = null
    /** What a keypad key (Pause/Wait) or a Traditional key writes when its label can differ. */
    var output: String? = null
    /** The held choices for keypad and Traditional keys; other text keys use HeldKeys instead. */
    var held: HeldMenu? = null
    var iconSize = 22f
    var textSize = 22f
    var enabled = true
    var pressed = false
    /** Keypad keys never act as letters, even when their label is a single letter such as N. */
    var letterFree = false
    val frame = RectF()
    val typesOnRelease get() = kind == Kind.CHARACTER || kind == Kind.COMMAND || kind == Kind.SPACE || kind == Kind.SYSTEM
    /** The a-z letter this key types, if any. */
    val letter: Char?
        get() = if (!letterFree && kind == Kind.CHARACTER && label.length == 1 && label[0].lowercaseChar() in 'a'..'z') label[0].lowercaseChar() else null
}

/** An on/off choice, on until turned off. The app and the keyboard share one process. */
open class SavedSwitch(private val file: String, private val key: String) {
    @Volatile var enabled = true
        private set

    fun load(context: Context) { enabled = prefs(context).getBoolean(key, true) }
    fun set(context: Context, on: Boolean) {
        enabled = on
        prefs(context).edit().putBoolean(key, on).apply()
    }
    // Device storage, like the keyboard's other settings: readable before the first unlock.
    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(file, Context.MODE_PRIVATE)
}

/**
 * The haptic feedback choice. The app has its own switch because Android may keep playing
 * keyboard taps with touch feedback off.
 */
object KeyTaps : SavedSwitch("neptype.keytaps", "neptype.keyboard.keyTaps")

/** Whether the enlarged letter shows above a pressed key. */
object KeyPreview : SavedSwitch("neptype.keypreview", "neptype.keyboard.keyPreview")

/** A light tap for a key press. */
fun View.tapFeedback() { if (KeyTaps.enabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }

/**
 * One suggestion cell in the bar. [typed] is set for a completion: how much of it is typed
 * already. [restore] is the single Auto-correct English revert chip: its [value] is always
 * the original typed word (taps send that value), drawn with an undo icon instead of quotes.
 */
data class Prediction(
    val value: String,
    val selected: Boolean,
    val original: Boolean,
    val typed: Int? = null,
    val restore: Boolean = false,
)

/** Plain presentation rules for predictions, shared by drawing, accessibility and JVM tests. */
object Predictions {
    fun displayText(prediction: Prediction): String =
        if (prediction.original && !prediction.restore) "“${prediction.value}”" else prediction.value

    fun showsUndoIcon(prediction: Prediction): Boolean = prediction.restore

    fun accessibilityLabel(prediction: Prediction): String {
        val action = when {
            prediction.restore -> "Restore ${prediction.value}"
            prediction.original -> "Keep ${prediction.value}"
            prediction.typed != null -> "Complete as ${prediction.value}"
            else -> "Choose ${prediction.value}"
        }
        return action + if (prediction.selected) ", selected" else ""
    }
}

/** Draws a completion around [center] with the part still to be typed in [rest]. */
fun Canvas.drawCompletion(value: String, typed: Int, center: Float, baseline: Float, paint: TextPaint, rest: Int) {
    val align = paint.textAlign
    val color = paint.color
    val head = value.take(typed)
    val left = center - paint.measureText(value) / 2
    paint.textAlign = Paint.Align.LEFT
    drawText(head, left, baseline, paint)
    paint.color = rest
    drawText(value.drop(typed), left + paint.measureText(head), baseline, paint)
    paint.textAlign = align
    paint.color = color
}

/**
 * The suggestion bar and the keys, drawn on one canvas so a redraw never takes a
 * key away from a finger that is already down. Keys sit where most Android keyboards
 * put them, so people can switch without relearning where to tap.
 */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val decoder: KeyDecoder) : View(context) {
    interface Listener {
        fun onKey(key: Key)
        fun onDeleteDown()
        /** [deletes] is false when the touch was taken away, so it must not delete. */
        fun onDeleteUp(deletes: Boolean)
        /** A slide left from Delete begins. False keeps Delete as it is. */
        fun onDeleteSwipeStart(): Boolean
        /** Selects this many words before the caret, as the finger slides.
         * Returns the words actually taken, capped at the text before the caret. */
        fun onDeleteSwipe(words: Int): Int
        /** cancelled: the touch was taken away (another window, a call), so nothing is deleted. */
        fun onDeleteSwipeEnd(cancelled: Boolean)
        /** What a held key offers, or null to type it on release as usual. */
        fun heldMenu(key: Key): HeldMenu?
        fun onHeldChoice(key: Key, choice: String)
        fun onCursorStart()
        fun onCursorMove(letters: Int, lines: Int)
        fun onCursorEnd()
        fun onPrediction(value: String)
        fun onEmojiSuggestion(value: String)
        fun onSwipePredictions(direction: Int)
        /** Any new key-grid touch, before its action fires on release; any pending swipe result is stale. */
        fun onKeyTouchStart()
        /** A glide crossed its threshold and owns the grid; any earlier pending result is stale. */
        fun onSwipeStart()
        /** A glide over the letter keys ended; [keys] are the letter-key frames in view pixels. */
        fun onSwipe(points: List<Pair<Float, Float>>, keys: List<SwipeKey>)
        /** True when a glide may start: Swipe typing on, not Traditional, a literal field or a caret inside a word. */
        fun canSwipe(): Boolean
        fun onMoreTap()
        fun onModeTap()
        fun onSettingsTap()
        fun onMicTap()
        fun onVoiceRestore()
        /** Undo of typing, or Redo. */
        fun onHistoryTap(undo: Boolean)
        fun onPasteTap()
        /** The shortcut at [index] of the list that was drawn, which [version] names. */
        fun onShortcutTap(version: Int, index: Int)
        fun onGlobeHold()
        /** A round button beside the keys: full width, or the other side. */
        fun onOneHanded(side: OneHanded)
        fun letterContext(): CharSequence?
        /** The letter table of the typing mode. */
        fun letterModel(): KeyLetterModel
    }

    var listener: Listener? = null
    var colors = KeyboardColors(KeyboardColors.isDark(context)); set(value) { field = value; invalidate() }

    // Bar state: the service builds one immutable state and the view derives all slots from it.
    private var barState = BarState(
        visible = true,
        mode = BarMode.Switchable("", ""),
        content = BarContent.Empty,
        _settingsEnabled = false,
        updateAvailable = false,
    )
    private var barLayout = BarLayout(emptyList(), null)
    val currentBarState get() = barState
    /** How far the shortcuts are scrolled. It stays while something else is in their place. */
    private var shortcutScroll = 0f
    /** The place in the list of the shortcut a screen reader is on, or -1. */
    private var focusedShortcut = -1
    /** The short mode name (EN, ने+EN, ने, कख) drawn on the Space key. */
    var spaceIndicator = ""; set(value) { if (field != value) { field = value; invalidate() } }
    /** Hides the keys while the emoji, settings or suggestion panel covers them. */
    var keysHidden = false; set(value) { if (field != value) { field = value; if (value) cancelTouches(); invalidate() } }
    /** The words a Delete slide covers, shown struck through in the chip above the keys. */
    var deletePreview = ""; set(value) { if (field != value) { field = value; invalidate() } }

    // Layout
    private var keyLayout = KeyLayout.TABLET
    /** The saved choice. It applies only where [oneHandedApplies]. */
    var oneHanded = OneHanded.OFF
        set(value) { if (field != value) { field = value; requestLayout(); invalidate() } }
    /** Null at full width. */
    private var oneHandedLayout: OneHandedLayout? = null
    /** The side the keys are laid out for, which a new choice changes only at the next layout. */
    private var shownSide = OneHanded.OFF
    /** Where the bar and keys start: 0 at full width. */
    private var blockLeft = 0f
    private var roundButtons: List<RoundButton> = emptyList()
    /** A full-width page lies over the round buttons. */
    var roundButtonsCovered = false
        set(value) { if (field != value) { field = value; notifyAccessibilityChanged() } }
    val oneHandedOffered get() = OneHandedLayout.offered(resources.configuration.smallestScreenWidthDp)
    val oneHandedApplies get() = OneHandedLayout.applies(resources.configuration.smallestScreenWidthDp, screenSize().let { it.x > it.y })
    /** The keypad grid renders 4×4 and ignores the letter number-row height. */
    var keypadMode = false
        set(value) { if (field != value) { field = value; requestLayout(); invalidate() } }
    /** Number-password fields hide the enlarged pressed-key preview even when it is enabled. */
    var previewSuppressed = false
        set(value) {
            if (field != value) {
                field = value
                if (value) popupKey = null
                invalidate()
            }
        }
    /** Asks for one more key row of height, so the letters keep almost their size. */
    var showsNumberRow = false
        set(value) { if (field != value) { field = value; requestLayout(); invalidate() } }
    /** Pixels Android keeps under the keyboard for its navigation bar. */
    var spaceBelow = 0
        set(value) { if (field != value) { field = value; requestLayout() } }
    val barHeight get() = context.dpf(keyLayout.bar)
    private val rowSpacing get() = context.dpf(keyLayout.rowGap)
    private val topInset get() = context.dpf(keyLayout.underBar)
    private val bottomInset get() = context.dpf(keyLayout.bottom)
    private var rows: List<List<Key>> = emptyList()
    private val keys get() = rows.flatten()
    /** The area the emoji and suggestion panels cover: the keys, below the bar. */
    val gridTop get() = barHeight

    // Paint
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }
    private val chipText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT; textSize = context.dpf(15f) }
    private val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    // The Delete ruler: its track, marks and thumb.
    private val sliderFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sliderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val sliderPath = Path()

    // Touches
    private val active = HashMap<Int, Key>()
    private var roundPointer = -1
    private var roundPressed: OneHanded? = null
    private val swipe = SwipeGesture()
    private val swipeTrail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val swipeTrailPath = android.graphics.Path()
    private val trailFadePoints = ArrayList<SwipePoint>()
    private val trailFadeTimes = ArrayList<Long>()
    private var trailFadeStarted = 0L
    private var swipeThreshold = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var barPointer = -1
    private var barDownX = 0f
    private var barPressedKey: String? = null
    private val barTouch = BarTouchTracker()
    private var cursorPointer = -1
    private var cursorDrag: CursorDrag? = null
    private var spaceDownX = 0f
    private var spaceDownY = 0f
    private var spaceX = 0f
    private var spaceY = 0f
    private var popupKey: Key? = null
    private val handler = Handler(Looper.getMainLooper())
    private var holdRunnable: Runnable? = null
    // A held key's menu
    private var menuRunnable: Runnable? = null
    private var menuPointer = -1
    private var menuKey: Key? = null
    private var menu: HeldMenu? = null
    private var menuSelected = 0
    private val menuCells = ArrayList<RectF>()
    private var menuWindow: android.widget.PopupWindow? = null
    private var menuView: MenuView? = null
    // A slide left from Delete
    private var deletePointer = -1
    private var deleteDownX = 0f
    private var deleteFingerX = 0f
    private var deleteSwiping = false
    private var deleteWords = 0
    /** Most words before the caret, once a slide has reached them; -1 until known. */
    private var deleteMaxWords = -1
    private var targets: List<KeyDecoder.Target> = emptyList()
    private var keypadFrames: List<KeypadBounds> = emptyList()

    init {
        isHapticFeedbackEnabled = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun show(rows: List<List<Key>>) {
        val next = rows.flatten().toSet()
        closeMenu()
        menuRunnable?.let(handler::removeCallbacks)
        menuRunnable = null
        popupKey = null
        // Cancel touches on keys leaving the page so Delete repeat, cursor drag and holds stop.
        for (id in active.keys.toList()) {
            val key = active[id] ?: continue
            if (key !in next) release(id, cancelled = true)
        }
        // A finger on the page key is still down while its page is replaced.
        for (key in keys) if (key !in next) { key.pressed = false; if (popupKey === key) popupKey = null }
        this.rows = rows
        layoutKeys()
        invalidate()
        notifyAccessibilityChanged()
    }

    fun setBarState(state: BarState) {
        if (state == barState) return
        barState = state
        layoutBar(notifyChanges = false)
        if (barTouch.scrolling && barLayout.shortcutStrip == null) {
            barPointer = -1
            barTouch.cancel()
        }
        if (barPressedKey != null && (!state.visible || barLayout.slots.none { it.key == barPressedKey && it.action != null })) {
            barPointer = -1
            barPressedKey = null
            barTouch.cancel()
        }
        invalidate()
        notifyAccessibilityChanged()
    }

    fun refreshKeys() { invalidate() }

    /** Shows the shortcuts from their start: another field opened. */
    fun resetShortcutScroll() = scrollShortcuts(-shortcutScroll)

    private fun showWhole(slot: BarSlot.Shortcut) {
        val strip = barLayout.shortcutStrip?.bounds ?: return
        scrollShortcuts(min(0f, slot.pill.left - strip.left) + max(0f, slot.pill.right - strip.right))
    }

    private fun scrollShortcuts(distance: Float) {
        val before = shortcutScroll
        shortcutScroll = (before + distance).coerceIn(0f, barLayout.shortcutStrip?.maxScroll ?: before)
        if (shortcutScroll == before) return
        layoutBar()
        invalidate()
        notifyAccessibilityChanged()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val before = keyLayout
        val (full, small) = layouts(width)
        keyLayout = small?.keys ?: full
        oneHandedLayout = small
        val side = if (small == null) OneHanded.OFF else oneHanded
        // Both sides, and full width on a tall screen, have the same height: no size change would lay the keys out again.
        if (side != shownSide || keyLayout != before) stale = true
        shownSide = side
        setMeasuredDimension(width, heightFor(full, small))
    }

    private var stale = false

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (!stale) return
        stale = false
        layoutKeys()
        invalidate()
        notifyAccessibilityChanged()
    }

    /** The full-width layout, and the one-handed one when it is on and applies. */
    private fun layouts(width: Int): Pair<KeyLayout, OneHandedLayout?> {
        if (resources.configuration.smallestScreenWidthDp >= 600) return KeyLayout.TABLET to null
        val density = resources.displayMetrics.density
        val screen = screenSize()
        val long = max(screen.x, screen.y) / density
        val full = KeyLayout.phone(min(screen.x, screen.y) / density, long, sideways = screen.x > screen.y, spaceBelow / density)
        val on = oneHanded != OneHanded.OFF && oneHandedApplies && width > 0
        return full to if (on) OneHandedLayout.of(full, width / density, long) else null
    }

    private fun heightFor(full: KeyLayout, small: OneHandedLayout?): Int {
        val keys = small?.keys ?: full
        return context.dpf((small?.height ?: full.height) + if (showsNumberRow && !keypadMode) keys.numberRow else 0f).toInt()
    }

    /**
     * The place of a page over the bar and keys, or over the keys alone. It is worked out from the
     * choice, not the last layout, so an open page can move in the same step as the keys.
     */
    fun pagePlace(belowBar: Boolean): FrameLayout.LayoutParams {
        val (full, small) = layouts(width)
        val height = heightFor(full, small)
        val top = if (belowBar) context.dpf((small?.keys ?: full).bar).toInt() else 0
        if (small == null) return FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, height - top).apply { topMargin = top }
        val left = context.dpf(small.left(oneHanded)).toInt()
        val right = context.dpf(small.left(oneHanded) + small.width).toInt()
        return FrameLayout.LayoutParams(right - left, height - context.dpf(small.lift).toInt() - top).apply { topMargin = top; leftMargin = left }
    }

    private fun keyDp(value: Float) = context.dpf(value * (oneHandedLayout?.keyScale ?: 1f))
    private fun barDp(value: Float) = context.dpf(value * if (oneHandedLayout == null) 1f else OneHandedLayout.BAR_SCALE)

    /** The whole screen in pixels: the configuration leaves out the bars on older Android. */
    private fun screenSize(): Point {
        val manager = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) return manager.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        @Suppress("DEPRECATION") return Point().also { manager.defaultDisplay.getRealSize(it) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { layoutKeys() }

    private fun layoutBar(notifyChanges: Boolean = false) {
        val w = oneHandedLayout?.let { context.dpf(it.width) } ?: width.toFloat()
        if (w <= 0f) {
            barLayout = BarLayout(emptyList(), null)
            return
        }
        val previous = barLayout.slots.map { it.key to it.bounds }
        barLayout = BarLayout.compute(barState, w, barHeight, barMetrics(), shortcutScroll, ::measureBarText)
        barLayout.shortcutStrip?.let { shortcutScroll = shortcutScroll.coerceIn(0f, it.maxScroll) }
        val updated = barLayout.slots.map { it.key to it.bounds }
        if (notifyChanges && previous.isNotEmpty() && previous != updated) notifyAccessibilityChanged()
    }

    private fun barMetrics() = BarMetrics.of(context::dpf, lowBar = keyLayout.bar <= 36f, oneHanded = oneHandedLayout != null)

    private fun measureBarText(value: String, style: BarTextStyle): Float {
        measurePaint.typeface = when (style) {
            BarTextStyle.RestoreWord -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.DEFAULT
        }
        measurePaint.textSize = barDp(when (style) {
            BarTextStyle.ModeChip -> 15f
            BarTextStyle.Literal -> 16f
            BarTextStyle.Suggestion -> 17f
            BarTextStyle.PastePreview, BarTextStyle.Shortcut -> 15f
            BarTextStyle.RestoreWord -> 17f
        })
        return measurePaint.measureText(value)
    }

    private fun layoutKeys() {
        if (width <= 0) return
        val small = oneHandedLayout
        blockLeft = small?.let { context.dpf(it.left(shownSide)) } ?: 0f
        roundButtons = small?.buttons(shownSide, toDp(height.toFloat())).orEmpty()
        val blockBottom = height - context.dpf(small?.lift ?: 0f)
        layoutBar(notifyChanges = true)
        val bar = barHeight

        // Keys sit on fixed QWERTY pitches.
        if (rows.isEmpty()) return
        val inset = context.dpf(keyLayout.side)
        val gap = context.dpf(keyLayout.keyGap)
        val w = small?.let { context.dpf(it.gridWidth) } ?: width.toFloat()
        val origin = small?.let { context.dpf(it.gridLeft(shownSide)) } ?: 0f
        if (keypadMode) {
            if (rows.size != KeypadGrid.ROWS || rows.any { it.size != KeypadGrid.COLUMNS }) return
            val frames = KeypadGrid.frames(
                width = w,
                barHeight = bar,
                gridHeight = blockBottom - bar,
                inset = inset,
                gap = gap,
                topInset = topInset,
                bottomInset = bottomInset,
                rowSpacing = rowSpacing,
            ).map { it.copy(left = it.left + origin, right = it.right + origin) }
            var index = 0
            for (buttons in rows) for (key in buttons) {
                val frame = frames[index++]
                key.frame.set(frame.left, frame.top, frame.right, frame.bottom)
            }
            keypadFrames = frames
            targets = emptyList()
            return
        }
        keypadFrames = emptyList()
        val width = w - 2 * inset
        val keyWidth = max(1f, (width - 9 * gap) / 10)
        val gridHeight = blockBottom - bar
        val keyHeight = max(1f, (gridHeight - topInset - bottomInset - rowSpacing * (rows.size - 1)) / rows.size)
        // Shift, Delete, 123 and Return fill the space beside the seven letters of the third row.
        val function = max(1f, (width - 7 * keyWidth - 8 * gap) / 2)
        for ((index, buttons) in rows.withIndex()) {
            val y = bar + topInset + index * (keyHeight + rowSpacing)
            fun place(key: Key, x: Float, keyW: Float) = key.frame.set(origin + inset + x, y, origin + inset + x + max(1f, keyW), y + keyHeight)
            if (buttons.isEmpty()) continue
            if (buttons.size == NepaliKeyLayout.COLUMNS) {
                val (starts, each) = NepaliKeyLayout.grid(width, gap)
                for ((key, start) in buttons.zip(starts)) place(key, start, each)
                continue
            }
            when (index) {
                rows.size - 1 -> {
                    // 123, then letter-width keys up to Space, then the full stop and Return.
                    place(buttons.first(), 0f, function)
                    place(buttons.last(), width - function, function)
                    val space = buttons.indexOfFirst { it.kind == Key.Kind.SPACE }
                    var start = function + gap
                    for (key in buttons.subList(1, space)) { place(key, start, keyWidth); start += keyWidth + gap }
                    var end = width - function - gap
                    for (key in buttons.subList(space + 1, buttons.size - 1).asReversed()) { place(key, end - keyWidth, keyWidth); end -= keyWidth + gap }
                    place(buttons[space], start, end - start)
                }
                rows.size - 2 -> {
                    place(buttons.first(), 0f, function)
                    place(buttons.last(), width - function, function)
                    val middle = buttons.drop(1).dropLast(1)
                    val total = 7 * keyWidth + 6 * gap
                    val each = (total - (middle.size - 1) * gap) / max(1, middle.size)
                    for ((offset, key) in middle.withIndex()) place(key, (width - total) / 2 + offset * (each + gap), each)
                }
                else -> {
                    val total = buttons.size * keyWidth + (buttons.size - 1) * gap
                    for ((offset, key) in buttons.withIndex()) place(key, (width - total) / 2 + offset * (keyWidth + gap), keyWidth)
                }
            }
        }
        targets = keys.map { KeyDecoder.Target(RectF(it.frame), it.letter) }
    }

    // MARK: Drawing

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(colors.background)
        if (deleteSwiping && deletePreview.isNotBlank()) {
            canvas.save()
            canvas.translate(blockLeft, 0f)
            drawDeleteBar(canvas)
            canvas.restore()
        } else if (barState.visible) {
            canvas.save()
            canvas.translate(blockLeft, 0f)
            drawBar(canvas)
            canvas.restore()
        }
        for (button in roundButtons) drawRoundButton(canvas, button)
        if (!keysHidden) {
            val hiddenRow = if (deleteSwiping) deleteRow() else emptyList()
            if (hiddenRow.isEmpty()) for (key in keys) drawKey(canvas, key)
            else for (key in keys) if (key !in hiddenRow) drawKey(canvas, key)
            if (deleteSwiping) drawDeleteSlider(canvas)
            if (KeyPreview.enabled && !previewSuppressed && menuPointer < 0 && !deleteSwiping) popupKey?.let { drawPopup(canvas, it) }
            if (swipe.isActive && swipe.drawPoints.size > 1) drawSwipeTrail(canvas)
            else if (trailFadePoints.size > 1) drawFadingTrail(canvas)
        }
    }

    private fun drawRoundButton(canvas: Canvas, button: RoundButton) {
        val x = context.dpf(button.centerX)
        val y = context.dpf(button.centerY)
        val radius = context.dpf(button.size / 2)
        fill.color = if (roundPressed == button.target) colors.pressed else colors.key
        canvas.drawCircle(x, y, radius, fill)
        val icon = when (button.target) {
            OneHanded.OFF -> Icon.FULL_WIDTH
            OneHanded.LEFT -> Icon.CHEVRON_LEFT
            OneHanded.RIGHT -> Icon.CHEVRON_RIGHT
        }
        IconPainter.draw(canvas, icon, RectF(x - radius, y - radius, x + radius, y + radius), radius * 1.2f, colors.secondaryText)
    }

    // MARK: Delete slider: the third row becomes a ruler and Delete rides along it as the thumb

    /** The keys of Delete's row, which the ruler stands in for while a slide is open. */
    private fun deleteRow(): List<Key> {
        val delete = keys.firstOrNull { it.kind == Key.Kind.DELETE } ?: return emptyList()
        return rows.firstOrNull { row -> row.any { it === delete } }.orEmpty()
    }

    /** Replaces the bar while Delete slides: a pink chip with the words going, struck through. */
    private fun drawDeleteBar(canvas: Canvas) {
        val preview = deletePreview
        if (preview.isEmpty()) return
        val label = preview.replace(SPACES, " ").trim()
        if (label.isEmpty()) return
        val barWidth = oneHandedLayout?.let { context.dpf(it.width) } ?: width.toFloat()
        chipText.typeface = Typeface.DEFAULT
        chipText.textSize = context.dpf(15f)
        chipText.color = colors.deleteAccent
        val padH = context.dpf(14f)
        val maxChipW = barWidth - context.dpf(24f)
        val fitted = TextUtils.ellipsize(label, chipText, max(0f, maxChipW - 2 * padH), TextUtils.TruncateAt.START)
        val textW = chipText.measureText(fitted, 0, fitted.length)
        val chipW = textW + 2 * padH
        val chipH = min(barHeight - context.dpf(8f), context.dpf(34f)).coerceAtLeast(context.dpf(20f))
        val left = (barWidth - chipW) / 2f
        val top = (barHeight - chipH) / 2f
        val radius = context.dpf(8f)
        sliderFill.color = colors.deleteChip
        canvas.drawRoundRect(left, top, left + chipW, top + chipH, radius, radius, sliderFill)
        val fm = chipText.fontMetrics
        val baseline = top + chipH / 2f - (fm.ascent + fm.descent) / 2f
        val textLeft = left + padH
        val align = chipText.textAlign
        chipText.textAlign = Paint.Align.LEFT
        canvas.drawText(fitted, 0, fitted.length, textLeft, baseline, chipText)
        chipText.textAlign = align
        sliderStroke.color = colors.deleteAccent
        sliderStroke.strokeWidth = context.dpf(1.6f)
        val strikeY = baseline - chipText.textSize * 0.30f
        canvas.drawLine(textLeft, strikeY, textLeft + textW, strikeY, sliderStroke)
    }

    private fun drawDeleteSlider(canvas: Canvas) {
        val rowKeys = deleteRow()
        val delete = rowKeys.firstOrNull { it.kind == Key.Kind.DELETE } ?: return
        val rest = delete.frame
        // The track spans the row where it really sits: full width, or the one-handed block.
        val track = RectF(rowKeys.minOf { it.frame.left }, rest.top, rowKeys.maxOf { it.frame.right }, rest.bottom)
        val radius = context.dpf(8f)
        val thumbW = rest.width()
        val restCenter = rest.centerX()
        val minCenter = track.left + thumbW / 2f
        val travelRangePx = max(0f, restCenter - minCenter)
        val rawTravelPx = max(0f, deleteDownX - deleteFingerX)
        // Once the slide has reached the first word in the text, the thumb stops there.
        val travelPx = if (deleteMaxWords >= 0) min(rawTravelPx, context.dpf(DeleteSliderScale.travelDp(deleteMaxWords))) else rawTravelPx
        val words = deleteWords
        val panDp = max(0f, toDp(travelPx) - toDp(travelRangePx))
        val thumbCenter = max(minCenter, restCenter - travelPx)

        // The track, then the part the thumb has passed (to its right) and the ruler's marks.
        sliderFill.color = colors.key
        canvas.drawRoundRect(track, radius, radius, sliderFill)
        sliderPath.reset()
        sliderPath.addRoundRect(track, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(sliderPath)
        sliderFill.color = colors.deleteTint
        canvas.drawRect(thumbCenter, track.top, track.right, track.bottom, sliderFill)
        val reachDp = toDp(travelRangePx) + toDp(max(0f, track.right - restCenter)) + 1f
        val lastTick = min(DeleteSliderScale.words(panDp + reachDp) + 1, MAX_TICKS)
        val tickStroke = context.dpf(2f)
        // Marks sit at real word boundaries spaced at least TICK_STEP_DP apart, so gaps stay even.
        for ((mark, n) in DeleteSliderScale.tickWords(lastTick).withIndex()) {
            val x = restCenter - context.dpf(DeleteSliderScale.travelDp(n) - panDp)
            if (x < track.left - tickStroke || x > track.right + tickStroke) continue
            // Every fourth mark is taller, giving the ruler an even rhythm without uneven gaps.
            val major = (mark + 1) % 4 == 0
            val height = track.height() * (if (major) 0.34f else 0.19f)
            sliderStroke.color = if (n <= words) colors.deleteAccent else colors.hint
            sliderStroke.strokeWidth = if (major) context.dpf(2.2f) else context.dpf(1.7f)
            canvas.drawLine(x, track.centerY() - height / 2f, x, track.centerY() + height / 2f, sliderStroke)
        }
        canvas.restore()

        // The Delete key itself, now the red thumb, riding the finger within the track.
        val thumb = RectF(thumbCenter - thumbW / 2f, rest.top, thumbCenter + thumbW / 2f, rest.bottom)
        sliderFill.color = colors.deleteAccent
        canvas.drawRoundRect(thumb, radius, radius, sliderFill)
        IconPainter.draw(canvas, Icon.DELETE, thumb, context.dpf(delete.iconSize), Color.WHITE)
    }

    private fun trailAlpha(now: Long, time: Long, extra: Float = 1f): Int {
        val remaining = 1f - (now - time).toFloat() / TRAIL_LIFETIME_MS
        if (remaining <= 0f) return 0
        val eased = remaining * (2f - remaining)
        return (TRAIL_MAX_ALPHA * eased * extra).toInt().coerceIn(0, 255)
    }

    private fun pruneTrail(points: MutableList<SwipePoint>, times: MutableList<Long>, now: Long) {
        while (points.size > 2 && now - times[0] > TRAIL_LIFETIME_MS) {
            points.removeAt(0)
            times.removeAt(0)
        }
    }

    private fun drawTrail(canvas: Canvas, points: List<SwipePoint>, times: List<Long>, now: Long, extra: Float) {
        if (points.size < 2) return
        val path = swipeTrailPath
        path.reset()
        path.moveTo(points[0].x, points[0].y)
        if (points.size == 2) {
            path.lineTo(points[1].x, points[1].y)
        } else {
            for (i in 1 until points.size - 1) {
                val control = points[i]
                val next = points[i + 1]
                path.quadTo(control.x, control.y, (control.x + next.x) / 2f, (control.y + next.y) / 2f)
            }
            val last = points.last()
            path.lineTo(last.x, last.y)
        }
        val startAlpha = trailAlpha(now, times.first(), extra)
        val endAlpha = trailAlpha(now, times.last(), extra)
        if (startAlpha == 0 && endAlpha == 0) return
        val rgb = colors.text and 0x00FFFFFF
        val first = points.first()
        val last = points.last()
        swipeTrail.shader = if (kotlin.math.hypot(last.x - first.x, last.y - first.y) > 2f) {
            LinearGradient(first.x, first.y, last.x, last.y,
                intArrayOf(rgb or (startAlpha shl 24), rgb or (endAlpha shl 24)), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        } else null
        swipeTrail.color = rgb or (maxOf(startAlpha, endAlpha) shl 24)
        swipeTrail.strokeWidth = context.dpf(4.0f)
        canvas.drawPath(path, swipeTrail)
    }

    private fun drawSwipeTrail(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        swipe.pruneDraw(now, TRAIL_LIFETIME_MS)
        drawTrail(canvas, swipe.drawPoints, swipe.drawTimes, now, 1f)
        postInvalidateOnAnimation()
    }

    private fun drawFadingTrail(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val progress = (now - trailFadeStarted).toFloat() / TRAIL_FADE_MS
        if (progress >= 1f) {
            trailFadePoints.clear()
            trailFadeTimes.clear()
            return
        }
        pruneTrail(trailFadePoints, trailFadeTimes, now)
        val extra = (1f - progress).coerceIn(0f, 1f)
        drawTrail(canvas, trailFadePoints, trailFadeTimes, now, extra)
        postInvalidateOnAnimation()
    }

    private fun boundsRect(bounds: BarBounds) = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)

    private fun drawBar(canvas: Canvas) {
        for ((index, slot) in barLayout.slots.withIndex()) {
            val rect = boundsRect(slot.bounds)
            when (slot) {
                is BarSlot.Mode -> drawModeChip(canvas, slot)
                is BarSlot.StaticLabel -> drawLiteralLabel(canvas, slot)
                is BarSlot.Suggestion -> drawSuggestion(canvas, slot, rect, index)
                is BarSlot.Emoji -> {
                    text.textSize = barDp(22f)
                    text.typeface = Typeface.DEFAULT
                    text.textAlign = Paint.Align.CENTER
                    text.color = colors.text
                    canvas.drawText(slot.emoji, rect.centerX(), baseline(rect), text)
                }
                is BarSlot.Overflow -> IconPainter.draw(
                    canvas, if (slot.open) Icon.CHEVRON_UP else Icon.CHEVRON_DOWN, rect, barDp(20f), colors.text,
                )
                is BarSlot.Settings -> {
                    IconPainter.draw(canvas, Icon.GEAR, rect, barDp(22f), colors.secondaryText)
                    if (slot.updateAvailable) {
                        fill.color = SetupStyle.blue
                        canvas.drawCircle(rect.centerX() + barDp(10f), rect.centerY() - barDp(9f), barDp(4f), fill)
                    }
                }
                is BarSlot.Restore -> drawRestoreChip(canvas, slot.key, slot.display, rect)
                is BarSlot.VoiceRestore -> drawRestoreChip(canvas, slot.key, slot.display, rect)
                is BarSlot.Mic -> IconPainter.draw(canvas, Icon.MIC, rect, barDp(22f), colors.secondaryText)
                is BarSlot.History -> {
                    // Dimmed as the cursor drag dims the keys, only less.
                    val color = if (slot.enabled) colors.secondaryText else (colors.secondaryText and 0x00FFFFFF) or (0x59 shl 24)
                    IconPainter.draw(canvas, if (slot.undo) Icon.UNDO else Icon.REDO, rect, barDp(22f), color)
                }
                is BarSlot.Paste -> drawPasteChip(canvas, slot)
                is BarSlot.Shortcut -> if (slot.bounds.width > 0f) drawShortcut(canvas, slot)
            }
        }
    }

    private fun drawShortcut(canvas: Canvas, slot: BarSlot.Shortcut) {
        canvas.save()
        canvas.clipRect(boundsRect(slot.bounds))
        val pill = boundsRect(slot.pill)
        fill.color = if (barPressedKey == slot.key) colors.pressed else colors.key
        canvas.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, fill)
        text.typeface = Typeface.DEFAULT
        text.textAlign = Paint.Align.CENTER
        text.textSize = barDp(15f)
        text.color = colors.text
        canvas.drawText(slot.display, pill.centerX(), baseline(pill), text)
        canvas.restore()
    }

    private fun drawLiteralLabel(canvas: Canvas, slot: BarSlot.StaticLabel) {
        chipText.typeface = Typeface.DEFAULT
        chipText.textSize = barDp(16f)
        chipText.color = colors.secondaryText
        val fm = chipText.fontMetrics
        canvas.drawText(slot.text, slot.bounds.left, slot.bounds.centerY - (fm.ascent + fm.descent) / 2f, chipText)
    }

    private fun drawSuggestion(canvas: Canvas, slot: BarSlot.Suggestion, rect: RectF, index: Int) {
        val radius = barDp(5f)
        val item = slot.item
        if (item.selected) {
            fill.color = colors.selectedPrediction
            canvas.drawRoundRect(
                RectF(rect.left + 1f, rect.top + barDp(4f), rect.right - 1f, rect.bottom - barDp(4f)),
                radius, radius, fill,
            )
        }
        text.textAlign = Paint.Align.CENTER
        text.textSize = barDp(17f)
        text.typeface = if (item.selected) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        text.color = colors.text
        val label = if (item.original) "“${item.shown}”" else item.shown
        val available = rect.width() - barDp(12f)
        val fitted = TextUtils.ellipsize(label, text, available, TextUtils.TruncateAt.END).toString()
        if (item.typed == null) canvas.drawText(fitted, rect.centerX(), baseline(rect), text)
        else canvas.drawCompletion(fitted, item.typed, rect.centerX(), baseline(rect), text, colors.secondaryText)
        val next = barLayout.slots.getOrNull(index + 1)
        if (next is BarSlot.Suggestion && abs(next.bounds.left - slot.bounds.right) < 0.5f) {
            fill.color = colors.divider
            val h = rect.height() * 0.65f
            canvas.drawRect(rect.right - 0.5f, rect.centerY() - h / 2f, rect.right + 0.5f, rect.centerY() + h / 2f, fill)
        }
    }

    private fun drawRestoreChip(canvas: Canvas, key: String, display: String, rect: RectF) {
        val radius = barDp(5f)
        val pill = RectF(rect.left + 1f, rect.top + barDp(4f), rect.right - 1f, rect.bottom - barDp(4f))
        fill.style = Paint.Style.FILL
        fill.color = if (barPressedKey == key) colors.pressed else colors.selectedPrediction
        canvas.drawRoundRect(pill, radius, radius, fill)
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = barDp(RestoreChip.PILL_BORDER_DP)
        fill.color = (colors.hint and 0x00FFFFFF) or (RestoreChip.PILL_BORDER_ALPHA shl 24)
        val inset = fill.strokeWidth / 2f
        canvas.drawRoundRect(
            RectF(pill.left + inset, pill.top + inset, pill.right - inset, pill.bottom - inset),
            radius, radius, fill,
        )
        fill.style = Paint.Style.FILL
        val icon = barDp(RestoreChip.ICON_SIZE_DP)
        val gap = barDp(RestoreChip.ICON_GAP_DP)
        text.textSize = barDp(17f)
        text.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        text.color = colors.text
        val wordWidth = if (display.isEmpty()) 0f else text.measureText(display)
        val layout = RestoreChip.layout(rect.centerX(), icon, gap, wordWidth)
        val box = RectF(layout.iconLeft, rect.centerY() - icon / 2f, layout.iconRight, rect.centerY() + icon / 2f)
        IconPainter.draw(canvas, RestoreChip.icon(), box, icon, colors.secondaryText)
        if (display.isNotEmpty()) {
            val align = text.textAlign
            text.textAlign = Paint.Align.LEFT
            canvas.drawText(display, layout.wordLeft, baseline(rect), text)
            text.textAlign = align
        }
    }

    private fun drawPasteChip(canvas: Canvas, slot: BarSlot.Paste) {
        val pill = boundsRect(slot.pill)
        fill.color = if (barPressedKey == slot.key) colors.pressed else colors.key
        val radius = pill.height() / 2f
        canvas.drawRoundRect(pill, radius, radius, fill)
        val icon = barDp(18f)
        val pad = barDp(10f)
        val gap = barDp(6f)
        val top = pill.centerY() - icon / 2f
        IconPainter.draw(canvas, Icon.CLIPBOARD, RectF(pill.left + pad, top, pill.left + pad + icon, top + icon), icon, colors.text)
        if (slot.preview.isNotEmpty()) {
            chipText.typeface = Typeface.DEFAULT
            chipText.textSize = barDp(15f)
            chipText.color = colors.text
            val fm = chipText.fontMetrics
            canvas.drawText(
                slot.preview,
                pill.left + pad + icon + gap,
                pill.centerY() - (fm.ascent + fm.descent) / 2f,
                chipText,
            )
        }
    }

    /** EN ⇄, ने+EN ⇄, ने ⇄ or कख ⇄, then a divider before the content. */
    private fun drawModeChip(canvas: Canvas, slot: BarSlot.Mode) {
        val rect = boundsRect(slot.bounds)
        chipText.typeface = Typeface.DEFAULT
        chipText.textSize = barDp(15f)
        chipText.color = colors.secondaryText
        val x = slot.bounds.left + barDp(10f)
        val fm = chipText.fontMetrics
        canvas.drawText(slot.mode.shortLabel, x, slot.bounds.centerY - (fm.ascent + fm.descent) / 2f, chipText)
        val arrows = barDp(14f)
        val ax = x + chipText.measureText(slot.mode.shortLabel) + barDp(4f)
        IconPainter.draw(canvas, Icon.SWAP, RectF(ax, 0f, ax + arrows, barHeight), arrows, colors.secondaryText)
        fill.color = colors.divider
        val h = rect.height() * 0.65f
        canvas.drawRect(rect.right - 0.5f, rect.centerY() - h / 2f, rect.right + 0.5f, rect.centerY() + h / 2f, fill)
    }

    private fun drawKey(canvas: Canvas, key: Key) {
        val r = key.frame
        // Flat keys, as on Gboard. ?123 and the action key are pills.
        val pill = key.style == Key.Style.PAGE || key.style == Key.Style.ACTION
        val radius = if (pill) r.height() / 2 else keyDp(8f)
        fill.color = when {
            key.pressed && !pill -> colors.pressed
            key.style == Key.Style.FUNCTION -> colors.functionKey
            key.style == Key.Style.PAGE -> colors.pageKey
            key.style == Key.Style.ACTION -> colors.actionKey
            else -> colors.key
        }
        canvas.drawRoundRect(r, radius, radius, fill)
        if (key.pressed && pill) { fill.color = (colors.onAccent and 0x00FFFFFF) or (0x1F shl 24); canvas.drawRoundRect(r, radius, radius, fill) }
        val dim = cursorPointer >= 0
        val color = if (!key.enabled) colors.secondaryText else if (pill) colors.onAccent else colors.text
        val faded = if (dim) (color and 0x00FFFFFF) or (0x26 shl 24) else color
        val icon = key.icon
        if (icon != null) {
            IconPainter.draw(canvas, icon, r, keyDp(key.iconSize), faded)
        } else if (key.label.isNotEmpty()) {
            text.typeface = Typeface.DEFAULT
            val maxWidth = r.width() - keyDp(4f)
            val sub = key.subLabel
            val letter = oneHandedLayout != null && key.kind == Key.Kind.CHARACTER
            val mainSize = if (letter) context.dpf(key.textSize * OneHandedLayout.LETTER_SCALE) else keyDp(key.textSize)
            if (sub == null) {
                text.textSize = mainSize
                text.color = faded
                val measured = text.measureText(key.label)
                if (measured > maxWidth) text.textSize *= max(0.6f, maxWidth / measured)
                // After the 60% shrink a long app action label still overflows: cut it short instead.
                // Not one that was shrunk to fit: rounding can leave it a hair too wide.
                val label = if (measured * 0.6f > maxWidth)
                    TextUtils.ellipsize(key.label, text, maxWidth, TextUtils.TruncateAt.END).toString() else key.label
                // Nepali letters fill the key up to their headline, so one with a corner digit sits lower.
                val drop = if (key.output != null && key.hint != null) keyDp(3.5f) else 0f
                canvas.drawText(label, r.centerX(), baseline(r) + drop, text)
            } else {
                val subSize = 12f
                text.textSize = mainSize
                val mainWidth = text.measureText(key.label)
                small.typeface = Typeface.DEFAULT
                small.textAlign = Paint.Align.CENTER
                small.textSize = keyDp(subSize)
                val subWidth = small.measureText(sub)
                val gap = keyDp(4f)
                val total = mainWidth + gap + subWidth
                val scale = if (total > maxWidth) maxWidth / total else 1f
                text.textSize = mainSize * scale
                small.textSize = keyDp(subSize * scale)
                val fittedMain = text.measureText(key.label)
                val fittedSub = small.measureText(sub)
                val start = r.centerX() - (fittedMain + gap + fittedSub) / 2f
                val y = baseline(r)
                text.color = faded
                small.color = if (dim) (colors.hint and 0x00FFFFFF) or (0x26 shl 24) else colors.hint
                canvas.drawText(key.label, start + fittedMain / 2f, y, text)
                canvas.drawText(sub, start + fittedMain + gap + fittedSub / 2f, y, small)
                small.textAlign = Paint.Align.RIGHT
            }
        }
        key.hint?.let { hint ->
            small.textSize = keyDp(if (key.output != null) 10f else 12f)
            small.typeface = Typeface.DEFAULT
            small.color = if (dim) (colors.hint and 0x00FFFFFF) or (0x26 shl 24) else colors.hint
            canvas.drawText(hint, r.right - keyDp(5f), r.top + keyDp(if (key.output != null) 2.5f else 4f) - small.fontMetrics.ascent * 0.72f, small)
        }
        if (key.kind == Key.Kind.SPACE && spaceIndicator.isNotEmpty()) {
            small.textSize = keyDp(10f)
            small.color = if (dim) (colors.secondaryText and 0x00FFFFFF) or (0x26 shl 24) else colors.secondaryText
            canvas.drawText(spaceIndicator, r.right - keyDp(6f), r.bottom - keyDp(5f), small)
        }
    }

    private fun drawPopup(canvas: Canvas, key: Key) {
        if (previewSuppressed) return
        val r = key.frame
        val w = r.width() + context.dpf(16f)
        val h = context.dpf(50f)
        val x = min(max(context.dpf(2f), r.centerX() - w / 2), width - w - context.dpf(2f))
        val rect = RectF(x, max(0f, r.top - h - context.dpf(4f)), x + w, max(0f, r.top - h - context.dpf(4f)) + h)
        val radius = context.dpf(10f)
        fill.color = colors.shadow
        canvas.drawRoundRect(rect.left, rect.top + context.dpf(1.5f), rect.right, rect.bottom + context.dpf(1.5f), radius, radius, fill)
        fill.color = colors.popup
        canvas.drawRoundRect(rect, radius, radius, fill)
        text.typeface = Typeface.DEFAULT
        text.textSize = context.dpf(32f)
        text.color = colors.text
        val room = rect.width() - context.dpf(8f)
        val measured = text.measureText(key.label)
        if (measured > room) text.textSize *= room / measured
        canvas.drawText(key.label, rect.centerX(), baseline(rect), text)
    }

    private fun baseline(rect: RectF): Float {
        val fm = text.fontMetrics
        return rect.centerY() - (fm.ascent + fm.descent) / 2
    }

    // MARK: Touches

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                began(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                val id = event.getPointerId(i)
                if (id == swipe.pointerId) {
                    for (h in 0 until event.historySize) moved(id, event.getHistoricalX(i, h), event.getHistoricalY(i, h))
                }
                moved(id, event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                val id = event.getPointerId(i)
                // Where the finger lifts decides what a Delete slide deletes, even if no move reported it.
                if (id == deletePointer && deleteSwiping) deleteMoved(event.getX(i))
                ended(id, event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        return true
    }

    fun cancelTouches() {
        clearTrailFade()
        swipe.reset()
        for (id in active.keys.toList()) release(id, cancelled = true)
        barPointer = -1
        barPressedKey = null
        barTouch.cancel()
        roundPointer = -1
        roundPressed = null
        invalidate()
    }

    /** Cancels only a glide, leaving a held Delete/Space/key touch alive. */
    fun cancelGlide() {
        val id = swipe.pointerId
        val wasActive = swipe.isActive
        val hadSwipe = swipe.isTracking || wasActive || trailFadePoints.isNotEmpty()
        if (!hadSwipe) return
        clearTrailFade()
        swipe.reset()
        if (wasActive && id >= 0 && active[id] != null) release(id, cancelled = true)
        invalidate()
    }

    private fun began(id: Int, x: Float, y: Float) {
        // An active glide owns the keyboard until it ends or is cancelled.
        if (swipe.isActive) return
        val round = roundButtonAt(x, y)
        if (round != null) { roundBegan(id, round, x, y); return }
        if (oneHandedLayout?.takes(toDp(x), toDp(y), shownSide, toDp(height.toFloat())) == false) return
        if (y < barHeight && barState.visible) { barBegan(id, x - blockLeft); return }
        if (keysHidden || cursorPointer >= 0) return
        val index = if (keypadMode) KeypadGrid.nearest(x, y, keypadFrames)
            else decoder.choose(PointF(x, y), targets, listener?.letterContext(), listener?.letterModel())
        index ?: return
        val key = keys.getOrNull(index) ?: return
        if (!key.enabled) return
        listener?.onKeyTouchStart()
        // Fast typing overlaps fingers: finish the earlier key first, in order.
        finishHeldKeys(x, y)
        active[id] = key
        if (key.kind == Key.Kind.CHARACTER && key.letter != null && menuPointer < 0 && listener?.canSwipe() == true) {
            val threshold = max(context.dpf(40f), key.frame.width() * 1.4f)
            swipe.begin(id, x, y, SystemClock.uptimeMillis(), trace = true,
                left = key.frame.left, top = key.frame.top, right = key.frame.right, bottom = key.frame.bottom)
            swipeThreshold = threshold
        }
        key.pressed = true
        tapFeedback()
        if (key.kind == Key.Kind.CHARACTER || key.kind == Key.Kind.COMMAND) waitForMenu(id, key)
        when (key.kind) {
            Key.Kind.CHARACTER -> if (!previewSuppressed) popupKey = key
            Key.Kind.DELETE -> {
                deletePointer = id; deleteDownX = x; deleteFingerX = x; deleteWords = 0; deleteMaxWords = -1; deleteSwiping = false
                listener?.onDeleteDown()
            }
            Key.Kind.IMMEDIATE -> listener?.onKey(key)
            Key.Kind.SPACE -> waitForCursorHold(id, x, y)
            Key.Kind.SYSTEM -> waitForGlobeHold(id)
            Key.Kind.COMMAND -> Unit
        }
        invalidate()
    }

    private fun finishHeldKeys(x: Float, y: Float) {
        for (earlier in active.filterValues { (it.typesOnRelease || it.kind == Key.Kind.DELETE) && it.kind != Key.Kind.SYSTEM }.keys.toList()) ended(earlier, x, y)
    }

    private fun roundButtonAt(x: Float, y: Float) = roundButtons.firstOrNull { it.touches(toDp(x), toDp(y)) }

    /** A gesture that moving the keys would break. */
    private val gestureUnderWay get() = swipe.isActive || cursorPointer >= 0 || menuPointer >= 0 || deleteSwiping

    private fun roundBegan(id: Int, button: RoundButton, x: Float, y: Float) {
        if (roundPointer >= 0 || gestureUnderWay) return
        finishHeldKeys(x, y)
        roundPointer = id
        roundPressed = button.target
        tapFeedback()
        invalidate()
    }

    private fun roundEnded(x: Float, y: Float) {
        val pressed = roundPressed
        roundPointer = -1
        roundPressed = null
        invalidate()
        if (pressed == null || roundButtonAt(x, y)?.target != pressed || gestureUnderWay) return
        // A key pressed since then types before it moves away from its finger.
        finishHeldKeys(x, y)
        // A finger resting on the bar would seem to slide as far as the bar moves, and turn the suggestion page.
        barPointer = -1
        barPressedKey = null
        barTouch.cancel()
        listener?.onOneHanded(pressed)
    }

    private fun moved(id: Int, viewX: Float, y: Float) {
        val x = if (id == barPointer) viewX - blockLeft else viewX
        if (id == roundPointer) {
            if (roundPressed != null && roundButtonAt(x, y)?.target != roundPressed) { roundPressed = null; invalidate() }
            return
        }
        if (id == barPointer) {
            val scrolled = barTouch.scroll(x, touchSlop)
            if (barTouch.scrolling) {
                barPressedKey = null
                scrollShortcuts(scrolled)
                invalidate()
            } else if (barTouch.move(x, context.dpf(30f))) {
                barPressedKey = null
                listener?.onSwipePredictions(if (x < barDownX) 1 else -1)
            } else if (barPressedKey != null && barTouch.pressedKey == null) {
                barPressedKey = null
                invalidate()
            }
            return
        }
        if (id == cursorPointer) { moveCursor(x, y); return }
        if (id == menuPointer) { selectMenuChoice(x, y); return }
        if (id == swipe.pointerId && swipe.tracing) {
            val wasStarted = swipe.started
            swipe.move(id, x, y, SystemClock.uptimeMillis(), swipeThreshold)
            if (!wasStarted && swipe.started) {
                active[id]?.let { key ->
                    key.pressed = false
                    if (popupKey === key) popupKey = null
                }
                menuRunnable?.let(handler::removeCallbacks)
                menuRunnable = null
                listener?.onSwipeStart()
                invalidate()
            }
            return
        }
        val key = active[id] ?: return
        if (key.kind == Key.Kind.DELETE && id == deletePointer) { deleteMoved(x); return }
        if (key.kind == Key.Kind.SPACE) {
            val slid = CursorDrag.startsSliding(toDp(x - spaceDownX), toDp(y - spaceDownY))
            // Count from where the slide began to move the cursor, however far this event jumped.
            spaceX = if (slid) spaceDownX + context.dpf(CursorDrag.SLIDE_START) * (x - spaceDownX).sign else x
            spaceY = y
            if (slid) { startCursor(id); moveCursor(x, y) }
            return
        }
        if (key.kind != Key.Kind.CHARACTER) return
        if (KeyDecoder.distance(key.frame, PointF(x, y)) <= context.dpf(64f)) return
        val next = keys.filter { it.kind == Key.Kind.CHARACTER }.minByOrNull { KeyDecoder.distance(it.frame, PointF(x, y)) } ?: return
        if (next === key) return
        key.pressed = false
        next.pressed = true
        active[id] = next
        popupKey = if (!previewSuppressed) next else null
        waitForMenu(id, next)
        invalidate()
    }

    private fun ended(id: Int, x: Float, y: Float) {
        if (id == barPointer) { barEnded(x - blockLeft); return }
        if (id == roundPointer) { roundEnded(x, y); return }
        if (id == swipe.pointerId) {
            val wasSwipe = swipe.started
            val points = if (wasSwipe) swipe.rawPoints.map { it.x to it.y } else emptyList()
            if (wasSwipe) startTrailFade()
            swipe.reset()
            if (wasSwipe) {
                release(id)
                listener?.onSwipe(points, letterKeys())
                invalidate()
                return
            }
        }
        val key = active[id] ?: return
        val movedCursor = id == cursorPointer
        val heldGlobe = key.kind == Key.Kind.SYSTEM && holdRunnable == null
        if (id == menuPointer) {
            val choice = menu?.choices?.getOrNull(menuSelected)
            release(id)
            if (choice != null) listener?.onHeldChoice(key, choice)
            return
        }
        release(id)
        if (movedCursor || heldGlobe) return
        if (key.typesOnRelease) listener?.onKey(key)
    }

    private fun release(id: Int, cancelled: Boolean = false) {
        val key = active.remove(id) ?: return
        key.pressed = false
        if (menuKey === key) closeMenu()
        if (key.kind == Key.Kind.DELETE) {
            val swiped = deleteSwiping && id == deletePointer
            if (id == deletePointer) { deletePointer = -1; deleteSwiping = false; deleteFingerX = 0f; deleteWords = 0; deleteMaxWords = -1 }
            if (swiped) listener?.onDeleteSwipeEnd(cancelled) else listener?.onDeleteUp(deletes = !cancelled)
        }
        if (key.kind == Key.Kind.SPACE || key.kind == Key.Kind.SYSTEM) endHold(id)
        if (popupKey === key) popupKey = null
        invalidate()
    }

    // MARK: Slide on Space, or hold it, to move the cursor; hold the globe for the keyboard list

    private fun waitForCursorHold(id: Int, x: Float, y: Float) {
        holdRunnable?.let(handler::removeCallbacks)
        spaceDownX = x
        spaceDownY = y
        spaceX = x
        spaceY = y
        val run = Runnable { startCursor(id) }
        holdRunnable = run
        handler.postDelayed(run, 400)
    }

    private fun startCursor(id: Int) {
        holdRunnable?.let(handler::removeCallbacks)
        holdRunnable = null
        if (active[id] == null || cursorPointer >= 0) return
        cursorPointer = id
        cursorDrag = CursorDrag(toDp(spaceX), toDp(spaceY))
        invalidate()
        listener?.onCursorStart()
    }

    private fun waitForGlobeHold(id: Int) {
        holdRunnable?.let(handler::removeCallbacks)
        val run = Runnable {
            holdRunnable = null
            if (active[id] != null) listener?.onGlobeHold()
        }
        holdRunnable = run
        handler.postDelayed(run, 400)
    }

    // MARK: Hold a key for its menu, as on Gboard

    private fun waitForMenu(id: Int, key: Key) {
        menuRunnable?.let(handler::removeCallbacks)
        val run = Runnable {
            menuRunnable = null
            if (active[id] !== key || menuPointer >= 0 || cursorPointer >= 0 || swipe.isActive) return@Runnable
            val held = listener?.heldMenu(key) ?: return@Runnable
            openMenu(id, key, held)
        }
        menuRunnable = run
        handler.postDelayed(run, MENU_DELAY_MS)
    }

    private fun openMenu(id: Int, key: Key, held: HeldMenu) {
        swipe.reset()
        menuPointer = id
        menuKey = key
        menu = held
        menuSelected = held.primary
        popupKey = null
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        // Cells in this view's coordinates; the primary choice sits right above the key.
        val margin = context.dpf(4f)
        val cellW = min(context.dpf(44f), (width - 2 * margin - context.dpf(12f)) / held.columns)
        val cellH = context.dpf(46f)
        val pad = context.dpf(6f)
        val boxW = held.columns * cellW + 2 * pad
        val boxH = held.rows * cellH + 2 * pad
        val primaryColumn = (held.primary - (held.rows - 1) * held.columns).coerceIn(0, held.columns - 1)
        val left = (key.frame.centerX() - pad - (primaryColumn + 0.5f) * cellW).coerceIn(margin, max(margin, width - boxW - margin))
        val top = key.frame.top - context.dpf(10f) - boxH
        menuCells.clear()
        for (i in held.choices.indices) {
            val row = i / held.columns
            val column = i % held.columns
            // A short top row lines up on the right, so the bottom row's choices stay under their keys.
            val x = left + pad + column * cellW
            val y = top + pad + row * cellH
            menuCells += RectF(x, y, x + cellW, y + cellH)
        }
        val view = MenuView(RectF(left, top, left + boxW, top + boxH))
        val window = android.widget.PopupWindow(view, boxW.toInt() + 1, boxH.toInt() + 1, false)
        window.isClippingEnabled = false
        window.isTouchable = false
        window.elevation = context.dpf(4f)
        val location = IntArray(2)
        getLocationInWindow(location)
        window.showAtLocation(this, android.view.Gravity.NO_GRAVITY, location[0] + left.toInt(), location[1] + top.toInt())
        menuWindow = window
        menuView = view
        invalidate()
    }

    private fun selectMenuChoice(x: Float, y: Float) {
        if (menuCells.isEmpty()) return
        val nearest = menuCells.indices.minByOrNull { i ->
            val c = menuCells[i]
            // Columns follow the finger closely; rows need a clear move up or down.
            val dx = x - c.centerX(); val dy = (y - c.centerY()) * 0.6f
            dx * dx + dy * dy
        } ?: return
        if (nearest != menuSelected) { menuSelected = nearest; menuView?.invalidate() }
    }

    private fun closeMenu() {
        menuRunnable?.let(handler::removeCallbacks)
        menuRunnable = null
        menuWindow?.dismiss()
        menuWindow = null
        menuView = null
        menuPointer = -1
        menuKey = null
        menu = null
        menuCells.clear()
    }

    /** The open menu, drawn in a window of its own so it can rise above the keyboard. */
    private inner class MenuView(private val box: RectF) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT }
        override fun onDraw(canvas: Canvas) {
            val held = menu ?: return
            paint.color = colors.popup
            val bounds = RectF(0f, 0f, box.width(), box.height())
            canvas.drawRoundRect(bounds, context.dpf(16f), context.dpf(16f), paint)
            for ((i, choice) in held.choices.withIndex()) {
                val c = RectF(menuCells[i]).apply { offset(-box.left, -box.top) }
                val selected = i == menuSelected
                if (selected) {
                    paint.color = colors.popupSelected
                    val d = min(c.width(), c.height()) / 2 - context.dpf(1f)
                    canvas.drawCircle(c.centerX(), c.centerY(), d, paint)
                }
                val color = if (selected) colors.onAccent else colors.text
                if (choice == HeldKeys.SETTINGS) {
                    IconPainter.draw(canvas, Icon.GEAR, c, context.dpf(24f), color)
                } else {
                    label.color = color
                    val shown = NepaliKeyLayout.keycap(choice)
                    label.textSize = context.dpf(22f)
                    val room = c.width() - context.dpf(8f)
                    val measured = label.measureText(shown)
                    if (measured > room) label.textSize *= room / measured
                    val fm = label.fontMetrics
                    canvas.drawText(shown, c.centerX(), c.centerY() - (fm.ascent + fm.descent) / 2, label)
                }
            }
        }
    }

    // MARK: Slide left from Delete: its row opens into a ruler and the key becomes the thumb;
    // the words selected follow the finger with DeleteSliderScale, and lifting deletes them.

    private fun deleteMoved(x: Float) {
        deleteFingerX = x
        val slid = deleteDownX - x
        if (!deleteSwiping) {
            if (slid < context.dpf(DELETE_SWIPE_START)) return
            deleteSwiping = listener?.onDeleteSwipeStart() == true
            if (!deleteSwiping) { deletePointer = -1; return }
            deleteWords = 0
            deleteMaxWords = -1
        }
        val requested = DeleteSliderScale.words(toDp(max(0f, slid)))
        val words = if (deleteMaxWords >= 0) min(requested, deleteMaxWords) else requested
        if (words != deleteWords) {
            val actual = listener?.onDeleteSwipe(words) ?: words
            if (actual < words) deleteMaxWords = actual
            if (actual != deleteWords) {
                deleteWords = actual
                if (KeyTaps.enabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            invalidate()
        }
    }

    private fun startTrailFade() {
        trailFadePoints.clear()
        trailFadePoints.addAll(swipe.drawPoints)
        trailFadeTimes.clear()
        trailFadeTimes.addAll(swipe.drawTimes)
        trailFadeStarted = SystemClock.uptimeMillis()
    }

    private fun clearTrailFade() {
        trailFadePoints.clear()
        trailFadeTimes.clear()
    }

    fun letterKeys(): List<SwipeKey> = keys.mapNotNull { key ->
        val letter = key.letter ?: return@mapNotNull null
        if (key.frame.width() <= 0f || key.frame.height() <= 0f) return@mapNotNull null
        SwipeKey(letter.toString(), key.frame.left, key.frame.top, key.frame.width(), key.frame.height())
    }

    private fun toDp(pixels: Float) = pixels / context.dpf(1f)

    private fun moveCursor(x: Float, y: Float) {
        val drag = cursorDrag ?: return
        drag.move(toDp(x), toDp(y))
        if (drag.letters != 0 || drag.lines != 0) listener?.onCursorMove(drag.letters, drag.lines)
    }

    private fun endHold(id: Int) {
        holdRunnable?.let(handler::removeCallbacks)
        holdRunnable = null
        if (cursorPointer != id) return
        cursorPointer = -1
        invalidate()
        listener?.onCursorEnd()
    }

    // MARK: Bar

    private fun barBegan(id: Int, x: Float) {
        if (barPointer >= 0) return
        barPointer = id
        barDownX = x
        val region = barLayout.regionAt(x, barHeight / 2f)
        val slot = (region as? BarRegion.Slot)?.slot
        val inSuggestionArea = slot is BarSlot.Suggestion || region is BarRegion.SuggestionArea
        barTouch.down(slot, inSuggestionArea, x, inShortcuts = barLayout.shortcutStrip?.bounds?.contains(x, barHeight / 2f) == true)
        barPressedKey = slot?.key
        if (slot?.action != null) tapFeedback()
        invalidate()
    }

    private fun barEnded(x: Float) {
        // Only the horizontal position counts, as on touch down: a finger that lifts a little
        // above or below the bar still taps the slot under it.
        val slotAtRelease = barLayout.slotAt(x, barHeight / 2f)
        val released = barTouch.up(x, slotAtRelease)
        barPointer = -1
        barPressedKey = null
        if (released != null) dispatchBarAction(released.action)
        invalidate()
    }

    private fun dispatchBarAction(action: BarAction?) {
        when (action) {
            BarAction.ModeTap -> listener?.onModeTap()
            is BarAction.SuggestionTap -> listener?.onPrediction(action.value)
            BarAction.PasteTap -> listener?.onPasteTap()
            BarAction.SettingsTap -> listener?.onSettingsTap()
            BarAction.OverflowTap -> listener?.onMoreTap()
            is BarAction.EmojiTap -> listener?.onEmojiSuggestion(action.emoji)
            BarAction.MicTap -> listener?.onMicTap()
            BarAction.VoiceRestore -> listener?.onVoiceRestore()
            BarAction.UndoTap -> listener?.onHistoryTap(undo = true)
            BarAction.RedoTap -> listener?.onHistoryTap(undo = false)
            is BarAction.ShortcutTap -> listener?.onShortcutTap(action.version, action.index)
            null -> Unit
        }
    }

    // MARK: Accessibility: every key and suggestion is a virtual view.

    private sealed class Node(val bounds: RectF, val label: String) {
        class KeyNode(val key: Key) : Node(key.frame, key.description)
        class Bar(rect: RectF, label: String, val enabled: Boolean = true, val shortcut: BarSlot.Shortcut? = null, val action: () -> Unit) : Node(rect, label)
    }

    private fun nodes(): List<Node> {
        val list = ArrayList<Node>()
        if (barState.visible) {
            for (slot in barLayout.slots) {
                val action = slot.action
                if (action == null && slot !is BarSlot.History) continue
                val shortcut = slot as? BarSlot.Shortcut
                list += Node.Bar(boundsRect(shortcut?.place ?: slot.bounds).apply { offset(blockLeft, 0f) }, slot.label, enabled = action != null, shortcut) { dispatchBarAction(action) }
            }
        }
        if (!keysHidden) keys.forEach { list += Node.KeyNode(it) }
        if (!roundButtonsCovered) for (button in roundButtons) {
            val touch = RectF(context.dpf(button.left), context.dpf(button.top), context.dpf(button.right), context.dpf(button.bottom))
            list += Node.Bar(touch, button.label) { listener?.onOneHanded(button.target) }
        }
        return list
    }

    fun notifyAccessibilityChanged() {
        if (isAttachedToWindow) sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    private val provider = object : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
            val all = nodes()
            if (virtualViewId == HOST_VIEW_ID) {
                val info = AccessibilityNodeInfo.obtain(this@KeyboardView)
                onInitializeAccessibilityNodeInfo(info)
                all.indices.forEach { info.addChild(this@KeyboardView, it) }
                return info
            }
            val node = all.getOrNull(virtualViewId) ?: return null
            val info = AccessibilityNodeInfo.obtain(this@KeyboardView, virtualViewId)
            info.setParent(this@KeyboardView)
            info.packageName = context.packageName
            info.className = "android.widget.Button"
            info.contentDescription = node.label
            val rect = Rect()
            node.bounds.roundOut(rect)
            info.setBoundsInParent(rect)
            val location = IntArray(2)
            getLocationOnScreen(location)
            rect.offset(location[0], location[1])
            info.setBoundsInScreen(rect)
            val enabled = when (node) { is Node.KeyNode -> node.key.enabled; is Node.Bar -> node.enabled }
            info.isEnabled = enabled
            info.isVisibleToUser = true
            info.isClickable = enabled
            if (enabled) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
            (node as? Node.Bar)?.shortcut?.let {
                val focused = it.index == focusedShortcut
                info.isAccessibilityFocused = focused
                info.addAction(if (focused) AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                    else AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
                // Those scrolled out share the edge of the strip, so their places do not give their order.
                if (it.index > 0) info.setTraversalAfter(this@KeyboardView, virtualViewId - 1)
            }
            return info
        }

        override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            if (virtualViewId == HOST_VIEW_ID) return performAccessibilityAction(action, arguments)
            val node = nodes().getOrNull(virtualViewId) ?: return false
            val shortcut = (node as? Node.Bar)?.shortcut
            if (shortcut != null && action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                focusedShortcut = shortcut.index
                showWhole(shortcut)
                sendAccessibilityEventForVirtual(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                return true
            }
            if (shortcut != null && action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
                if (focusedShortcut != shortcut.index) return false
                focusedShortcut = -1
                sendAccessibilityEventForVirtual(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                return true
            }
            if (action != AccessibilityNodeInfo.ACTION_CLICK) return false
            val enabled = when (node) { is Node.KeyNode -> node.key.enabled; is Node.Bar -> node.enabled }
            if (!enabled) return false
            when (node) {
                is Node.Bar -> node.action()
                is Node.KeyNode -> when (node.key.kind) {
                    Key.Kind.DELETE -> { listener?.onDeleteDown(); listener?.onDeleteUp(deletes = true) }
                    else -> listener?.onKey(node.key)
                }
            }
            sendAccessibilityEventForVirtual(virtualViewId)
            return true
        }
    }

    private fun sendAccessibilityEventForVirtual(id: Int, type: Int = AccessibilityEvent.TYPE_VIEW_CLICKED) {
        val event = AccessibilityEvent.obtain(type)
        event.setSource(this, id)
        event.packageName = context.packageName
        parent?.requestSendAccessibilityEvent(this, event)
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = provider

    override fun onDetachedFromWindow() {
        closeMenu()
        super.onDetachedFromWindow()
    }

    companion object {
        /** Gboard's default long-press delay. */
        const val MENU_DELAY_MS = 300L
        /** How far left Delete moves before its row opens into the ruler. */
        const val DELETE_SWIPE_START = 12f
        /** A ceiling on ruler marks drawn per frame; only very long slides reach it. */
        const val MAX_TICKS = 2000
        private val SPACES = Regex("\\s+")
        const val TRAIL_LIFETIME_MS = 500L
        const val TRAIL_FADE_MS = 140L
        const val TRAIL_MAX_ALPHA = 0x73

        fun predictionSlot(index: Int, count: Int) = if (count == 1) 1 else index
        fun predictionIndex(cell: Int, count: Int) = if (count == 1) { if (cell == 1) 0 else -1 } else cell
    }
}
