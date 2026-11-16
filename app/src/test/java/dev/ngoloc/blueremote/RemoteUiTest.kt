package dev.ngoloc.blueremote

import android.widget.LinearLayout
import com.google.android.material.tabs.TabLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RemoteUiTest {
    @Test fun activityStartsWithoutSessionAndCanOpenKeyboard() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            assertFalse(RemoteService.running)
            val root = activity.findViewById<android.widget.FrameLayout>(android.R.id.content).getChildAt(0) as LinearLayout
            val tabs = (0 until root.childCount).map(root::getChildAt).filterIsInstance<TabLayout>().single()
            tabs.getTabAt(1)!!.select()
            assertEquals(1, tabs.selectedTabPosition)
            assertFalse(RemoteService.running)
        } finally { controller.pause().stop().destroy() }
    }
    @Test fun composingDraftSurvivesPanelRecreationWithoutConnecting() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val preferences = activity.getSharedPreferences("keyboard", 0)
            preferences.edit().putString("draft", "Tiếng Việt\nhello").commit()
            val panel = KeyboardPanel(activity) { null }
            val field = (0 until panel.view.childCount).map(panel.view::getChildAt)
                .filterIsInstance<com.google.android.material.textfield.TextInputLayout>().single()
            assertEquals("Tiếng Việt\nhello", field.editText!!.text.toString())
            field.editText!!.setText("Bản nháp mới")
            assertEquals("Bản nháp mới", preferences.getString("draft", null))
            val modes = (0 until panel.view.childCount).map(panel.view::getChildAt)
                .filterIsInstance<com.google.android.material.button.MaterialButtonToggleGroup>().single()
            modes.getChildAt(2).performClick()
            assertEquals(android.view.View.GONE, field.visibility)
            modes.getChildAt(0).performClick()
            assertEquals(android.view.View.VISIBLE, field.visibility)
            assertEquals("Bản nháp mới", field.editText!!.text.toString())
        } finally { controller.pause().stop().destroy() }
    }
}
