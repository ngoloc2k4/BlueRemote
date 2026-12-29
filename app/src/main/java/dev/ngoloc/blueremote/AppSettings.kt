package dev.ngoloc.blueremote

import android.content.Context
import kotlin.math.abs
import kotlin.math.exp

/** Persisted UI/behaviour settings (Stage 1). Existing keys keep their names. */
class AppSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val keyboardPrefs = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE)

    private fun bool(key: String, default: Boolean) = prefs.getBoolean(key, default)
    private fun putBool(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    private fun float(key: String, default: Float) = prefs.getFloat(key, default)
    private fun putFloat(key: String, value: Float) = prefs.edit().putFloat(key, value).apply()
    private fun string(key: String, default: String) = prefs.getString(key, default) ?: default
    private fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()

    // Controls tab
    var showMediaButtons: Boolean
        get() = bool("showMediaButtons", false); set(v) = putBool("showMediaButtons", v)
    var showShortcuts: Boolean
        get() = bool("showShortcuts", true); set(v) = putBool("showShortcuts", v)
    var showNavButtons: Boolean
        get() = bool("showNavButtons", true); set(v) = putBool("showNavButtons", v)

    // Mouse tab
    var airMouse: Boolean
        get() = bool("airMouse", false); set(v) = putBool("airMouse", v)
    var airMouseSensitivity: Float
        get() = float("airMouseSensitivity", 1f); set(v) = putFloat("airMouseSensitivity", v)
    var touchpadClicks: Boolean
        get() = bool("touchpadClicks", true); set(v) = putBool("touchpadClicks", v)
    var mouseButtonsPosition: ButtonsPosition
        get() = enumOr("mouseButtonsPosition", ButtonsPosition.BOTTOM)
        set(v) = putString("mouseButtonsPosition", v.name)
    /** Bitmask of visible click pads: 1 left, 2 right, 4 middle. */
    var mouseButtonsMask: Int
        get() = prefs.getInt("mouseButtonsMask", 1 or 2)
        set(v) = prefs.edit().putInt("mouseButtonsMask", v and 7).apply()
    var pointerSpeed: Float
        get() = float("sensitivity", 1f); set(v) = putFloat("sensitivity", v)
    var scrollBarPosition: ScrollBarPosition
        get() = enumOr("scrollBarPosition", ScrollBarPosition.RIGHT)
        set(v) = putString("scrollBarPosition", v.name)
    var scrollSpeed: Float
        // Falls back to the pre-0.13 shared sensitivity so upgrades keep their feel.
        get() = if (prefs.contains("scrollSpeed")) float("scrollSpeed", 1f) else pointerSpeed
        set(v) = putFloat("scrollSpeed", v)
    var invertScroll: Boolean
        get() = bool("reverseScroll", false); set(v) = putBool("reverseScroll", v)
    var scrollMomentum: Boolean
        get() = bool("scrollMomentum", true); set(v) = putBool("scrollMomentum", v)
    var jiggler: JigglerMode
        // Pre-reverse builds stored an interval name; any interval meant "on".
        get() = when (string("jiggler", JigglerMode.OFF.name)) {
            JigglerMode.OFF.name, "OFF" -> JigglerMode.OFF
            JigglerMode.ALWAYS.name -> JigglerMode.ALWAYS
            else -> JigglerMode.SCREEN_ON
        }
        set(v) = putString("jiggler", v.name)
    var penMode: Boolean
        get() = bool("penMode", false); set(v) = putBool("penMode", v)

    // Keyboard tab. Language mirrors the existing Telex switch in "keyboard" prefs.
    var keyboardLanguage: KeyboardLanguage
        get() = if (prefs.contains("keyboardLanguage")) enumOr("keyboardLanguage", KeyboardLanguage.ENGLISH_US)
            else if (keyboardPrefs.getBoolean("telex", false)) KeyboardLanguage.VIETNAMESE_TELEX
            else KeyboardLanguage.ENGLISH_US
        set(v) {
            putString("keyboardLanguage", v.name)
            keyboardPrefs.edit().putBoolean("telex", v == KeyboardLanguage.VIETNAMESE_TELEX).apply()
        }
    val telex get() = keyboardLanguage == KeyboardLanguage.VIETNAMESE_TELEX
    var textInputBar: TextInputBarMode
        get() = enumOr("textInputBar", TextInputBarMode.WHEN_KEYBOARD_ACTIVE)
        set(v) = putString("textInputBar", v.name)
    /** Last Direct/Compose choice on the main-screen input bar. */
    var mainInputMode: MainInputMode
        get() = enumOr("mainInputMode", MainInputMode.DIRECT)
        set(v) = putString("mainInputMode", v.name)
    var volumeUpAction: VolumeAction
        get() = volumeAction("volumeUpAction"); set(v) = putString("volumeUpAction", v.name)
    var volumeDownAction: VolumeAction
        get() = volumeAction("volumeDownAction"); set(v) = putString("volumeDownAction", v.name)

    /** Maps pre-reverse stored names onto the verified option set. */
    private fun volumeAction(key: String): VolumeAction = when (string(key, VolumeAction.SYSTEM.name)) {
        "DEFAULT", "DISABLED" -> VolumeAction.SYSTEM
        "LEFT_CLICK" -> VolumeAction.MOUSE_LEFT
        "SCROLL_UP", "SCROLL_DOWN" -> VolumeAction.SYSTEM
        else -> enumOr(key, VolumeAction.SYSTEM)
    }

    // Display tab
    var themeColor: ThemeColor
        get() = enumOr("themeColor", ThemeColor.DEFAULT); set(v) = putString("themeColor", v.name)
    var design: Design
        get() = enumOr("design", Design.LIGHT); set(v) = putString("design", v.name)
    var tronStyle: Boolean
        get() = bool("tronStyle", false); set(v) = putBool("tronStyle", v)
    var startFullscreen: Boolean
        get() = bool("startFullscreen", false); set(v) = putBool("startFullscreen", v)
    var orientation: ScreenOrientation
        get() = enumOr("orientation", ScreenOrientation.SYSTEM); set(v) = putString("orientation", v.name)
    var keepScreenOn: Boolean
        get() = bool("keepScreenOn", true); set(v) = putBool("keepScreenOn", v)
    var showOverLockScreen: Boolean
        get() = bool("showOverLockScreen", false); set(v) = putBool("showOverLockScreen", v)
    var touchVibrations: Boolean
        get() = bool("touchVibrations", true); set(v) = putBool("touchVibrations", v)

    val palette: Palette
        get() {
            val night = context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            return Palette.of(design, tronStyle, themeColor, systemDark = night)
        }

    private inline fun <reified T : Enum<T>> enumOr(key: String, default: T): T =
        runCatching { enumValueOf<T>(string(key, default.name)) }.getOrDefault(default)
}

enum class ButtonsPosition(val label: String) { TOP("Top"), BOTTOM("Bottom") }
enum class ScrollBarPosition(val label: String) { LEFT("Left"), RIGHT("Right"), BOTTOM("Bottom") }
enum class KeyboardLanguage(val label: String) {
    ENGLISH_US("English US"), VIETNAMESE_TELEX("Vietnamese Telex")
}
enum class TextInputBarMode(val label: String) {
    WHEN_KEYBOARD_ACTIVE("When keyboard is active"), ALWAYS("Always"), NEVER("Never")
}
/** Verified option set: Light / Dark / Black / System default. */
enum class Design(val label: String) {
    LIGHT("Light"), DARK("Dark"), BLACK("Black"), SYSTEM("System default")
}
enum class ScreenOrientation(val label: String) {
    SYSTEM("System default"), PORTRAIT("Portrait"), LANDSCAPE("Landscape"),
    REVERSE_PORTRAIT("Reverse portrait"), REVERSE_LANDSCAPE("Reverse landscape")
}
/** Verified option set, in the reference order. */
enum class ThemeColor(val label: String) {
    DEFAULT("Default"), RED("Red"), PURPLE("Purple"), INDIGO("Indigo"), BLUE("Blue"),
    GREEN("Green"), YELLOW("Yellow"), ORANGE("Orange"), BROWN("Brown"), GREY("Grey"),
    BLUE_GREY("BlueGrey"), DYNAMIC("Dynamic")
}
/** The jiggler is a mode, not an interval (verified); the nudge period is fixed. */
enum class JigglerMode(val label: String) {
    OFF("Off"),
    SCREEN_ON("Only when screen is on"),
    ALWAYS("Always, even in background (check battery optimization if not working)")
}
enum class VolumeAction(val label: String) {
    SYSTEM("None (system volume)"), VOL_UP("Volume up"), VOL_DOWN("Volume down"),
    MOUSE_LEFT("Left mouse button"), MOUSE_RIGHT("Right mouse button"),
    PAGE_UP("Page up"), PAGE_DOWN("Page down")
}

/** Pure volume-button mapping: null means let the system handle the key. */
object VolumeMapping {
    fun actionFor(volumeUp: Boolean, up: VolumeAction, down: VolumeAction): VolumeAction? {
        val action = if (volumeUp) up else down
        return if (action == VolumeAction.SYSTEM) null else action
    }
    fun label(action: VolumeAction): String = action.label
}

/** Mouse jiggler: a tiny forth-and-back nudge that returns the pointer to place. */
object Jiggler {
    val steps = listOf(2 to 0, -2 to 0)
    const val INTERVAL_MS = 60_000L
    fun shouldRun(mode: JigglerMode, connected: Boolean, foreground: Boolean) = when (mode) {
        JigglerMode.OFF -> false
        JigglerMode.SCREEN_ON -> connected && foreground
        JigglerMode.ALWAYS -> connected
    }
}

/** Decaying scroll fling: feed an initial velocity in steps/second, tick for steps. */
class ScrollMomentum(initialVelocity: Float) {
    private var velocity = initialVelocity
    private var remainder = 0f
    val active get() = abs(velocity) > 2f
    fun tick(deltaMs: Long): Int {
        if (!active) return 0
        remainder += velocity * deltaMs / 1000f
        velocity = (velocity * exp(-deltaMs / 250.0)).toFloat()
        val steps = remainder.toInt()
        remainder -= steps
        return steps
    }
}

/** Gyroscope air-mouse math: phone held like a remote, screen up. */
object AirMouseMath {
    private const val DEAD_ZONE = 0.02f // rad/s; below this the hand is "still"
    private const val SCALE = 900f // pointer units per radian at sensitivity 1
    /** Returns pointer delta for one gyro sample; gx pitches, gz yaws. */
    fun delta(gx: Float, gz: Float, sensitivity: Float, deltaSeconds: Float): Pair<Float, Float> {
        val pitch = if (abs(gx) < DEAD_ZONE) 0f else gx
        val yaw = if (abs(gz) < DEAD_ZONE) 0f else gz
        val dt = deltaSeconds.coerceIn(0f, 0.1f)
        // Turn right (gz negative, clockwise from above) moves right;
        // tilt the top up (gx positive) moves up.
        return (-yaw * SCALE * sensitivity * dt + 0f) to (-pitch * SCALE * sensitivity * dt + 0f)
    }
}

/** Screen colours. Default light matches the pre-0.13 readable light UI. */
data class Palette(
    val background: Int, val surface: Int, val text: Int, val muted: Int,
    val accent: Int, val onAccent: Int, val touchpad: Int, val touchpadBorder: Int,
    val greyButton: Int, val selected: Int, val bannerBackground: Int, val bannerText: Int,
    val lightStatusBar: Boolean
) {
    companion object {
        fun of(design: Design, tron: Boolean, theme: ThemeColor, systemDark: Boolean = false): Palette {
            if (tron) return Palette(
                background = 0xFF000000.toInt(), surface = 0xFF06121A.toInt(),
                text = 0xFFD9FBFF.toInt(), muted = 0xFF7FD4E6.toInt(),
                accent = 0xFF04222E.toInt(), onAccent = 0xFF37F4FF.toInt(),
                touchpad = 0xFF010A0F.toInt(), touchpadBorder = 0xFF37F4FF.toInt(),
                greyButton = 0xFF04222E.toInt(), selected = 0xFF063B4D.toInt(),
                bannerBackground = 0xFF2A0A12.toInt(), bannerText = 0xFFFFC9D4.toInt(),
                lightStatusBar = false
            )
            val (button, pad) = when (theme) {
                ThemeColor.DEFAULT, ThemeColor.DYNAMIC -> 0xFF3578A6.toInt() to 0xFF0B4F6E.toInt()
                ThemeColor.RED -> 0xFFB3261E.toInt() to 0xFF7A1A14.toInt()
                ThemeColor.PURPLE -> 0xFF6D28D9.toInt() to 0xFF3B1470.toInt()
                ThemeColor.INDIGO -> 0xFF3949AB.toInt() to 0xFF1E2A6E.toInt()
                ThemeColor.BLUE -> 0xFF1565C0.toInt() to 0xFF0D3B73.toInt()
                ThemeColor.GREEN -> 0xFF15803D.toInt() to 0xFF14532D.toInt()
                ThemeColor.YELLOW -> 0xFFA16207.toInt() to 0xFF5F3A04.toInt()
                ThemeColor.ORANGE -> 0xFFC2410C.toInt() to 0xFF7C2D12.toInt()
                ThemeColor.BROWN -> 0xFF6D4C41.toInt() to 0xFF3E2723.toInt()
                ThemeColor.GREY -> 0xFF616161.toInt() to 0xFF333333.toInt()
                ThemeColor.BLUE_GREY -> 0xFF546E7A.toInt() to 0xFF263238.toInt()
            }
            val dark = design == Design.DARK || design == Design.BLACK ||
                (design == Design.SYSTEM && systemDark)
            if (design == Design.BLACK) return Palette(
                background = 0xFF000000.toInt(), surface = 0xFF101418.toInt(),
                text = 0xFFF2F5F8.toInt(), muted = 0xFFB6C2CF.toInt(),
                accent = button, onAccent = 0xFFFFFFFF.toInt(),
                touchpad = pad, touchpadBorder = 0,
                greyButton = 0xFF37474F.toInt(), selected = 0xFF1B2A38.toInt(),
                bannerBackground = 0xFF3A1518.toInt(), bannerText = 0xFFFFD7D4.toInt(),
                lightStatusBar = false
            )
            return if (dark) Palette(
                background = 0xFF111418.toInt(), surface = 0xFF1E242C.toInt(),
                text = 0xFFF2F5F8.toInt(), muted = 0xFFB6C2CF.toInt(),
                accent = button, onAccent = 0xFFFFFFFF.toInt(),
                touchpad = pad, touchpadBorder = 0,
                greyButton = 0xFF4A6572.toInt(), selected = 0xFF24455E.toInt(),
                bannerBackground = 0xFF4A1F22.toInt(), bannerText = 0xFFFFD7D4.toInt(),
                lightStatusBar = false
            ) else Palette(
                background = 0xFFFFFFFF.toInt(), surface = 0xFFF1F5F9.toInt(),
                text = 0xFF1B1B1B.toInt(), muted = 0xFF475569.toInt(),
                accent = button, onAccent = 0xFFFFFFFF.toInt(),
                touchpad = pad, touchpadBorder = 0,
                greyButton = 0xFF5F7D8C.toInt(), selected = 0xFFD7EAF7.toInt(),
                bannerBackground = 0xFFFBD9D7.toInt(), bannerText = 0xFF8B1A1A.toInt(),
                lightStatusBar = true
            )
        }
    }
}
