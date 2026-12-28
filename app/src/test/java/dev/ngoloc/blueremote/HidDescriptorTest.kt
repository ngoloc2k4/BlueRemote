package dev.ngoloc.blueremote

import org.junit.Assert.*
import org.junit.Test

class HidDescriptorTest {
    @Test fun bluetoothBootReportsUseMandatoryIdsAndPayloadSizes() {
        assertEquals(1, HidReports.wireId(HidReports.Profile.KEYBOARD, HidReports.ID_KEYBOARD, true))
        assertEquals(2, HidReports.wireId(HidReports.Profile.MOUSE, HidReports.ID_MOUSE, true))
        assertEquals(1, HidReports.wireId(HidReports.Profile.COMBINED, HidReports.ID_KEYBOARD, true))
        assertEquals(2, HidReports.wireId(HidReports.Profile.COMBINED, HidReports.ID_MOUSE, true))
        assertNull(HidReports.wireId(HidReports.Profile.MOUSE, HidReports.ID_KEYBOARD, true))
        assertNull(HidReports.wireId(HidReports.Profile.KEYBOARD, HidReports.ID_MOUSE, true))
        // Consumer keys have no boot-protocol form; boot IDs stay keyboard 1, mouse 2.
        assertNull(HidReports.wireId(HidReports.Profile.COMBINED, HidReports.ID_CONSUMER, true))
        assertEquals(3, HidReports.payload(HidReports.ID_MOUSE, HidReports.mouse(0), true).size)
        assertEquals(8, HidReports.payload(HidReports.ID_KEYBOARD, HidReports.keyboard(), true).size)
    }
    @Test fun getReportHonorsBufferIncludingReportId() {
        val data = HidReports.keyboard()
        assertEquals(8, HidReports.reply(data, 1, 0).size)
        assertEquals(3, HidReports.reply(data, 1, 4).size)
        assertEquals(4, HidReports.reply(data, 0, 4).size)
        assertEquals(0, HidReports.reply(data, 2, 1).size)
        assertEquals(8, HidReports.reply(data, 0, 100).size)
    }
    // Decode HID short items independently of the encoder to verify report wire lengths.
    private fun inputBits(bytes: ByteArray): Map<Int, Int> {
        val totals = mutableMapOf<Int, Int>()
        var offset = 0; var size = 0; var count = 0; var id = 0; var depth = 0
        while (offset < bytes.size) {
            val prefix = bytes[offset++].toInt() and 255
            val length = when (prefix and 3) { 3 -> 4; else -> prefix and 3 }
            assertTrue(offset + length <= bytes.size)
            var value = 0
            repeat(length) { value = value or ((bytes[offset++].toInt() and 255) shl (8 * it)) }
            when (prefix and 252) {
                0x74 -> size = value
                0x94 -> count = value
                0x84 -> id = value
                0x80 -> totals[id] = (totals[id] ?: 0) + size * count
                0xA0 -> depth++
                0xC0 -> depth--
            }
            assertTrue(depth >= 0)
        }
        assertEquals(0, depth)
        return totals
    }
    @Test fun combinedHasKeyboardMouseAndConsumerReports() {
        // Keyboard 64 bits, mouse 32 bits, consumer one 16-bit usage.
        assertEquals(mapOf(1 to 64, 2 to 32, 3 to 16), inputBits(HidReports.descriptor(HidReports.Profile.COMBINED)))
        assertEquals(0xC0.toByte(), HidReports.Profile.COMBINED.subclass)
        assertEquals(3, HidReports.wireId(HidReports.Profile.COMBINED, HidReports.ID_CONSUMER))
        assertNull(HidReports.wireId(HidReports.Profile.COMBINED, 4))
    }
    @Test fun consumerUsagesAreMenuHomeBack() {
        // HID Usage Tables, consumer page: Menu, AC Home, AC Back.
        assertEquals(0x0040, HidReports.CONSUMER_MENU)
        assertEquals(0x0223, HidReports.CONSUMER_HOME)
        assertEquals(0x0224, HidReports.CONSUMER_BACK)
        assertArrayEquals(byteArrayOf(0x24, 0x02), HidReports.consumer(HidReports.CONSUMER_BACK))
        assertArrayEquals(byteArrayOf(0, 0), HidReports.consumer())
    }
    @Test fun standaloneProfilesUseUnnumberedReports() {
        assertEquals(mapOf(0 to 64), inputBits(HidReports.descriptor(HidReports.Profile.KEYBOARD)))
        assertEquals(mapOf(0 to 32), inputBits(HidReports.descriptor(HidReports.Profile.MOUSE)))
        assertEquals(0, HidReports.wireId(HidReports.Profile.KEYBOARD, HidReports.ID_KEYBOARD))
        assertNull(HidReports.wireId(HidReports.Profile.KEYBOARD, HidReports.ID_MOUSE))
        assertEquals(0, HidReports.wireId(HidReports.Profile.MOUSE, HidReports.ID_MOUSE))
        assertNull(HidReports.wireId(HidReports.Profile.MOUSE, HidReports.ID_KEYBOARD))
        // Compatibility profiles carry no consumer report; Back/Home/Menu are combined-only.
        assertNull(HidReports.wireId(HidReports.Profile.KEYBOARD, HidReports.ID_CONSUMER))
        assertNull(HidReports.wireId(HidReports.Profile.MOUSE, HidReports.ID_CONSUMER))
    }
}
