package dev.ngoloc.blueremote

import android.content.Context
import android.view.*
import kotlin.math.*

class Touchpad(context: Context, private val remote: () -> RemoteInput?) : View(context) {
    var sensitivity = 1f
    /** Off while the manual "hold to drag" switch owns the button, so the two never fight. */
    var doubleTapDrag = true
    private var x = 0f
    private var y = 0f
    private var travel = 0f
    private var multiTouch = false
    private var started = 0L
    private val scrollGesture = ScrollGesture()
    private val tapDrag = TapDrag(slopPx = 48f * resources.displayMetrics.density)
    private val multiTap = MultiFingerTap(slopPx = 32f * resources.displayMetrics.density)
    private var reversed = false
    private var remainderX = 0f
    private var remainderY = 0f
    init {
        // Dark-blue rounded pad matching the reference Mouse/Keyboard screen.
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFF0B4F6E.toInt())
            cornerRadius = 16f * resources.displayMetrics.density
        }
        contentDescription = "Touchpad: chạm để click, chạm hai lần rồi vuốt để kéo, chạm hai ngón click phải, vuốt hai ngón cuộn, chạm ba ngón click giữa"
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

    /** Ends any drag this view started; a manual hold from the settings switch is left alone. */
    private fun endDrag() {
        if (!tapDrag.dragging) return
        tapDrag.reset()
        remote()?.hold(false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.x; y = event.y; travel = 0f; multiTouch = false
                started = event.eventTime; scrollGesture.reset(); remainderX = 0f; remainderY = 0f
                multiTap.down(event.eventTime)
                // A second tap inside the window keeps the left button down for this whole gesture.
                if (doubleTapDrag && tapDrag.down(event.eventTime, event.x, event.y)) remote()?.hold(true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                multiTap.pointerDown(event.pointerCount)
                // A multi-finger gesture never drags.
                endDrag()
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
                    val steps = scrollGesture.move(dy / resources.displayMetrics.density, reversed, sensitivity)
                    multiTap.move(abs(dx) + abs(dy), steps)
                    if (steps != 0) remote()?.scroll(steps)
                } else if (!multiTouch) {
                        val scale = sensitivity / resources.displayMetrics.density
                        remainderX += dx * scale; remainderY += dy * scale
                        val mx = remainderX.toInt(); val my = remainderY.toInt()
                        remote()?.move(mx, my); remainderX -= mx; remainderY -= my
                } else {
                    // One finger left after a multi-touch gesture: its travel still cancels a tap.
                    multiTap.move(abs(dx) + abs(dy), 0)
                }
                x = event.x; y = currentY
            }
            MotionEvent.ACTION_UP -> {
                if (multiTouch) {
                    tapDrag.reset()
                    // A short, still two/three-finger touch clicks; a scroll never reaches here as a tap.
                    val mask = multiTap.up(event.eventTime)
                    if (mask != 0) remote()?.click(mask)
                }
                else {
                    val isTap = travel < ViewConfiguration.get(context).scaledTouchSlop &&
                        event.eventTime - started < 300
                    val wasDragging = tapDrag.dragging
                    tapDrag.up(isTap, event.eventTime, event.x, event.y)
                    // A drag drops the held button here; only a plain single tap clicks.
                    if (wasDragging) remote()?.hold(false) else if (isTap) performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> { multiTap.reset(); endDrag(); remote()?.release() }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); remote()?.click(); return true }
}
