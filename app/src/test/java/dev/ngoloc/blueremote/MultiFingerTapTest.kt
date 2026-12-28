package dev.ngoloc.blueremote

import org.junit.Assert.assertEquals
import org.junit.Test

class MultiFingerTapTest {
    private fun tap(fingers: Int, durationMs: Long = 150L, travelPx: Float = 4f, scrollSteps: Int = 0): Int {
        val gesture = MultiFingerTap(slopPx = 96f)
        gesture.down(1_000L)
        for (count in 2..fingers) gesture.pointerDown(count)
        gesture.move(travelPx, scrollSteps)
        return gesture.up(1_000L + durationMs)
    }

    @Test fun twoFingerTapIsRightClick() = assertEquals(2, tap(2))

    @Test fun threeFingerTapIsMiddleClick() = assertEquals(4, tap(3))

    @Test fun singleFingerIsNotMultiTap() = assertEquals(0, tap(1))

    @Test fun fourFingersDoNotClick() = assertEquals(0, tap(4))

    @Test fun emittedScrollCancelsClick() = assertEquals(0, tap(2, scrollSteps = -1))

    @Test fun excessTravelCancelsClick() = assertEquals(0, tap(2, travelPx = 200f))

    @Test fun slowTouchCancelsClick() = assertEquals(0, tap(3, durationMs = 600L))

    @Test fun resetDropsPendingTap() {
        val gesture = MultiFingerTap()
        gesture.down(1_000L)
        gesture.pointerDown(2)
        gesture.reset()
        assertEquals(0, gesture.up(1_100L))
    }
}
