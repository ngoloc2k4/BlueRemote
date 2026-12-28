package dev.ngoloc.blueremote

interface RemoteInput {
    fun move(x: Int, y: Int)
    fun scroll(amount: Int)
    /** Button mask: 1 = left, 2 = right, 4 = middle (descriptor declares three buttons). */
    fun click(mask: Int = 1)
    /** Holds the left button down across moves so one gesture can drag. */
    fun hold(down: Boolean) {}
    fun release()
}
