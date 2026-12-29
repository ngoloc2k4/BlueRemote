package dev.ngoloc.blueremote

import org.junit.Assert.*
import org.junit.Test

class InputTest {
    @Test fun queueTracksProgressUntilFinalRelease() {
        val queue = KeyQueue()
        queue.add(TextEncoder.encode("ab", false))
        assertEquals(4, queue.remainingReports)
        queue.next()
        assertEquals(3, queue.remainingReports)
        queue.next()
        assertEquals(2, queue.remainingReports)
        queue.next()
        assertTrue(queue.busy)
        assertEquals(1, queue.remainingReports)
        queue.next()
        assertFalse(queue.busy)
        assertEquals(0, queue.remainingReports)
    }
    @Test fun malformedCombiningMarksFailWithControlledError() {
        for (text in listOf("\u0302", "\u0301a", "b\u0302", "a\u0308")) {
            assertThrows(IllegalArgumentException::class.java) { TextEncoder.toTelex(text) }
        }
        assertEquals("aas", TextEncoder.toTelex("a\u0302\u0301"))
        assertEquals("aaj", TextEncoder.toTelex("ậ"))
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
    @Test fun directLenientDecomposesVietnameseLayoutCharsToTelexKeys() {
        // Vietnamese Gboard layout in Direct: composed chars become Telex
        // keystrokes for the host engine instead of a per-char error.
        assertEquals(TextEncoder.encode("cos khoong", false), TextEncoder.encodeLenient("có không"))
        assertEquals(TextEncoder.encode("dduwowjc", false), TextEncoder.encodeLenient("được"))
        assertEquals(TextEncoder.encode("hello ", false), TextEncoder.encodeLenient("hello 😀"))
    }
    @Test fun unsupportedTextIsRejectedBeforeSendingAnyKeys() {
        assertThrows(IllegalArgumentException::class.java) { TextEncoder.encode("hello 😀", false) }
    }
}
