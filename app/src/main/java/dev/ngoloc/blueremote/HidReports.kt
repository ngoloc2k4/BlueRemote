package dev.ngoloc.blueremote

/** Report 1: boot-style keyboard with six key slots. Report 2: relative mouse. */
object HidReports {
    const val ID_KEYBOARD = 1
    const val ID_MOUSE = 2

    enum class Profile(val label: String, val subclass: Byte) {
        COMBINED("Chuột + bàn phím", 0xC0.toByte()),
        MOUSE("Chỉ chuột (tương thích)", 0x80.toByte()),
        KEYBOARD("Chỉ bàn phím (tương thích)", 0x40)
    }
    fun descriptor(profile: Profile): ByteArray {
        val bytes = descriptor.toList()
        val mouseStart = bytes.windowed(4).indexOfFirst { it == listOf<Byte>(5, 1, 9, 2) }
        return when (profile) {
            Profile.COMBINED -> descriptor
            Profile.KEYBOARD -> descriptor.copyOfRange(0, mouseStart).filterIndexed { index, _ -> index !in 6..7 }.toByteArray()
            Profile.MOUSE -> descriptor.copyOfRange(mouseStart, descriptor.size).filterIndexed { index, _ -> index !in 6..7 }.toByteArray()
        }
    }
    fun wireId(profile: Profile, id: Int, boot: Boolean = false): Int? {
        if (boot) return when {
            profile == Profile.COMBINED && id == ID_KEYBOARD -> 1
            profile == Profile.COMBINED && id == ID_MOUSE -> 2
            profile == Profile.KEYBOARD && id == ID_KEYBOARD -> 1
            profile == Profile.MOUSE && id == ID_MOUSE -> 2
            else -> null
        }
        return when (profile) {
            Profile.COMBINED -> if (id in 1..2) id else null
            Profile.KEYBOARD -> if (id == ID_KEYBOARD) 0 else null
            Profile.MOUSE -> if (id == ID_MOUSE) 0 else null
        }
    }
    fun payload(id: Int, data: ByteArray, boot: Boolean) = if (boot && id == ID_MOUSE) data.copyOf(3) else data
    fun reply(data: ByteArray, wireId: Int, bufferSize: Int): ByteArray =
        if (bufferSize <= 0) data else data.copyOf(minOf(data.size, (bufferSize - if (wireId == 0) 0 else 1).coerceAtLeast(0)))
    val descriptor = ("05 01 09 06 A1 01 85 01 05 07 19 E0 29 E7 15 00 25 01 75 01 95 08 81 02 " +
        "75 08 95 01 81 03 75 08 95 06 15 00 25 65 05 07 19 00 29 65 81 00 C0 " +
        "05 01 09 02 A1 01 85 02 09 01 A1 00 05 09 19 01 29 03 " +
        "15 00 25 01 95 03 75 01 81 02 95 01 75 05 81 03 05 01 09 30 09 31 09 38 " +
        "15 81 25 7F 75 08 95 03 81 06 C0 C0")
        .split(" ").map { it.toInt(16).toByte() }.toByteArray()

    fun mouse(buttons: Int, x: Int = 0, y: Int = 0, wheel: Int = 0) =
        byteArrayOf(buttons.toByte(), x.coerceIn(-127, 127).toByte(),
            y.coerceIn(-127, 127).toByte(), wheel.coerceIn(-127, 127).toByte())

    fun keyboard(key: Int = 0, modifiers: Int = 0) =
        byteArrayOf(modifiers.toByte(), 0, key.toByte(), 0, 0, 0, 0, 0)

}
