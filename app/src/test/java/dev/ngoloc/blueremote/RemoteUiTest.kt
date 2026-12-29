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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RemoteUiTest {
    private fun allViews(root: View): List<View> =
        listOf(root) + if (root is ViewGroup) (0 until root.childCount).flatMap { allViews(root.getChildAt(it)) } else emptyList()

    @Test fun mouseKeyboardScreenMatchesReferenceAndBackIsUnlocked() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            assertFalse(RemoteService.running)
            val root = activity.findViewById<android.widget.FrameLayout>(android.R.id.content).getChildAt(0)
            val views = allViews(root)
            val texts = views.filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(texts.contains("Mouse / Keyboard"))
            assertTrue(texts.any { it.endsWith("disconnected ▾") })
            // No known device and no failed retries yet: ready banner, not failure.
            // The pink failure banner appears only after auto-reconnect exhausts.
            assertTrue(texts.contains("Ready to connect"))
            assertFalse(texts.any { it.startsWith("Đã kết nối:") })
            assertTrue(texts.contains("Choose the remote device to control."))
            val buttons = views.filterIsInstance<Button>().map { it.text.toString() }
            assertTrue(buttons.contains("Connect"))
            assertTrue(buttons.containsAll(listOf("Undo", "Redo", "Copy", "Paste", "←", "→", "Home", "Menu")))
            // Back is present, plainly labelled and unlocked: no "Unlock Back", no lock state.
            assertTrue(buttons.contains("Back"))
            assertFalse(buttons.any { it.contains("Unlock") })
            val back = views.filter { it.isShown }.filterIsInstance<Button>().single { it.text.toString() == "Back" }
            assertTrue(back.isEnabled)
            back.performClick() // No session: must not crash or start one.
            assertFalse(RemoteService.running)
            // Keyboard icon switches to the existing keyboard panel.
            val keyboardIcon = views.filter { it.isShown }.single { it.contentDescription == "Bàn phím" }
            keyboardIcon.performClick()
            assertFalse(RemoteService.running)
        } finally { controller.pause().stop().destroy() }
    }
    @Test fun composingDraftSurvivesPanelRecreationWithoutConnecting() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val preferences = activity.getSharedPreferences("keyboard", 0)
            preferences.edit().putString("draft", "Tiếng Việt\nhello").putString("mode", "compose").commit()
            val panel = KeyboardPanel(activity) { null }
            val field = (0 until panel.view.childCount).map(panel.view::getChildAt)
                .filterIsInstance<com.google.android.material.textfield.TextInputLayout>().single()
            assertEquals("Tiếng Việt\nhello", field.editText!!.text.toString())
            field.editText!!.setText("Bản nháp mới")
            assertEquals("Bản nháp mới", preferences.getString("draft", null))
            val modes = (0 until panel.view.childCount).map(panel.view::getChildAt)
                .filterIsInstance<com.google.android.material.button.MaterialButtonToggleGroup>().single()
            fun modeButton(title: String) = (0 until modes.childCount).map(modes::getChildAt)
                .filterIsInstance<com.google.android.material.button.MaterialButton>()
                .single { it.text == title }
            modeButton("PC keyboard").performClick()
            assertEquals(android.view.View.GONE, field.visibility)
            assertEquals("pc", preferences.getString("mode", null))
            modeButton("Soạn & gửi").performClick()
            assertEquals(android.view.View.VISIBLE, field.visibility)
            assertEquals("Bản nháp mới", field.editText!!.text.toString())
        } finally { controller.pause().stop().destroy() }
    }
    @Test fun connectedStateClearsStaleNotConnectedMessage() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val panel = KeyboardPanel(controller.get()) { null }
            panel.setConnected(false)
            var texts = allViews(panel.view).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(texts.any { it.startsWith("Kết nối thiết bị để gửi") })
            panel.setConnected(true)
            texts = allViews(panel.view).filterIsInstance<TextView>().map { it.text.toString() }
            assertFalse(texts.any { it.startsWith("Kết nối thiết bị để gửi") })
            assertTrue(texts.any { it.startsWith("Đã kết nối") })
        } finally { controller.pause().stop().destroy() }
    }
    @Test fun settingsShowsCheckUpdateButton() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val root = activity.findViewById<android.widget.FrameLayout>(android.R.id.content).getChildAt(0)
            allViews(root).single { it.contentDescription == "Cài đặt" }.performClick()
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            assertNotNull(dialog)
            val buttons = allViews(dialog.window!!.decorView).filterIsInstance<Button>()
                .map { it.text.toString() }
            assertTrue(buttons.contains("Kiểm tra cập nhật"))
        } finally { controller.pause().stop().destroy() }
    }
    @Test fun pcModeIsRestoredWhenPanelIsRecreated() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.getSharedPreferences("keyboard", 0).edit().putString("mode", "pc").commit()
            val panel = KeyboardPanel(activity) { null }
            val field = (0 until panel.view.childCount).map(panel.view::getChildAt)
                .filterIsInstance<com.google.android.material.textfield.TextInputLayout>().single()
            assertEquals(android.view.View.GONE, field.visibility)
        } finally { controller.pause().stop().destroy() }
    }
}
