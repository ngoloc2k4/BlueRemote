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
}
