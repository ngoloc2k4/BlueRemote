package dev.ngoloc.blueremote

/**
 * Decides when a short, still multi-finger touch counts as a click instead of a scroll:
 * two fingers = right click (mask 2), three fingers = middle click (mask 4).
 * Any emitted scroll detent, excess travel, a slow touch, or a fourth finger cancels it.
 * Keeping the decision here lets the gesture be tested without a MotionEvent stream.
 */
class MultiFingerTap(private val maxDurationMs: Long = 350L, private val slopPx: Float = 96f) {
    private var started = 0L
    private var maxPointers = 0
    private var travel = 0f
    private var scrolled = false

    fun down(time: Long) {
        started = time; maxPointers = 1; travel = 0f; scrolled = false
    }

    fun pointerDown(pointerCount: Int) {
        if (pointerCount > maxPointers) maxPointers = pointerCount
    }

    fun move(travelDeltaPx: Float, scrollSteps: Int) {
        travel += travelDeltaPx
        if (scrollSteps != 0) scrolled = true
    }

    /** Button mask to click on release, or 0 when the gesture was not a multi-finger tap. */
    fun up(time: Long): Int {
        val mask = when {
            scrolled || travel > slopPx || time - started > maxDurationMs -> 0
            maxPointers == 2 -> 2
            maxPointers == 3 -> 4
            else -> 0
        }
        reset()
        return mask
    }

    fun reset() { started = 0L; maxPointers = 0; travel = 0f; scrolled = false }
}
