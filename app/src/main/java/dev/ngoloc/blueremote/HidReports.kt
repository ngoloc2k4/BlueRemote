package dev.ngoloc.blueremote

/**
 * Report 1: boot-style keyboard. Report 2: relative mouse.
 * Report 3: consumer control (combined profile only), one 16-bit usage per report.
 * Usages per HID Usage Tables consumer page: Menu 0x0040, AC Home 0x0223, AC Back 0x0224.
 */
object HidReports {
    const val ID_KEYBOARD = 1
    const val ID_MOUSE = 2
    const val ID_CONSUMER = 3
    const val CONSUMER_MENU = 0x0040
    const val CONSUMER_HOME = 0x0223
    const val CONSUMER_BACK = 0x0224

    enum class Profile(val label: String, val subclass: Byte) {
        COMBINED("Chuột + bàn phím", 0xC0.toByte()),
        MOUSE("Chỉ chuột (tương thích)", 0x80.toByte()),
        KEYBOARD("Chỉ bàn phím (tương thích)", 0x40)
    }
    fun descriptor(profile: Profile): ByteArray = when (profile) {
        // Combined carries all three numbered reports.
        Profile.COMBINED -> keyboardSection + mouseSection + consumerSection
        // Compatibility profiles stay single-report and unnumbered, so consumer
        // keys (Back/Home/Menu) exist only in the combined profile.
        Profile.KEYBOARD -> stripReportId(keyboardSection)
        Profile.MOUSE -> stripReportId(mouseSection)
    }
    private fun stripReportId(section: ByteArray): ByteArray =
        section.filterIndexed { index, _ -> index !in 6..7 }.toByteArray()
    fun wireId(profile: Profile, id: Int, boot: Boolean = false): Int? {
        if (boot) return when {
            profile == Profile.COMBINED && id == ID_KEYBOARD -> 1
            profile == Profile.COMBINED && id == ID_MOUSE -> 2
            profile == Profile.KEYBOARD && id == ID_KEYBOARD -> 1
            profile == Profile.MOUSE && id == ID_MOUSE -> 2
            else -> null
        }
        return when (profile) {
            Profile.COMBINED -> if (id in 1..3) id else null
            Profile.KEYBOARD -> if (id == ID_KEYBOARD) 0 else null
            Profile.MOUSE -> if (id == ID_MOUSE) 0 else null
        }
    }
    fun payload(id: Int, data: ByteArray, boot: Boolean) = if (boot && id == ID_MOUSE) data.copyOf(3) else data
    fun reply(data: ByteArray, wireId: Int, bufferSize: Int): ByteArray =
        if (bufferSize <= 0) data else data.copyOf(minOf(data.size, (bufferSize - if (wireId == 0) 0 else 1).coerceAtLeast(0)))
    private fun hex(text: String) = text.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private val keyboardSection = hex(
        "05 01 09 06 A1 01 85 01 05 07 19 E0 29 E7 15 00 25 01 75 01 95 08 81 02 " +
        "75 08 95 01 81 03 75 08 95 06 15 00 25 65 05 07 19 00 29 65 81 00 C0")
    private val mouseSection = hex(
        "05 01 09 02 A1 01 85 02 09 01 A1 00 05 09 19 01 29 03 " +
        "15 00 25 01 95 03 75 01 81 02 95 01 75 05 81 03 05 01 09 30 09 31 09 38 " +
        "15 81 25 7F 75 08 95 03 81 06 C0 C0")
    // Consumer Control application collection: usage array 0..0x0224, 16-bit, one per report.
    private val consumerSection = hex(
        "05 0C 09 01 A1 01 85 03 15 00 26 24 02 75 10 95 01 19 00 2A 24 02 81 00 C0")

    fun mouse(buttons: Int, x: Int = 0, y: Int = 0, wheel: Int = 0) =
        byteArrayOf(buttons.toByte(), x.coerceIn(-127, 127).toByte(),
            y.coerceIn(-127, 127).toByte(), wheel.coerceIn(-127, 127).toByte())

    fun keyboard(key: Int = 0, modifiers: Int = 0) =
        byteArrayOf(modifiers.toByte(), 0, key.toByte(), 0, 0, 0, 0, 0)

    fun consumer(usage: Int = 0) =
        byteArrayOf((usage and 0xFF).toByte(), ((usage shr 8) and 0xFF).toByte())

}
