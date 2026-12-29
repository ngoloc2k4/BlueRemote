package dev.ngoloc.blueremote

/**
 * Pure connection-flow logic (no Android types) so it is unit-testable:
 * device-class classification, auto-reconnect backoff, hidden-device MAC
 * entry and the session-notification wording.
 */

/** How a bonded/found device is presented in the connection list. */
enum class DeviceKind { PHONE, COMPUTER, UNKNOWN, AUDIO, PERIPHERAL }

/**
 * Classification by Bluetooth major device class (BluetoothClass.Device.Major
 * values). Hosts we can plausibly control (phone, computer, unknown/other)
 * are "Connection should be possible"; audio/input peripherals, wearables,
 * toys and health devices are "Probably not supported". The label is
 * advisory: tapping a pink device still attempts the connection.
 */
object DeviceClassifier {
    // BluetoothClass.Device.Major constants.
    const val MAJOR_MISC = 0
    const val MAJOR_COMPUTER = 256
    const val MAJOR_PHONE = 512
    const val MAJOR_NETWORKING = 768
    const val MAJOR_AUDIO_VIDEO = 1024
    const val MAJOR_PERIPHERAL = 1280
    const val MAJOR_IMAGING = 1536
    const val MAJOR_WEARABLE = 1792
    const val MAJOR_TOY = 2048
    const val MAJOR_HEALTH = 2304
    const val MAJOR_UNCATEGORIZED = 7936

    fun kind(majorClass: Int): DeviceKind = when (majorClass) {
        MAJOR_PHONE -> DeviceKind.PHONE
        MAJOR_COMPUTER -> DeviceKind.COMPUTER
        MAJOR_AUDIO_VIDEO -> DeviceKind.AUDIO
        MAJOR_PERIPHERAL, MAJOR_WEARABLE, MAJOR_TOY, MAJOR_HEALTH -> DeviceKind.PERIPHERAL
        else -> DeviceKind.UNKNOWN
    }

    fun possible(majorClass: Int): Boolean =
        kind(majorClass) == DeviceKind.PHONE ||
            kind(majorClass) == DeviceKind.COMPUTER ||
            kind(majorClass) == DeviceKind.UNKNOWN

    fun statusLabel(majorClass: Int): String =
        if (possible(majorClass)) "Connection should be possible" else "Probably not supported"
}

/**
 * Auto-reconnect policy: immediate first attempt, then growing delays,
 * capped so a dead host does not drain the battery or storm Bluetooth.
 * Six attempts spread over roughly a minute; only after the last one
 * fails does the UI show the failure banner.
 */
object ReconnectPolicy {
    val delaysMs = longArrayOf(0, 2_000, 5_000, 10_000, 15_000, 30_000)
    val maxAttempts: Int get() = delaysMs.size

    /** Delay before attempt number [attempt] (0-based), or null when exhausted. */
    fun delayFor(attempt: Int): Long? = delaysMs.getOrNull(attempt)
}

/** Hidden-device MAC entry: 12 hex digits entered on the built-in keypad. */
class MacEntry {
    var digits: String = ""
        private set

    val complete: Boolean get() = digits.length == 12

    fun add(digit: Char) {
        val upper = digit.uppercaseChar()
        if (digits.length < 12 && upper in "0123456789ABCDEF") digits += upper
    }

    fun back() {
        if (digits.isNotEmpty()) digits = digits.dropLast(1)
    }

    fun clear() {
        digits = ""
    }

    /** "AA:BB:CC:DD:EE:FF" once complete, grouped display while typing. */
    fun formatted(): String = digits.chunked(2).joinToString(":")

    fun address(): String? = if (complete) formatted() else null
}

/** Session notification wording, aligned with the reference app. */
object NotificationText {
    const val TEXT = "Click here to control the device."

    fun title(deviceName: String?, state: String): String =
        if (deviceName.isNullOrBlank()) "BlueRemote" else "$deviceName $state"

    /** Quick actions: Disconnect only while connected/connecting; Close app always. */
    fun actions(state: String): List<String> =
        if (state == "disconnected") listOf("Close app")
        else listOf("Disconnect", "Close app")
}
