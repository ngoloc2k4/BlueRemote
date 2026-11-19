package dev.ngoloc.blueremote

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollGestureTest {
    @Test fun smallMovesAccumulateWithoutLosingDetents() {
        val gesture = ScrollGesture()
        assertEquals(0, gesture.move(7f, false))
        assertEquals(0, gesture.move(7f, false))
        assertEquals(-1, gesture.move(2f, false))
        assertEquals(1, gesture.move(-16f, false))
    }
    @Test fun reverseChangesDirectionAndNewGestureClearsRemainder() {
        val gesture = ScrollGesture()
        assertEquals(2, gesture.move(32f, true))
        gesture.move(15f, false)
        gesture.reset()
        assertEquals(0, gesture.move(1f, false))
    }
    @Test fun partialDetentsCarryOverUntilComplete() {
        val gesture = ScrollGesture()
        assertEquals(0, gesture.move(-8f, false))
        assertEquals(1, gesture.move(-8f, false))
    }
    @Test fun reversedDragScrollsOppositeToNaturalDirection() {
        val natural = ScrollGesture()
        val reversed = ScrollGesture()
        assertEquals(-1, natural.move(16f, false))
        assertEquals(1, reversed.move(16f, true))
    }
    @Test fun sensitivityScalesWheelTravel() {
        assertEquals(-2, ScrollGesture().move(16f, false, 2f))
        val slow = ScrollGesture()
        repeat(3) { assertEquals(0, slow.move(16f, false, 0.25f)) }
        assertEquals(-1, slow.move(16f, false, 0.25f))
    }
    @Test fun zeroSensitivityNeverScrolls() {
        val gesture = ScrollGesture()
        repeat(10) { assertEquals(0, gesture.move(64f, false, 0f)) }
    }
}
