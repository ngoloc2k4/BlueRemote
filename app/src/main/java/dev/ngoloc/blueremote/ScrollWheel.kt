package dev.ngoloc.blueremote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.abs

/** Drag-only scroll strip: a drag scrolls, a tap is a no-op click. */
class ScrollWheel(context: Context, private val scroll: (Int) -> Unit) : AppCompatTextView(context) {
    var sensitivity = 1f
    var momentumEnabled = true
    /** Bottom scroll bar drags horizontally instead of vertically. */
    var horizontal = false
    private val gesture = ScrollGesture()
    private var lastX = 0f
    private var lastY = 0f
    private var reversed = false
    private val handler = Handler(Looper.getMainLooper())
    private var scrollSteps = 0
    private var scrollStartedAt = 0L
    private var momentum: ScrollMomentum? = null
    private val momentumTick = object : Runnable {
        override fun run() {
            val fling = momentum ?: return
            val steps = fling.tick(16)
            if (steps != 0) scroll(steps)
            if (fling.active) handler.postDelayed(this, 16) else momentum = null
        }
    }

    init {
        // Thin strip inside the touchpad's edge; chevron sits at the far end.
        text = "⌄"
        gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        textSize = 20f
        setTextColor(0xFFBFE3F2.toInt())
        setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
        contentDescription = "Con lăn chuột: giữ rồi vuốt lên hoặc xuống để cuộn"
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        isFocusable = true
    }

    fun setBarHorizontal(value: Boolean) {
        horizontal = value
        text = if (value) "›" else "⌄"
        gravity = if (value) android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
            else android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        val pad = (8 * resources.displayMetrics.density).toInt()
        setPadding(0, 0, if (value) pad else 0, if (value) 0 else pad)
        contentDescription = if (value) "Con lăn chuột: giữ rồi vuốt trái hoặc phải để cuộn"
            else "Con lăn chuột: giữ rồi vuốt lên hoặc xuống để cuộn"
    }

    fun stopMomentum() {
        momentum = null
        handler.removeCallbacks(momentumTick)
    }

    override fun onDetachedFromWindow() {
        stopMomentum()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stopMomentum()
                lastX = event.x; lastY = event.y; gesture.reset(); isPressed = true
                scrollSteps = 0; scrollStartedAt = event.eventTime
                // Read once per gesture: one gesture never mixes directions.
                reversed = context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("reverseScroll", false)
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val delta = if (horizontal) event.x - lastX else event.y - lastY
                val steps = gesture.move(delta / resources.displayMetrics.density, reversed, sensitivity)
                if (steps != 0) {
                    scroll(steps)
                    scrollSteps += steps
                }
                lastX = event.x; lastY = event.y
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false; gesture.reset(); parent.requestDisallowInterceptTouchEvent(false)
                startMomentum(event.eventTime)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false; gesture.reset(); parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun startMomentum(upTime: Long) {
        if (!momentumEnabled || scrollSteps == 0) return
        val seconds = (upTime - scrollStartedAt).coerceAtLeast(50) / 1000f
        val velocity = scrollSteps / seconds
        if (abs(velocity) < 8f) return
        momentum = ScrollMomentum(velocity)
        handler.postDelayed(momentumTick, 16)
    }

    override fun performClick(): Boolean = super.performClick()
}
