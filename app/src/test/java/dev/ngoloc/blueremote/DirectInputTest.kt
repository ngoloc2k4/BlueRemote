package dev.ngoloc.blueremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectInputTest {
    @Test fun appendIsSuffixOnly() {
        assertEquals(DirectDiff.Edit(0, "c"), DirectDiff.between("ab", "abc"))
    }
    @Test fun deletionIsBackspacesOnly() {
        assertEquals(DirectDiff.Edit(2, ""), DirectDiff.between("abc", "a"))
    }
    @Test fun autocorrectRewriteDiffsFromCommonPrefix() {
        // Gboard rewrites "teh" -> "the": host must backspace 2, then type "he".
        assertEquals(DirectDiff.Edit(2, "he"), DirectDiff.between("teh", "the"))
    }
    @Test fun identicalIsEmpty() {
        assertTrue(DirectDiff.between("same", "same").isEmpty)
    }
    @Test fun directFlushesEverythingImmediatelyRaw() {
        // Plain Bluetooth keyboard: no Telex word-boundary waiting, the
        // host's own input engine composes. Partial words go out as typed.
        assertEquals("tieengs", DirectDiff.flushable("tieengs"))
        assertEquals("tiếng việt", DirectDiff.flushable("tiếng việt"))
        assertEquals("", DirectDiff.flushable(""))
    }
    @Test fun modeLabelsMatchReferencePill() {
        assertEquals("Direct", MainInputMode.DIRECT.label)
        assertEquals("Compose", MainInputMode.COMPOSE.label)
    }
}
