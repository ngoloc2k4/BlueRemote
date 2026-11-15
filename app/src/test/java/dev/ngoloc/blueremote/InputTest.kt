package dev.ngoloc.blueremote

import org.junit.Assert.*
import org.junit.Test

class InputTest {
    @Test fun absoluteCoordinatesAreClampedAndLittleEndian() {
        assertArrayEquals(byteArrayOf(1, 0, 0, -1, 127), HidReports.absolute(1, -10, 40000))
    }
    @Test fun repeatedKeysHaveSeparateReleaseTicks() {
        val queue = KeyQueue()
        queue.add(TextEncoder.encode("aa", false))
        assertArrayEquals(HidReports.keyboard(4), queue.next())
        assertArrayEquals(HidReports.keyboard(), queue.next())
        assertArrayEquals(HidReports.keyboard(4), queue.next())
        queue.clear()
        assertNull(queue.next())
    }
    @Test fun punctuationAndNewlinesUseUsLayout() {
        assertEquals(listOf(KeyStroke(4, 2), KeyStroke(30, 2), KeyStroke(40), KeyStroke(49)), TextEncoder.encode("A!\n\\", false))
    }
    @Test fun vietnameseToneIsAppliedAfterSyllable() {
        assertEquals("Tieengs Vieetj: Ddawng, dduwowngf!", TextEncoder.toTelex("Tiếng Việt: Đăng, đường!"))
        assertEquals(TextEncoder.toTelex("ế"), TextEncoder.toTelex("e\u0302\u0301"))
    }
    @Test fun unsupportedTextIsRejectedBeforeSendingAnyKeys() {
        assertThrows(IllegalArgumentException::class.java) { TextEncoder.encode("hello 😀", false) }
    }
}
