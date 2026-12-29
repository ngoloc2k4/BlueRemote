package dev.ngoloc.blueremote

/** Main-screen text bar mode: send as you type, or send the whole chunk. */
enum class MainInputMode(val label: String) {
    DIRECT("Direct"), COMPOSE("Compose");

    /** Direct never echoes typed characters in the box; Compose shows them. */
    val echoesText: Boolean get() = this == COMPOSE
}

/**
 * Pure diff for Direct mode. [sent] is what the host already received;
 * [current] is the invisible buffer now (never rendered in the box). Autocorrect/composition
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
     * How much of [current] may go out now: all of it. Direct mode is a
     * plain Bluetooth keyboard — every keystroke goes raw and the host's
     * own input engine (Telex or otherwise) does any composing. Only the
     * Compose/send-whole-chunk mode converts text before sending.
     */
    fun flushable(current: String): String = current
}
