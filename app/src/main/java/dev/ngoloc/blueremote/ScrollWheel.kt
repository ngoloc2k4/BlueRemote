package dev.ngoloc.blueremote

import android.content.Context
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView

class ScrollWheel(context: Context, private val scroll: (Int) -> Unit) : AppCompatTextView(context) {
    private val gesture = ScrollGesture()
    private var lastY = 0f
    init {
        text = "▲\nCon lăn\n▼"
        gravity = android.view.Gravity.CENTER
        textSize = 16f
        contentDescription = "Con lăn chuột: giữ rồi vuốt lên hoặc xuống để cuộn"
        val color = android.util.TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorSurfaceContainer, color, true)
        setBackgroundColor(color.data)
        isFocusable = true
        setOnClickListener { scroll(1) }
        setOnLongClickListener { scroll(-1); true }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastY = event.y; gesture.reset(); isPressed = true
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val reverse = context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("reverseScroll", false)
                val steps = gesture.move((event.y - lastY) / resources.displayMetrics.density, reverse)
                if (steps != 0) scroll(steps)
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isPressed = false; gesture.reset(); parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}
