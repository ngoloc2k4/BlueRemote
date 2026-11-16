package dev.ngoloc.blueremote

/** One report per tick: key-down and key-up must never share a transport burst. */
class KeyQueue {
    private val pending = ArrayDeque<KeyStroke>()
    private var needsRelease = false
    val busy get() = needsRelease || pending.isNotEmpty()
    val remainingReports get() = pending.size * 2 + if (needsRelease) 1 else 0
    fun add(keys: List<KeyStroke>): Boolean {
        if (pending.size + keys.size > 16000) return false
        pending.addAll(keys)
        return true
    }
    fun next(): ByteArray? {
        if (needsRelease) { needsRelease = false; return HidReports.keyboard() }
        val key = pending.removeFirstOrNull() ?: return null
        needsRelease = true
        return HidReports.keyboard(key.code, key.modifiers)
    }
    fun clear() { pending.clear(); needsRelease = false }
}
