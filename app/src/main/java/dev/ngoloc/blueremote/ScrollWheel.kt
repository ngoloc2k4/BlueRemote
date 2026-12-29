package dev.ngoloc.blueremote

import android.content.Context
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView

/** Drag-only scroll strip: a drag scrolls, a tap is a no-op click. */
class ScrollWheel(context: Context, private val scroll: (Int) -> Unit) : AppCompatTextView(context) {
    var sensitivity = 1f
    private val gesture = ScrollGesture()
    private var lastY = 0f
    private var reversed = false
    init {
        // Thin strip inside the touchpad's right edge; chevron sits at the bottom.
        text = "⌄"
        gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        textSize = 20f
        setTextColor(0xFFBFE3F2.toInt())
        setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
        contentDescription = "Con lăn chuột: giữ rồi vuốt lên hoặc xuống để cuộn"
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        isFocusable = true
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastY = event.y; gesture.reset(); isPressed = true
                // Read once per gesture: one gesture never mixes directions.
                reversed = context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("reverseScroll", false)
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val steps = gesture.move((event.y - lastY) / resources.displayMetrics.density, reversed, sensitivity)
                if (steps != 0) scroll(steps)
                lastY = event.y
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false; gesture.reset(); parent.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false; gesture.reset(); parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
    override fun performClick(): Boolean = super.performClick()
}
