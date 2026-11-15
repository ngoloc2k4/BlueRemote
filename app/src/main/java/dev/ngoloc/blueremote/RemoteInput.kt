package dev.ngoloc.blueremote

interface RemoteInput {
    fun move(x: Int, y: Int)
    fun point(x: Int, y: Int)
    fun scroll(amount: Int)
    fun click(right: Boolean = false)
    fun release()
}
