package dev.ngoloc.blueremote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.*
import kotlin.math.*

class Touchpad(context: Context, private val remote: () -> RemoteInput?) : View(context) {
    var sensitivity = 1f
    var scrollSensitivity = 1f
    /** Off while the manual "hold to drag" switch owns the button, so the two never fight. */
    var doubleTapDrag = true
    /** "Touch pad mouse clicks": tap / multi-finger taps click only when on. */
    var clicksEnabled = true
    /** Pen drawing: one finger down holds the left button until it lifts. */
    var penMode = false
    var momentumEnabled = true
    var haptics = true
    /** False while disconnected: touches then kick an immediate reconnect. */
    var inputEnabled = true
    var onDisconnectedTouch: (() -> Unit)? = null
    private var x = 0f
    private var y = 0f
    private var travel = 0f
    private var multiTouch = false
    private var started = 0L
    private var penHolding = false
    private val scrollGesture = ScrollGesture()
    private val tapDrag = TapDrag(slopPx = 48f * resources.displayMetrics.density)
    private val multiTap = MultiFingerTap(slopPx = 32f * resources.displayMetrics.density)
    private var reversed = false
    private var remainderX = 0f
    private var remainderY = 0f
    private val handler = Handler(Looper.getMainLooper())
    private var scrollSteps = 0
    private var scrollStartedAt = 0L
    private var momentum: ScrollMomentum? = null
    private val momentumTick = object : Runnable {
        override fun run() {
            val fling = momentum ?: return
            val steps = fling.tick(16)
            if (steps != 0) remote()?.scroll(steps)
            if (fling.active) handler.postDelayed(this, 16) else momentum = null
        }
    }

    init {
        setPadColor(0xFF0B4F6E.toInt(), 0)
        contentDescription = "Touchpad: chạm để click, chạm hai lần rồi vuốt để kéo, chạm hai ngón click phải, vuốt hai ngón cuộn, chạm ba ngón click giữa"
    }

    fun setPadColor(color: Int, borderColor: Int) {
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = 16f * resources.displayMetrics.density
            if (borderColor != 0) setStroke((2 * resources.displayMetrics.density).toInt(), borderColor)
        }
    }

    fun stopMomentum() {
        momentum = null
        handler.removeCallbacks(momentumTick)
    }

    override fun onDetachedFromWindow() {
        stopMomentum()
        super.onDetachedFromWindow()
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
        if (penHolding) {
            penHolding = false
            remote()?.hold(false)
        }
        if (!tapDrag.dragging) return
        tapDrag.reset()
        remote()?.hold(false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (!inputEnabled) {
            // Touching/moving the pad while disconnected reloads the connection.
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onDisconnectedTouch?.invoke()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stopMomentum()
                x = event.x; y = event.y; travel = 0f; multiTouch = false
                started = event.eventTime; scrollGesture.reset(); remainderX = 0f; remainderY = 0f
                scrollSteps = 0; scrollStartedAt = event.eventTime
                multiTap.down(event.eventTime)
                if (penMode) {
                    penHolding = true
                    remote()?.hold(true)
                } else if (doubleTapDrag && tapDrag.down(event.eventTime, event.x, event.y)) {
                    // A second tap inside the window keeps the left button down for this gesture.
                    remote()?.hold(true)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                multiTap.pointerDown(event.pointerCount)
                // A multi-finger gesture never drags or draws.
                endDrag()
                rebase(event)
                scrollGesture.reset()
                scrollSteps = 0; scrollStartedAt = event.eventTime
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
                    val steps = scrollGesture.move(dy / resources.displayMetrics.density, reversed, scrollSensitivity)
                    multiTap.move(abs(dx) + abs(dy), steps)
                    if (steps != 0) {
                        remote()?.scroll(steps)
                        scrollSteps += steps
                    }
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
                    if (mask != 0 && clicksEnabled) {
                        haptic(haptics)
                        remote()?.click(mask)
                    } else if (mask == 0) startMomentum(event.eventTime)
                }
                else {
                    val isTap = travel < ViewConfiguration.get(context).scaledTouchSlop &&
                        event.eventTime - started < 300
                    val wasDragging = tapDrag.dragging
                    tapDrag.up(isTap, event.eventTime, event.x, event.y)
                    when {
                        // Pen stroke ends by lifting; the held button was the drawing itself.
                        penHolding -> endDrag()
                        // A drag drops the held button here; only a plain single tap clicks.
                        wasDragging -> remote()?.hold(false)
                        isTap && clicksEnabled -> performClick()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { multiTap.reset(); endDrag(); remote()?.release() }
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

    override fun performClick(): Boolean {
        super.performClick()
        haptic(haptics)
        remote()?.click()
        return true
    }
}
