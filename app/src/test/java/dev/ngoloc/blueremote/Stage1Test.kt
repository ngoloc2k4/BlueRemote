package dev.ngoloc.blueremote

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.abs

class Stage1LogicTest {
    @Test fun consumerMediaUsagesFitExistingDescriptorRange() {
        assertEquals(0x00CD, HidReports.CONSUMER_PLAY_PAUSE)
        assertEquals(0x00B7, HidReports.CONSUMER_STOP)
        assertEquals(0x00B6, HidReports.CONSUMER_PREVIOUS)
        assertEquals(0x00B5, HidReports.CONSUMER_NEXT)
        assertEquals(0x00B3, HidReports.CONSUMER_FAST_FORWARD)
        assertEquals(0x00B4, HidReports.CONSUMER_REWIND)
        assertEquals(0x00E9, HidReports.CONSUMER_VOLUME_UP)
        assertEquals(0x00EA, HidReports.CONSUMER_VOLUME_DOWN)
        assertEquals(0x00E2, HidReports.CONSUMER_MUTE)
        // Descriptor consumer array is 0..0x0224; nothing may exceed it (no re-pairing).
        assertTrue(HidReports.consumerUsages.all { it in 0..0x0224 })
        assertArrayEquals(byteArrayOf(0xCD.toByte(), 0), HidReports.consumer(HidReports.CONSUMER_PLAY_PAUSE))
    }

    @Test fun keypadUsages() {
        assertEquals(0x53, HidReports.Keypad.NUM_LOCK)
        assertEquals(0x54, HidReports.Keypad.DIVIDE)
        assertEquals(0x55, HidReports.Keypad.MULTIPLY)
        assertEquals(0x56, HidReports.Keypad.MINUS)
        assertEquals(0x57, HidReports.Keypad.PLUS)
        assertEquals(0x58, HidReports.Keypad.ENTER)
        assertEquals(0x59, HidReports.Keypad.digit(1))
        assertEquals(0x61, HidReports.Keypad.digit(9))
        assertEquals(0x62, HidReports.Keypad.digit(0))
        assertEquals(0x63, HidReports.Keypad.DOT)
    }

    @Test fun volumeMappingDefaultsPassThrough() {
        // Verified option set: None (system volume) passes through to Android.
        assertNull(VolumeMapping.actionFor(true, VolumeAction.SYSTEM, VolumeAction.SYSTEM))
        assertNull(VolumeMapping.actionFor(false, VolumeAction.VOL_UP, VolumeAction.SYSTEM))
        assertEquals(
            VolumeAction.PAGE_UP,
            VolumeMapping.actionFor(true, VolumeAction.PAGE_UP, VolumeAction.SYSTEM)
        )
        assertEquals(
            VolumeAction.MOUSE_RIGHT,
            VolumeMapping.actionFor(false, VolumeAction.SYSTEM, VolumeAction.MOUSE_RIGHT)
        )
        assertEquals("None (system volume)", VolumeMapping.label(VolumeAction.SYSTEM))
        assertEquals(
            listOf(
                "None (system volume)", "Volume up", "Volume down",
                "Left mouse button", "Right mouse button", "Page up", "Page down"
            ),
            VolumeAction.values().map { it.label }
        )
    }

    @Test fun jigglerModes() {
        // Verified: the jiggler is a mode (Off / screen on / always), not an interval.
        assertFalse(Jiggler.shouldRun(JigglerMode.OFF, connected = true, foreground = true))
        assertFalse(Jiggler.shouldRun(JigglerMode.SCREEN_ON, connected = false, foreground = true))
        assertFalse(Jiggler.shouldRun(JigglerMode.SCREEN_ON, connected = true, foreground = false))
        assertTrue(Jiggler.shouldRun(JigglerMode.SCREEN_ON, connected = true, foreground = true))
        assertTrue(Jiggler.shouldRun(JigglerMode.ALWAYS, connected = true, foreground = false))
        assertFalse(Jiggler.shouldRun(JigglerMode.ALWAYS, connected = false, foreground = false))
        // Forth and back cancel out: the pointer ends where it started.
        assertEquals(0, Jiggler.steps.sumOf { it.first })
        assertEquals(0, Jiggler.steps.sumOf { it.second })
    }

    @Test fun scrollMomentumDecaysAndStops() {
        val momentum = ScrollMomentum(40f)
        var total = 0
        var ticks = 0
        while (momentum.active && ticks < 200) {
            total += momentum.tick(16)
            ticks++
        }
        assertFalse(momentum.active)
        assertTrue(total in 1..20)
        assertEquals(0, momentum.tick(16))
        val backwards = ScrollMomentum(-40f)
        assertTrue(backwards.tick(16) <= 0)
    }

    @Test fun airMouseMathSignAndDeadZone() {
        // Still hand: inside the dead zone nothing moves.
        assertEquals(0f to 0f, AirMouseMath.delta(0.01f, -0.01f, 1f, 0.016f))
        // Turn right (gz negative) moves right; tilt top up (gx positive) moves up.
        val (dx, dy) = AirMouseMath.delta(1f, -1f, 1f, 0.016f)
        assertTrue(dx > 0)
        assertTrue(dy < 0)
        // Sensitivity scales linearly.
        val (dx2, _) = AirMouseMath.delta(0f, -1f, 2f, 0.016f)
        assertTrue(abs(dx2 - 2 * dx) < 0.001f)
    }

    @Test fun palettesKeepReadableContrast() {
        val light = Palette.of(Design.LIGHT, tron = false, ThemeColor.DEFAULT)
        assertEquals(0xFFFFFFFF.toInt(), light.background)
        assertNotEquals(light.background, light.text)
        val dark = Palette.of(Design.DARK, tron = false, ThemeColor.DEFAULT)
        assertNotEquals(dark.background, dark.text)
        assertFalse(dark.lightStatusBar)
        val tron = Palette.of(Design.LIGHT, tron = true, ThemeColor.PURPLE)
        assertEquals(0xFF000000.toInt(), tron.background)
        assertNotEquals(0, tron.touchpadBorder)
        // Theme colour recolours the accent buttons and touchpad.
        val red = Palette.of(Design.LIGHT, tron = false, ThemeColor.RED)
        assertNotEquals(light.accent, red.accent)
        assertNotEquals(light.touchpad, red.touchpad)
        // Verified theme/design option sets, in reference order.
        assertEquals(
            listOf(
                "Default", "Red", "Purple", "Indigo", "Blue", "Green", "Yellow",
                "Orange", "Brown", "Grey", "BlueGrey", "Dynamic"
            ),
            ThemeColor.values().map { it.label }
        )
        assertEquals(
            listOf("Light", "Dark", "Black", "System default"),
            Design.values().map { it.label }
        )
        val black = Palette.of(Design.BLACK, tron = false, ThemeColor.DEFAULT)
        assertEquals(0xFF000000.toInt(), black.background)
        val systemDark = Palette.of(Design.SYSTEM, tron = false, ThemeColor.DEFAULT, systemDark = true)
        assertFalse(systemDark.lightStatusBar)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Stage1UiTest {
    private fun allViews(root: View): List<View> =
        listOf(root) + if (root is ViewGroup) (0 until root.childCount).flatMap { allViews(root.getChildAt(it)) } else emptyList()

    private fun rootOf(activity: MainActivity): View =
        activity.findViewById<android.widget.FrameLayout>(android.R.id.content).getChildAt(0)

    private fun texts(root: View) = allViews(root).filterIsInstance<TextView>().map { it.text.toString() }
    private fun shownTexts(root: View) =
        allViews(root).filter { it.isShown }.filterIsInstance<TextView>().map { it.text.toString() }

    @Test fun settingsDefaultsAndPersistence() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("ui", 0).edit().clear().commit()
        app.getSharedPreferences("keyboard", 0).edit().clear().commit()
        val settings = AppSettings(app)
        assertFalse(settings.showMediaButtons)
        assertTrue(settings.showShortcuts)
        assertTrue(settings.showNavButtons)
        assertEquals(ButtonsPosition.BOTTOM, settings.mouseButtonsPosition)
        assertEquals(ScrollBarPosition.RIGHT, settings.scrollBarPosition)
        assertEquals(Design.LIGHT, settings.design)
        assertEquals(TextInputBarMode.WHEN_KEYBOARD_ACTIVE, settings.textInputBar)
        assertEquals(VolumeAction.SYSTEM, settings.volumeUpAction)
        assertEquals(JigglerMode.OFF, settings.jiggler)

        settings.showMediaButtons = true
        settings.mouseButtonsMask = 1 or 4 or 2
        settings.scrollBarPosition = ScrollBarPosition.BOTTOM
        settings.design = Design.DARK
        settings.tronStyle = true
        settings.keyboardLanguage = KeyboardLanguage.VIETNAMESE_TELEX
        settings.volumeDownAction = VolumeAction.MOUSE_RIGHT
        settings.jiggler = JigglerMode.ALWAYS
        settings.airMouseSensitivity = 1.5f

        val reread = AppSettings(app)
        assertTrue(reread.showMediaButtons)
        assertEquals(7, reread.mouseButtonsMask)
        assertEquals(ScrollBarPosition.BOTTOM, reread.scrollBarPosition)
        assertEquals(Design.DARK, reread.design)
        assertTrue(reread.tronStyle)
        assertTrue(reread.telex)
        assertTrue(app.getSharedPreferences("keyboard", 0).getBoolean("telex", false))
        assertEquals(VolumeAction.MOUSE_RIGHT, reread.volumeDownAction)
        assertEquals(JigglerMode.ALWAYS, reread.jiggler)
        assertEquals(1.5f, reread.airMouseSensitivity)
    }

    @Test fun drawerListsStage1ScreensWithoutProOrStage2() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val root = rootOf(activity)
            allViews(root).filter { it.isShown && it is android.widget.ImageButton }.single { it.contentDescription == "Menu" }.performClick()
            val drawerTexts = texts(root)
            assertTrue(drawerTexts.containsAll(listOf(
                "BlueRemote", "Controls", "Mouse / Keyboard", "Multimedia", "PC keyboard",
                "Numpad", "Presenter", "Configuration", "Bluetooth devices",
                "Hold to drag", "Middle click", "Scroll up", "Scroll down",
                "Stop session", "Restart session", "Settings"
            )))
            assertFalse(drawerTexts.any { it.contains("PRO") || it.contains("Upgrade") || it.contains("Feedback") })
            // Stage 2 entries are omitted, not faked.
            assertFalse(drawerTexts.any { it.contains("Code scanner") || it.contains("Custom layout") })

            fun openEntry(title: String) {
                allViews(root).filter { it.isShown && it is android.widget.ImageButton }.single { it.contentDescription == "Menu" }.performClick()
                allViews(root).single { it.contentDescription == title }.performClick()
            }
            openEntry("Multimedia")
            assertTrue(shownTexts(root).contains("Multimedia"))
            val descriptions = allViews(root).filter { it.isShown }.mapNotNull { it.contentDescription?.toString() }
            assertTrue(descriptions.containsAll(listOf(
                "Previous", "Play / Pause", "Next", "Rewind", "Stop", "Fast forward",
                "Volume down", "Mute", "Volume up"
            )))
            openEntry("Numpad")
            assertTrue(shownTexts(root).containsAll(listOf("NumLock", "7", "0", "Enter")))
            openEntry("Presenter")
            assertTrue(shownTexts(root).any { it.contains("Start (F5)") })
            assertTrue(shownTexts(root).any { it.contains("Black (B)") })
            openEntry("PC keyboard")
            assertTrue(shownTexts(root).containsAll(listOf("F1", "F12")))
            openEntry("Bluetooth devices")
            assertTrue(shownTexts(root).contains("New connection"))
            assertTrue(shownTexts(root).any {
                it.startsWith("To control a device, select an existing Bluetooth device")
            })
            assertTrue(shownTexts(root).contains("+ New device"))
            assertTrue(shownTexts(root).contains("Bluetooth settings"))
            assertFalse(RemoteService.running)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun settingsSheetHasFourTabsAndNoProBadges() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val root = rootOf(activity)
            allViews(root).single { it.contentDescription == "Cài đặt" }.performClick()
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            assertNotNull(dialog)
            val decor = dialog.window!!.decorView
            assertTrue(texts(decor).containsAll(listOf("Controls", "Mouse", "Keyboard", "Display")))
            assertTrue(texts(decor).containsAll(listOf(
                "Show media control buttons", "Show shortcuts",
                "Show Android navigation buttons", "Kiểm tra cập nhật"
            )))
            fun openTab(title: String) {
                val label = allViews(decor).filterIsInstance<TextView>().first { it.text.toString() == title }
                (label.parent as View).performClick()
            }
            openTab("Mouse")
            assertTrue(texts(decor).containsAll(listOf(
                "Use Air Mouse", "Touch pad mouse clicks", "Display mouse buttons",
                "Mouse buttons", "Scroll bar",
                "Invert scroll direction", "Scroll momentum",
                "Move mouse periodically (Mouse Jiggler)", "Pen drawing mode"
            )))
            // Slider rows show "Title: value".
            assertTrue(texts(decor).any { it.startsWith("Pointer speed:") })
            assertTrue(texts(decor).any { it.startsWith("Scroll speed:") })
            assertTrue(texts(decor).any { it.startsWith("Air mouse sensitivity:") })
            openTab("Keyboard")
            assertTrue(texts(decor).containsAll(listOf(
                "Keyboard language", "Show text input bar",
                "Volume up button", "Volume down button"
            )))
            openTab("Display")
            assertTrue(texts(decor).containsAll(listOf(
                "Theme color", "Design", "Tron style", "Start in full screen mode",
                "Screen orientation", "Keep screen on", "Show app over lock screen",
                "Touch vibrations"
            )))
            assertFalse(texts(decor).any { it == "PRO" })
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun mainScreenHonoursControlsToggles() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("ui", 0).edit()
            .putBoolean("showShortcuts", false)
            .putBoolean("showNavButtons", false)
            .putBoolean("showMediaButtons", true)
            .putString("textInputBar", TextInputBarMode.ALWAYS.name)
            .commit()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val root = rootOf(controller.get())
            val buttons = allViews(root).filter { it.isShown }.filterIsInstance<Button>().map { it.text.toString() }
            assertFalse(buttons.contains("Undo"))
            assertFalse(buttons.contains("Back"))
            val descriptions = allViews(root).filter { it.isShown }.mapNotNull { it.contentDescription?.toString() }
            assertTrue(descriptions.contains("Play / Pause"))
            // Mode is implicit: Direct indicator label, not a switch button.
            assertTrue(texts(root).contains("Direct"))
            assertFalse(buttons.contains("Direct"))
            // Direct (default): greyed textbox, no echo, no eye/Send; clipboard + globe stay.
            assertTrue(descriptions.containsAll(listOf("Clipboard", "Ngôn ngữ bàn phím")))
            assertFalse(descriptions.contains("Hiện/ẩn nội dung"))
            assertFalse(descriptions.contains("Gửi đoạn văn"))
        } finally { controller.pause().stop().destroy() }
    }
}
