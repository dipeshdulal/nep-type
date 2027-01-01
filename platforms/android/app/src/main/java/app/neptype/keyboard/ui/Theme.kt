package app.neptype.keyboard.ui

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import java.io.File
import kotlin.math.roundToInt

/** The iPhone app's dark palette, value for value. */
object Graphite {
    val background = gray(30)
    val surface = gray(39)
    val ink = gray(232)
    val muted = gray(170)
    val line = gray(61)
    val accent = gray(215)
    val onAccent = gray(34)
}

/** Setup guide colours, as on iPhone. */
object SetupStyle {
    val blue = argb(0xFF, 10, 99, 255)
    val darkBlue = argb(0xFF, 23, 56, 110)
    val ring = argb(0xFF, 107, 163, 255)
    /** The dark blue behind anything the pictures point at. */
    val tint = argb(0xFF, 29, 49, 87)
    val success = argb(0xFF, 122, 212, 139)
    val warning = argb(0xFF, 240, 180, 91)
    val promptBackground = argb(0xFF, 48, 48, 48)
    val promptBorder = argb(0xFF, 90, 90, 90)
}

/**
 * Resolved app-screen palette. Dark keeps the Graphite values the apps always used; light is the
 * shared warm neutral companion. Values are plain ARGB ints so contrast tests run on the JVM.
 */
data class AppTheme(
    val isDark: Boolean,
    val background: Int,
    val surface: Int,
    val surface2: Int,
    val surface3: Int,
    val ink: Int,
    val muted: Int,
    val faint: Int,
    val line: Int,
    val lineStrong: Int,
    val accent: Int,
    val onAccent: Int,
    val accentSoft: Int,
    val link: Int,
    val brandBlue: Int,
    val ring: Int,
    val tint: Int,
    val tintStrong: Int,
    val success: Int,
    val warning: Int,
    val chipBackground: Int,
    val segmentedTrack: Int,
    val segmentedActive: Int,
    val crimson: Int,
    val flagBlue: Int,
    val emblem: Int,
    val hairline: Int,
    val promptBackground: Int,
    val promptBorder: Int,
    val pressHighlight: Int,
    val textHighlight: Int,
) {
    companion object {
        val Light = AppTheme(
            isDark = false,
            background = argb(0xFF, 0xF4, 0xF4, 0xF2),
            surface = argb(0xFF, 0xFF, 0xFF, 0xFF),
            surface2 = argb(0xFF, 0xF8, 0xF8, 0xF6),
            surface3 = argb(0xFF, 0xEC, 0xEC, 0xE9),
            ink = argb(0xFF, 0x1D, 0x1D, 0x1C),
            muted = argb(0xFF, 0x5F, 0x5F, 0x5B),
            faint = argb(0xFF, 0x6F, 0x6F, 0x69),
            line = argb(0xFF, 0xD9, 0xD9, 0xD4),
            lineStrong = argb(0xFF, 0xC6, 0xC6, 0xC0),
            accent = argb(0xFF, 0x24, 0x24, 0x23),
            onAccent = argb(0xFF, 0xFB, 0xFB, 0xF9),
            accentSoft = argb(0xFF, 0xEC, 0xEC, 0xE8),
            link = argb(0xFF, 0x0A, 0x5B, 0xD7),
            brandBlue = argb(0xFF, 0x0A, 0x63, 0xFF),
            ring = argb(0xFF, 0x0A, 0x63, 0xFF),
            tint = argb(0xFF, 0xEA, 0xF2, 0xFF),
            tintStrong = argb(0xFF, 0xCF, 0xE0, 0xFF),
            success = argb(0xFF, 0x1E, 0x7A, 0x3B),
            warning = argb(0xFF, 0x9A, 0x5B, 0x00),
            chipBackground = argb(0xFF, 0xFF, 0xFF, 0xFF),
            segmentedTrack = argb(0xFF, 0xED, 0xED, 0xEA),
            segmentedActive = argb(0xFF, 0xFF, 0xFF, 0xFF),
            crimson = argb(0xFF, 0xDC, 0x14, 0x3C),
            flagBlue = argb(0xFF, 0x00, 0x38, 0x93),
            emblem = argb(0xFF, 0xFF, 0xFF, 0xFF),
            hairline = argb(18, 0x18, 0x18, 0x16),
            promptBackground = argb(0xFF, 0xF8, 0xF8, 0xF6),
            promptBorder = argb(0xFF, 0xC6, 0xC6, 0xC0),
            pressHighlight = argb(28, 0x1D, 0x1D, 0x1C),
            textHighlight = argb(64, 0x0A, 0x63, 0xFF),
        )

        val Dark = AppTheme(
            isDark = true,
            background = argb(0xFF, 0x1E, 0x1E, 0x1E),
            surface = argb(0xFF, 0x27, 0x27, 0x27),
            surface2 = argb(0xFF, 0x2E, 0x2E, 0x2E),
            surface3 = argb(0xFF, 0x38, 0x38, 0x38),
            ink = argb(0xFF, 0xE8, 0xE8, 0xE8),
            muted = argb(0xFF, 0xAA, 0xAA, 0xAA),
            faint = argb(0xFF, 0x9A, 0x9A, 0x9A),
            line = argb(0xFF, 0x3D, 0x3D, 0x3D),
            lineStrong = argb(0xFF, 0x55, 0x55, 0x55),
            accent = argb(0xFF, 0xD7, 0xD7, 0xD7),
            onAccent = argb(0xFF, 0x22, 0x22, 0x22),
            accentSoft = argb(0xFF, 0x35, 0x35, 0x35),
            link = argb(0xFF, 0x8A, 0xB4, 0xFF),
            brandBlue = argb(0xFF, 0x6B, 0xA3, 0xFF),
            ring = argb(0xFF, 0x8A, 0xB4, 0xFF),
            tint = argb(0xFF, 0x1D, 0x31, 0x57),
            tintStrong = argb(0xFF, 0x29, 0x45, 0x79),
            success = argb(0xFF, 0x7A, 0xD4, 0x8B),
            warning = argb(0xFF, 0xF0, 0xB4, 0x5B),
            chipBackground = argb(0xFF, 0x2B, 0x2B, 0x2B),
            segmentedTrack = argb(0xFF, 0x2F, 0x2F, 0x2F),
            segmentedActive = argb(0xFF, 0x3E, 0x3E, 0x3E),
            crimson = argb(0xFF, 0x7A, 0x11, 0x29),
            flagBlue = argb(0xFF, 0x00, 0x38, 0x93),
            emblem = argb(0xFF, 0xF3, 0xE4, 0xE7),
            hairline = argb(18, 0xFF, 0xFF, 0xFF),
            promptBackground = argb(0xFF, 0x2E, 0x2E, 0x2E),
            promptBorder = argb(0xFF, 0x55, 0x55, 0x55),
            pressHighlight = argb(60, 0xFF, 0xFF, 0xFF),
            textHighlight = argb(90, 0xD7, 0xD7, 0xD7),
        )

        fun of(dark: Boolean): AppTheme = if (dark) Dark else Light
    }
}

fun argb(a: Int, r: Int, g: Int, b: Int): Int =
    ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

/** System, Light or Dark, as chosen on this device. */
enum class AppearancePreference(val raw: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    fun resolvedDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun parse(raw: String?): AppearancePreference? = entries.firstOrNull { it.raw == raw }
    }
}

/**
 * Stores the appearance choice in the existing "neptype" SharedPreferences. An existing install
 * with no appearance key yet keeps Dark once; a fresh install defaults to System. Detection runs
 * before the new key is written.
 */
class AppearanceStore(
    private val prefs: SharedPreferences,
    private val hasLegacyDraft: () -> Boolean = { false },
) {
    fun read(): AppearancePreference {
        val stored = runCatching { prefs.getString(KEY, null) }.getOrNull()
        AppearancePreference.parse(stored)?.let { return it }
        val fallback = if (isExistingInstall()) AppearancePreference.DARK else AppearancePreference.SYSTEM
        prefs.edit().putString(KEY, fallback.raw).apply()
        return fallback
    }

    fun write(preference: AppearancePreference) {
        prefs.edit().putString(KEY, preference.raw).apply()
    }

    fun isExistingInstall(): Boolean =
        runCatching { prefs.all.keys.any { it != KEY } }.getOrDefault(false) || hasLegacyDraft()

    companion object {
        const val KEY = "appearance"
        const val PREFS = "neptype"
    }
}

fun Context.appearanceStore(): AppearanceStore {
    val draft = File(noBackupFilesDir, "draft-v1.json")
    return AppearanceStore(getSharedPreferences(AppearanceStore.PREFS, Context.MODE_PRIVATE)) { draft.exists() }
}

/** Beta tag colours: app screens use resolved tokens, the keyboard keeps its original colours. */
fun betaTagColors(dark: Boolean, keyboard: Boolean): Pair<Int, Int> = if (keyboard) {
    (if (dark) argb(0xFF, 165, 198, 255) else argb(0xFF, 8, 70, 180)) to
        (if (dark) argb(0xFF, 29, 49, 87) else argb(0xFF, 217, 230, 255))
} else {
    val theme = AppTheme.of(dark)
    theme.link to theme.tint
}

fun isSystemDark(configuration: Configuration): Boolean =
    (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

fun Context.systemIsDark(): Boolean = isSystemDark(resources.configuration)

/** The resolved palette for views built without an explicit Activity theme. */
object AppThemeState {
    @Volatile
    var current: AppTheme = AppTheme.Dark
}

/**
 * The keyboard's colours follow the system light or dark setting. Keys use the phone's own
 * Material You colours where Android has them (12 and later), the same tones Gboard uses, so
 * someone coming from Gboard sees the keyboard they know. Older phones get Gboard's default blue.
 */
class KeyboardColors(val dark: Boolean, private val context: Context? = null) {
    private val system = context != null && Build.VERSION.SDK_INT >= 31
    private fun tone(id: Int, fallback: Int) = if (system) context!!.getColor(id) else fallback

    val background = if (dark) tone(android.R.color.system_neutral1_900, Color.rgb(26, 27, 32))
        else tone(android.R.color.system_neutral1_50, Color.rgb(241, 240, 247))
    val key = if (dark) tone(android.R.color.system_neutral1_800, Color.rgb(47, 48, 54)) else Color.WHITE
    /** Shift, delete, comma, full stop and the symbol page keys. */
    val functionKey = if (dark) tone(android.R.color.system_neutral1_700, Color.rgb(69, 70, 76))
        else tone(android.R.color.system_accent2_100, Color.rgb(220, 226, 249))
    /** ?123 and ABC. */
    val pageKey = if (dark) tone(android.R.color.system_accent2_300, Color.rgb(164, 171, 193))
        else tone(android.R.color.system_accent2_200, Color.rgb(192, 198, 220))
    /** Return, search, send and the other editor actions. */
    val actionKey = if (dark) tone(android.R.color.system_accent1_100, Color.rgb(217, 226, 255))
        else tone(android.R.color.system_accent1_200, Color.rgb(176, 198, 255))
    /** Text on the page and action keys, which stay light in dark mode. */
    val onAccent = tone(android.R.color.system_neutral1_900, Color.rgb(26, 27, 32))
    val text = if (dark) tone(android.R.color.system_neutral1_100, Color.rgb(227, 226, 233))
        else tone(android.R.color.system_neutral1_900, Color.rgb(26, 27, 32))
    val secondaryText = if (dark) gray(166) else gray(97)
    /** The small digit in the corner of q to p. */
    val hint = if (dark) tone(android.R.color.system_neutral1_300, Color.rgb(145, 144, 151))
        else tone(android.R.color.system_neutral1_600, Color.rgb(94, 94, 101))
    val divider = if (dark) gray(64) else gray(166)
    val selectedPrediction = if (dark) gray(61) else Color.WHITE
    /** Behind the three typing modes in the settings panel. */
    val settingsTrack = if (dark) gray(43) else Color.rgb(221, 224, 230)
    /** The switch when off, and the lines between rows in the settings panel. */
    val settingsOff = if (dark) gray(110) else gray(166)
    val popup = if (dark) tone(android.R.color.system_neutral1_700, gray(92)) else Color.WHITE
    /** The highlighted choice in a held key's menu. */
    val popupSelected = actionKey
    val pressed = if (dark) tone(android.R.color.system_neutral1_600, gray(122))
        else tone(android.R.color.system_neutral1_100, Color.rgb(227, 226, 233))
    val shadow = if (dark) Color.argb(60, 0, 0, 0) else Color.argb(80, 0, 0, 0)

    /** The Delete slider's red thumb, passed marks and chip text. */
    val deleteAccent = if (dark) Color.rgb(255, 110, 104) else Color.rgb(211, 47, 47)
    /** The track behind the Delete thumb once it has moved past it. */
    val deleteTint = if (dark) Color.rgb(82, 45, 47) else Color.rgb(248, 205, 208)
    /** Behind the floating chip that shows the words the slide is about to delete. */
    val deleteChip = if (dark) Color.rgb(64, 37, 40) else Color.rgb(250, 218, 220)

    /** Same Material You tones: false after a new wallpaper or color choice, as well as light/dark. */
    fun sameAs(other: KeyboardColors) =
        listOf(background, key, pageKey, actionKey, popup, pressed, deleteAccent, deleteTint, deleteChip) ==
            listOf(other.background, other.key, other.pageKey, other.actionKey, other.popup, other.pressed, other.deleteAccent, other.deleteTint, other.deleteChip)

    companion object {
        fun isDark(context: Context) =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}

fun gray(value: Int) = Color.rgb(value, value, value)

/** iOS points map to Android dp one to one. */
fun Context.dp(value: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).roundToInt()
fun Context.dp(value: Int): Int = dp(value.toFloat())
fun Context.dpf(value: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
