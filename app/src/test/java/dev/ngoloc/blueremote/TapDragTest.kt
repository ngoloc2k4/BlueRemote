package dev.ngoloc.blueremote

import org.junit.Assert.*
import org.junit.Test

class TapDragTest {
    private fun tap(g: TapDrag, time: Long, x: Float = 100f, y: Float = 100f) {
        assertFalse(g.down(time, x, y))
        assertTrue(g.up(true, time + 40, x, y))
    }

    @Test fun secondTapInsideWindowStartsDrag() {
        val g = TapDrag()
        tap(g, 1000)
        assertTrue(g.down(1100, 100f, 100f))
        assertTrue(g.dragging)
        assertFalse("a drag never reports a tap", g.up(false, 1500, 400f, 100f))
        assertFalse(g.dragging)
    }

    @Test fun slowSecondTapIsAnIndependentTap() {
        val g = TapDrag()
        tap(g, 1000)
        assertFalse(g.down(1400, 100f, 100f))
        assertFalse(g.dragging)
    }

    @Test fun distantSecondTapDoesNotDrag() {
        val g = TapDrag(doubleTapMs = 300L, slopPx = 48f)
        tap(g, 1000, x = 100f)
        assertFalse(g.down(1100, 100f + 60f, 100f))
    }

    @Test fun dragConsumesTheSecondTapSoAThirdPressDoesNotDrag() {
        val g = TapDrag()
        tap(g, 1000)
        g.down(1100, 100f, 100f)
        g.up(false, 1500, 300f, 100f)
        assertFalse(g.down(1600, 300f, 100f))
    }

    @Test fun resetDropsPendingTapAndDrag() {
        val g = TapDrag()
        tap(g, 1000)
        g.down(1100, 100f, 100f)
        g.reset()
        assertFalse(g.dragging)
        assertFalse(g.down(1150, 100f, 100f))
    }
}
