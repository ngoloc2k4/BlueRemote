package dev.ngoloc.blueremote

interface RemoteInput {
    fun move(x: Int, y: Int)
    fun scroll(amount: Int)
    fun click(right: Boolean = false)
    /** Holds the left button down across moves so one gesture can drag. */
    fun hold(down: Boolean) {}
    fun release()
}
