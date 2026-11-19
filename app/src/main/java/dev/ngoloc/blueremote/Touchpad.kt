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
    private var reversed = false
    private var remainderX = 0f
    private var remainderY = 0f
    init {
        val color = android.util.TypedValue()
        context.theme.resolveAttribute(com.google.android.material.R.attr.colorSurfaceContainer, color, true)
        setBackgroundColor(color.data)
        contentDescription = "Touchpad: chạm để click, hai ngón để cuộn"
    }

    /** Vertical centroid of the active pointers, optionally ignoring the one leaving the gesture. */
    private fun centerY(event: MotionEvent, skip: Int = -1): Float {
        var sum = 0.0
        var count = 0
        for (index in 0 until event.pointerCount) {
            if (index == skip) continue
            sum += event.getY(index); count++
        }
        return if (count == 0) event.y else (sum / count).toFloat()
    }

    /** Re-baseline so adding or lifting a finger never counts as scroll travel. */
    private fun rebase(event: MotionEvent, skip: Int = -1) {
        x = event.x
        y = centerY(event, skip)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.x; y = event.y; travel = 0f; multiTouch = false
                started = event.eventTime; scrollGesture.reset(); remainderX = 0f; remainderY = 0f
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                rebase(event)
                scrollGesture.reset()
                // Read once per gesture: one gesture never mixes directions.
                reversed = context.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("reverseScroll", false)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                multiTouch = true
                // The lifting pointer is still reported here, so exclude it from the new baseline.
                rebase(event, skip = event.actionIndex)
                scrollGesture.reset()
            }
            MotionEvent.ACTION_MOVE -> {
                val currentY = if (event.pointerCount > 1) centerY(event) else event.y
                val dx = event.x - x; val dy = currentY - y
                travel += abs(dx) + abs(dy)
                if (event.pointerCount > 1) {
                    val steps = scrollGesture.move(dy / resources.displayMetrics.density, reversed)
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
