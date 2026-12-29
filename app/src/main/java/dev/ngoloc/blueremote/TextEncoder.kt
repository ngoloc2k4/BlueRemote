package dev.ngoloc.blueremote

import java.text.Normalizer

data class KeyStroke(val code: Int, val modifiers: Int = 0)

object TextEncoder {
    private const val plain = "1234567890-=[]\\;'`,./"
    private const val shifted = "!@#$%^&*()_+{}|:\"~<>?"
    private val codes = (30..39).toList() + listOf(45, 46, 47, 48, 49, 51, 52, 53, 54, 55, 56)
    fun key(char: Char): KeyStroke {
        if (char.lowercaseChar() in 'a'..'z') return KeyStroke(char.lowercaseChar() - 'a' + 4, if (char.isUpperCase()) 2 else 0)
        val index = plain.indexOf(char)
        if (index >= 0) return KeyStroke(codes[index])
        val upper = shifted.indexOf(char)
        if (upper >= 0) return KeyStroke(codes[upper], 2)
        return KeyStroke(when (char) {
            ' ' -> 44
            '\n' -> 40
            '\t' -> 43
            else -> throw IllegalArgumentException("HID US không gửi được ký tự: $char")
        })
    }
    fun encode(text: String, telex: Boolean): List<KeyStroke> {
        require(text.length <= 4000) { "Tối đa 4.000 ký tự mỗi lần gửi" }
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return (if (telex) toTelex(normalized) else normalized).map(::key)
    }
    /**
     * Direct mode with a Vietnamese phone layout: composed chars HID US
     * cannot encode (ó, ô, đ…) decompose to their Telex keystrokes so the
     * host engine recomposes them — no per-character error. Anything else
     * unencodable (emoji…) is skipped silently instead of failing the edit.
     */
    fun encodeLenient(text: String): List<KeyStroke> {
        require(text.length <= 4000) { "Tối đa 4.000 ký tự mỗi lần gửi" }
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        return normalized.flatMap { char ->
            runCatching { listOf(key(char)) }.getOrElse {
                runCatching { toTelex(char.toString()).map(::key) }.getOrDefault(emptyList())
            }
        }
    }
    fun toTelex(text: String): String = Regex("[\\p{L}\\p{M}]+").replace(Normalizer.normalize(text, Normalizer.Form.NFC)) { word ->
        var tone = ""
        val letters = StringBuilder()
        var base = ' '
        for (char in Normalizer.normalize(word.value, Normalizer.Form.NFD)) {
            if (Character.getType(char) == Character.NON_SPACING_MARK.toInt()) {
                val valid = when (char) {
                    '\u0302' -> base.lowercaseChar() in "aeo"
                    '\u0306' -> base.lowercaseChar() == 'a'
                    '\u031b' -> base.lowercaseChar() in "ou"
                    '\u0301', '\u0300', '\u0309', '\u0303', '\u0323' -> base.lowercaseChar() in "aeiouy"
                    else -> false
                }
                require(valid) { "Dấu kết hợp không hợp lệ hoặc không được hỗ trợ" }
            } else base = char
            when (char) {
                '\u0301' -> tone = "s"
                '\u0300' -> tone = "f"
                '\u0309' -> tone = "r"
                '\u0303' -> tone = "x"
                '\u0323' -> tone = "j"
                '\u0302' -> letters.append(base.lowercaseChar())
                '\u0306', '\u031b' -> letters.append('w')
                'đ' -> letters.append("dd")
                'Đ' -> letters.append("Dd")
                else -> letters.append(char)
            }
        }
        letters.append(tone).toString()
    }
}
