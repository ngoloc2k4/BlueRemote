package dev.ngoloc.blueremote

import kotlin.math.abs

/**
 * Decides when a second tap inside the double-tap window turns a touch into a drag.
 * Keeping the timing here lets the gesture be tested without a MotionEvent stream.
 */
class TapDrag(private val doubleTapMs: Long = 300L, private val slopPx: Float = 48f) {
    private var lastUp = 0L
    private var lastX = 0f
    private var lastY = 0f
    var dragging = false
        private set

    /** True when this press continues a recent tap, so the caller should hold the button down. */
    fun down(time: Long, x: Float, y: Float): Boolean {
        dragging = lastUp != 0L && time - lastUp <= doubleTapMs &&
            abs(x - lastX) <= slopPx && abs(y - lastY) <= slopPx
        if (dragging) lastUp = 0L
        return dragging
    }

    /** Records a finished gesture. Returns true only when it counted as a plain tap. */
    fun up(isTap: Boolean, time: Long, x: Float, y: Float): Boolean {
        if (dragging) { dragging = false; lastUp = 0L; return false }
        if (!isTap) { lastUp = 0L; return false }
        lastUp = time; lastX = x; lastY = y
        return true
    }

    fun reset() { dragging = false; lastUp = 0L }
}
