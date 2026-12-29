package dev.ngoloc.blueremote

/** Main-screen text bar mode: send as you type, or send the whole chunk. */
enum class MainInputMode(val label: String) { DIRECT("Direct"), COMPOSE("Compose") }

/**
 * Pure diff for Direct mode. [sent] is what the host already received and
 * mirrors the field; [current] is the field now. Autocorrect/composition
 * rewrites become backspaces back to the common prefix plus the new suffix,
 * so the host ends up showing exactly the field text.
 */
object DirectDiff {
    data class Edit(val backspaces: Int, val suffix: String) {
        val isEmpty get() = backspaces == 0 && suffix.isEmpty()
    }

    fun between(sent: String, current: String): Edit {
        val prefix = sent.commonPrefixWith(current).length
        return Edit(sent.length - prefix, current.substring(prefix))
    }

    /**
     * How much of [current] may go out now. With Telex the host-side IME
     * composes a whole word, so only text up to the last whitespace is
     * final; the trailing word waits for its delimiter.
     */
    fun flushable(current: String, telex: Boolean): String {
        if (!telex) return current
        val cut = current.lastIndexOfFirstWhitespace()
        return if (cut < 0) "" else current.substring(0, cut + 1)
    }

    private fun String.lastIndexOfFirstWhitespace(): Int {
        for (index in length - 1 downTo 0) if (this[index].isWhitespace()) return index
        return -1
    }
}
