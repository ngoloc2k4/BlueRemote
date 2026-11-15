package dev.ngoloc.blueremote

/** Report 1: relative mouse. Report 2: boot-style keyboard with six key slots. */
object HidReports {
    val descriptor = ("05 01 09 02 A1 01 85 01 09 01 A1 00 05 09 19 01 29 03 " +
        "15 00 25 01 95 03 75 01 81 02 95 01 75 05 81 03 05 01 09 30 09 31 09 38 " +
        "15 81 25 7F 75 08 95 03 81 06 C0 C0 " +
        "05 01 09 06 A1 01 85 02 05 07 19 E0 29 E7 15 00 25 01 75 01 95 08 81 02 " +
        "75 08 95 01 81 03 75 08 95 06 15 00 25 65 05 07 19 00 29 65 81 00 C0 " +
        "05 01 09 02 A1 01 85 03 09 01 A1 00 05 09 19 01 29 03 " +
        "15 00 25 01 95 03 75 01 81 02 95 01 75 05 81 03 " +
        "05 01 09 30 09 31 15 00 26 FF 7F 75 10 95 02 81 02 C0 C0")
        .split(" ").map { it.toInt(16).toByte() }.toByteArray()

    fun mouse(buttons: Int, x: Int = 0, y: Int = 0, wheel: Int = 0) =
        byteArrayOf(buttons.toByte(), x.coerceIn(-127, 127).toByte(),
            y.coerceIn(-127, 127).toByte(), wheel.coerceIn(-127, 127).toByte())

    fun keyboard(key: Int = 0, modifiers: Int = 0) =
        byteArrayOf(modifiers.toByte(), 0, key.toByte(), 0, 0, 0, 0, 0)

    fun absolute(buttons: Int, x: Int, y: Int): ByteArray {
        val px = x.coerceIn(0, 32767); val py = y.coerceIn(0, 32767)
        return byteArrayOf(buttons.toByte(), px.toByte(), (px shr 8).toByte(), py.toByte(), (py shr 8).toByte())
    }
}
