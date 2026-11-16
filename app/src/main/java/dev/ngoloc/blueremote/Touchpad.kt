package dev.ngoloc.blueremote

import android.content.Context
import android.view.*
import kotlin.math.*

class Touchpad(context: Context, private val remote: () -> RemoteInput?) : View(context) {
    var sensitivity = 1f
    private var x = 0f
    private var y = 0f
    private var travel = 0f
    private var multiTouch = false
    private var started = 0L
    private val scrollGesture = ScrollGesture()
    private fun centerY(event: MotionEvent): Float = (0 until event.pointerCount).sumOf { event.getY(it).toDouble() }.toFloat() / event.pointerCount
    private var remainderX = 0f
    private var remainderY = 0f
    init {
        val color = android.util.TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorSurfaceContainer, color, true)
        setBackgroundColor(color.data)
        contentDescription = "Touchpad: chạm để click, hai ngón để cuộn"
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.x; y = event.y; travel = 0f; multiTouch = false
                started = event.eventTime; scrollGesture.reset(); remainderX = 0f; remainderY = 0f
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                multiTouch = true
                val index = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0) 1 else 0
                x = event.getX(index); y = event.getY(index)
                if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) y = centerY(event)
                scrollGesture.reset()
            }
            MotionEvent.ACTION_MOVE -> {
                val currentY = if (event.pointerCount > 1) centerY(event) else event.y
                val dx = event.x - x; val dy = currentY - y
                travel += abs(dx) + abs(dy)
                if (event.pointerCount > 1) {
                    val reverse = context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("reverseScroll", false)
                    val steps = scrollGesture.move(dy / resources.displayMetrics.density, reverse)
                    if (steps != 0) remote()?.scroll(steps)
                } else if (!multiTouch) {
                        val scale = sensitivity / resources.displayMetrics.density
                        remainderX += dx * scale; remainderY += dy * scale
                        val mx = remainderX.toInt(); val my = remainderY.toInt()
                        remote()?.move(mx, my); remainderX -= mx; remainderY -= my
                }
                x = event.x; y = currentY
            }
            MotionEvent.ACTION_UP -> if (!multiTouch && travel < ViewConfiguration.get(context).scaledTouchSlop && event.eventTime - started < 300) performClick()
            MotionEvent.ACTION_CANCEL -> remote()?.release()
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); remote()?.click(); return true }
}
