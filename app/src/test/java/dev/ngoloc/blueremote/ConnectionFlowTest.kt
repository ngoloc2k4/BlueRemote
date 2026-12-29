package dev.ngoloc.blueremote

import org.junit.Assert.*
import org.junit.Test

class ConnectionFlowTest {
    @Test fun deviceClassificationByMajorClass() {
        // Likely hosts: phone, computer, unknown/other.
        assertTrue(DeviceClassifier.possible(DeviceClassifier.MAJOR_PHONE))
        assertTrue(DeviceClassifier.possible(DeviceClassifier.MAJOR_COMPUTER))
        assertTrue(DeviceClassifier.possible(DeviceClassifier.MAJOR_UNCATEGORIZED))
        assertTrue(DeviceClassifier.possible(DeviceClassifier.MAJOR_MISC))
        // Peripherals: audio, input, wearable, toy, health.
        assertFalse(DeviceClassifier.possible(DeviceClassifier.MAJOR_AUDIO_VIDEO))
        assertFalse(DeviceClassifier.possible(DeviceClassifier.MAJOR_PERIPHERAL))
        assertFalse(DeviceClassifier.possible(DeviceClassifier.MAJOR_WEARABLE))
        assertFalse(DeviceClassifier.possible(DeviceClassifier.MAJOR_HEALTH))
        assertEquals(
            "Connection should be possible",
            DeviceClassifier.statusLabel(DeviceClassifier.MAJOR_PHONE)
        )
        assertEquals(
            "Probably not supported",
            DeviceClassifier.statusLabel(DeviceClassifier.MAJOR_AUDIO_VIDEO)
        )
        assertEquals(DeviceKind.PHONE, DeviceClassifier.kind(DeviceClassifier.MAJOR_PHONE))
        assertEquals(DeviceKind.COMPUTER, DeviceClassifier.kind(DeviceClassifier.MAJOR_COMPUTER))
        assertEquals(DeviceKind.AUDIO, DeviceClassifier.kind(DeviceClassifier.MAJOR_AUDIO_VIDEO))
        assertEquals(DeviceKind.PERIPHERAL, DeviceClassifier.kind(DeviceClassifier.MAJOR_PERIPHERAL))
        assertEquals(DeviceKind.UNKNOWN, DeviceClassifier.kind(DeviceClassifier.MAJOR_UNCATEGORIZED))
    }

    @Test fun reconnectBackoffIsBounded() {
        // Immediate first attempt, then growing delays, hard cap.
        assertEquals(0L, ReconnectPolicy.delayFor(0))
        val delays = (0 until ReconnectPolicy.maxAttempts).map { ReconnectPolicy.delayFor(it)!! }
        assertEquals(delays.sorted(), delays)
        assertTrue(delays.sum() in 30_000..90_000)
        assertNull(ReconnectPolicy.delayFor(ReconnectPolicy.maxAttempts))
        assertNull(ReconnectPolicy.delayFor(-1))
    }

    @Test fun macEntryKeypad() {
        val entry = MacEntry()
        assertFalse(entry.complete)
        assertNull(entry.address())
        "a1b2c3d4e5f6".forEach { entry.add(it) }
        assertTrue(entry.complete)
        assertEquals("A1:B2:C3:D4:E5:F6", entry.address())
        // Extra digits and non-hex are ignored.
        entry.add('9')
        assertEquals("A1:B2:C3:D4:E5:F6", entry.address())
        entry.back()
        assertFalse(entry.complete)
        assertEquals("A1:B2:C3:D4:E5:F", entry.formatted())
        entry.clear()
        assertEquals("", entry.digits)
        entry.add('G')
        assertEquals("", entry.digits)
    }

    @Test fun notificationWording() {
        assertEquals("ipos a2 connected", NotificationText.title("ipos a2", "connected"))
        assertEquals("ipos a2 connecting", NotificationText.title("ipos a2", "connecting"))
        assertEquals("ipos a2 disconnected", NotificationText.title("ipos a2", "disconnected"))
        assertEquals("BlueRemote", NotificationText.title(null, "disconnected"))
        assertEquals("Click here to control the device.", NotificationText.TEXT)
        assertEquals(listOf("Disconnect", "Close app"), NotificationText.actions("connected"))
        assertEquals(listOf("Disconnect", "Close app"), NotificationText.actions("connecting"))
        assertEquals(listOf("Close app"), NotificationText.actions("disconnected"))
    }
}
