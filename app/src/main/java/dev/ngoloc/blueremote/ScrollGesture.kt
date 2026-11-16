package dev.ngoloc.blueremote

/** Keep fractional wheel travel until a complete detent is available. */
class ScrollGesture {
    private var remainder = 0f
    fun reset() { remainder = 0f }
    fun move(deltaDp: Float, reversed: Boolean): Int {
        remainder += deltaDp * (if (reversed) 1 else -1) / 16f
        val steps = remainder.toInt()
        remainder -= steps
        return steps
    }
}
