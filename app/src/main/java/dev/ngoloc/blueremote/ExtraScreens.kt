package dev.ngoloc.blueremote

import android.content.Context
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton

/** Actions the extra screens need from MainActivity; keeps screens testable and small. */
class ScreenActions(
    val consumer: (Int) -> Unit,
    val key: (Int) -> Unit,
    val haptic: (View) -> Unit
)

private fun Context.pillButton(
    palette: Palette, text: String, color: Int, description: String = text, run: () -> Unit
) = MaterialButton(this).apply {
    this.text = text
    contentDescription = description
    isAllCaps = false
    textSize = 16f
    setTextColor(palette.onAccent)
    backgroundTintList = ColorStateList.valueOf(color)
    if (palette.touchpadBorder != 0) {
        strokeColor = ColorStateList.valueOf(palette.touchpadBorder)
        strokeWidth = dp(1)
    }
    cornerRadius = dp(16)
    insetTop = 0; insetBottom = 0
    minHeight = dp(56)
    setOnClickListener { run() }
}

private fun Context.buttonRow(buttons: List<View>, heightDp: Int = 56): LinearLayout {
    val row = LinearLayout(this)
    buttons.forEachIndexed { index, button ->
        row.addView(button, LinearLayout.LayoutParams(0, dp(heightDp), 1f).apply {
            if (index > 0) leftMargin = dp(6)
        })
    }
    return row
}

private fun LinearLayout.addSpaced(view: View, topDp: Int = 6) {
    addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(topDp) })
}

/** Hold-to-repeat for volume buttons: send on press, then repeat while held. */
private fun MaterialButton.repeatWhileHeld(send: () -> Unit) {
    val handler = Handler(Looper.getMainLooper())
    var fromTouch = false
    val repeat = object : Runnable {
        override fun run() {
            send()
            handler.postDelayed(this, 120)
        }
    }
    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                send()
                handler.postDelayed(repeat, 450)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(repeat)
                fromTouch = true
                performClick()
                fromTouch = false
                true
            }
            else -> false
        }
    }
    // Accessibility/test clicks send once; the touch path already sent on press.
    setOnClickListener { if (!fromTouch) send() }
}

/**
 * Multimedia screen: consumer-control media keys over the existing Report ID 3 path.
 * Returns the view plus a hint label MainActivity updates with connection state.
 */
fun multimediaScreen(context: Context, palette: Palette, actions: ScreenActions): Pair<View, TextView> {
    val root = context.column()
    val hint = context.label("", color = palette.muted)
    root.addView(hint)
    fun media(text: String, usage: Int, description: String = text) =
        context.pillButton(palette, text, palette.accent, description) {
            actions.haptic(root)
            actions.consumer(usage)
        }
    root.addSpaced(context.buttonRow(listOf(
        media("⏮", HidReports.CONSUMER_PREVIOUS, "Previous"),
        media("⏯", HidReports.CONSUMER_PLAY_PAUSE, "Play / Pause"),
        media("⏭", HidReports.CONSUMER_NEXT, "Next")
    ), 72))
    root.addSpaced(context.buttonRow(listOf(
        media("⏪", HidReports.CONSUMER_REWIND, "Rewind"),
        media("⏹", HidReports.CONSUMER_STOP, "Stop"),
        media("⏩", HidReports.CONSUMER_FAST_FORWARD, "Fast forward")
    ), 72))
    val volumeDown = media("Volume −", HidReports.CONSUMER_VOLUME_DOWN, "Volume down")
    val volumeUp = media("Volume +", HidReports.CONSUMER_VOLUME_UP, "Volume up")
    volumeDown.repeatWhileHeld { actions.consumer(HidReports.CONSUMER_VOLUME_DOWN) }
    volumeUp.repeatWhileHeld { actions.consumer(HidReports.CONSUMER_VOLUME_UP) }
    root.addSpaced(context.buttonRow(listOf(
        volumeDown,
        media("Mute", HidReports.CONSUMER_MUTE),
        volumeUp
    ), 64))
    root.addSpaced(context.buttonRow(listOf(
        context.pillButton(palette, "Back", palette.greyButton) { actions.consumer(HidReports.CONSUMER_BACK) },
        context.pillButton(palette, "Home", palette.greyButton) { actions.consumer(HidReports.CONSUMER_HOME) },
        context.pillButton(palette, "Menu", palette.greyButton) { actions.consumer(HidReports.CONSUMER_MENU) }
    )))
    val labels = context.label(
        "Previous · Play / Pause · Next · Rewind · Stop · Fast forward. " +
            "Giữ Volume −/+ để lặp tăng/giảm âm lượng trên máy đích.",
        color = palette.muted
    )
    root.addView(labels)
    return ScrollView(context).apply { isFillViewport = true; addView(root) } to hint
}

/** Numpad screen: HID keypad usages, + and Enter span two rows, 0 spans two columns. */
fun numpadScreen(context: Context, palette: Palette, actions: ScreenActions): View {
    val grid = GridLayout(context).apply {
        columnCount = 4
        rowCount = 5
    }
    fun key(text: String, code: Int, row: Int, column: Int, rowSpan: Int = 1, columnSpan: Int = 1) {
        val button = context.pillButton(palette, text, palette.accent, "Numpad $text") {
            actions.haptic(grid)
            actions.key(code)
        }
        button.textSize = 20f
        grid.addView(button, GridLayout.LayoutParams(
            GridLayout.spec(row, rowSpan, 1f), GridLayout.spec(column, columnSpan, 1f)
        ).apply {
            width = 0; height = 0
            setMargins(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
        })
    }
    key("NumLock", HidReports.Keypad.NUM_LOCK, 0, 0)
    key("/", HidReports.Keypad.DIVIDE, 0, 1)
    key("*", HidReports.Keypad.MULTIPLY, 0, 2)
    key("-", HidReports.Keypad.MINUS, 0, 3)
    key("7", HidReports.Keypad.digit(7), 1, 0)
    key("8", HidReports.Keypad.digit(8), 1, 1)
    key("9", HidReports.Keypad.digit(9), 1, 2)
    key("+", HidReports.Keypad.PLUS, 1, 3, rowSpan = 2)
    key("4", HidReports.Keypad.digit(4), 2, 0)
    key("5", HidReports.Keypad.digit(5), 2, 1)
    key("6", HidReports.Keypad.digit(6), 2, 2)
    key("1", HidReports.Keypad.digit(1), 3, 0)
    key("2", HidReports.Keypad.digit(2), 3, 1)
    key("3", HidReports.Keypad.digit(3), 3, 2)
    key("Enter", HidReports.Keypad.ENTER, 3, 3, rowSpan = 2)
    key("0", HidReports.Keypad.digit(0), 4, 0, columnSpan = 2)
    key(".", HidReports.Keypad.DOT, 4, 2)
    val root = context.column()
    root.addView(context.label(
        "Phím keypad gửi như bàn phím số vật lý; NumLock do máy đích quyết định trạng thái.",
        color = palette.muted
    ))
    root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
    return root
}

/** Presenter screen: slide keys plus a touchpad laser area (move + click). */
fun presenterScreen(
    context: Context, palette: Palette, actions: ScreenActions, laserPad: Touchpad
): View {
    val root = context.column()
    fun key(text: String, code: Int, description: String = text) =
        context.pillButton(palette, text, palette.accent, description) {
            actions.haptic(root)
            actions.key(code)
        }
    root.addSpaced(context.buttonRow(listOf(
        key("← Previous", 75, "Previous slide"),
        key("Next →", 78, "Next slide")
    ), 72))
    root.addSpaced(context.buttonRow(listOf(
        key("Start (F5)", 62, "Start presentation"),
        key("End (Esc)", 41, "End presentation")
    )))
    root.addSpaced(context.buttonRow(listOf(
        key("Black (B)", 5, "Black screen"),
        key("White (W)", 26, "White screen")
    )))
    root.addView(context.label(
        "Vùng dưới là touchpad laser: vuốt để di chuyển con trỏ, chạm để click. Màn hình giữ sáng khi trình chiếu.",
        color = palette.muted
    ))
    root.addView(laserPad, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = context.dp(6) })
    return root
}

/** One bonded-device row for the Bluetooth devices screen. */
class DeviceRow(val name: String, val address: String, val state: String, val isHost: Boolean)

fun deviceRowView(
    context: Context, palette: Palette, row: DeviceRow, onTap: () -> Unit
): View {
    val container = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = context.cardBackground(if (row.isHost) palette.selected else palette.surface)
        setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
        contentDescription = "${row.name}, ${row.state}"
        setOnClickListener { onTap() }
    }
    val texts = context.column()
    texts.addView(TextView(context).apply {
        text = row.name; textSize = 17f; setTextColor(palette.text)
    })
    texts.addView(TextView(context).apply {
        text = "${row.address} · ${row.state}"; textSize = 13f; setTextColor(palette.muted)
    })
    container.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
    container.addView(TextView(context).apply {
        text = if (row.isHost) "Connected" else "Connect"
        textSize = 14f
        setTextColor(palette.accent)
    })
    return container
}

fun sectionLabel(context: Context, palette: Palette, text: String) =
    TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(palette.muted)
        setPadding(context.dp(4), context.dp(16), context.dp(4), context.dp(6))
    }
