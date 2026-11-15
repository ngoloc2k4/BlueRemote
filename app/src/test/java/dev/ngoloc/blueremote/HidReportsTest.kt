package dev.ngoloc.blueremote

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class HidReportsTest {
    @Test fun mouseUsesSignedRelativeAxesAndClampsOverflow() {
        assertArrayEquals(byteArrayOf(2, -127, 127, -1), HidReports.mouse(2, -300, 400, -1))
    }
    @Test fun keyboardEncodesCtrlAAndNeutralRelease() {
        assertArrayEquals(byteArrayOf(1, 0, 4, 0, 0, 0, 0, 0), HidReports.keyboard(4, 1))
        assertArrayEquals(ByteArray(8), HidReports.keyboard())
    }
}
