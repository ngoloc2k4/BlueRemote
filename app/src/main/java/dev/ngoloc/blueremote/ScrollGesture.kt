package dev.ngoloc.blueremote

/** Keep fractional wheel travel until a complete detent is available. */
class ScrollGesture {
    private var remainder = 0f
    fun reset() { remainder = 0f }
    fun move(deltaDp: Float, reversed: Boolean, sensitivity: Float = 1f): Int {
        remainder += deltaDp * sensitivity * (if (reversed) 1 else -1) / 16f
        val steps = remainder.toInt()
        remainder -= steps
        return steps
    }
}
