package dev.ngoloc.blueremote

import android.content.Context
import android.view.*
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.*

class Touchpad(context: Context, private val remote: () -> RemoteInput?) : View(context) {
    var absolute = false
    var sensitivity = 1f
    private val marker = Paint().apply { color = 0xff245b91.toInt(); strokeWidth = 3f }
    private var x = 0f
    private var y = 0f
    private var travel = 0f
    private var multiTouch = false
    private var started = 0L
    private var scrollRemainder = 0f
    private var remainderX = 0f
    private var remainderY = 0f
    init { setBackgroundColor(0xffdce8f5.toInt()); contentDescription = "Touchpad: chạm để click, hai ngón để cuộn" }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.x; y = event.y; travel = 0f; multiTouch = false
                started = event.eventTime; scrollRemainder = 0f; remainderX = 0f; remainderY = 0f
                if (absolute) point(event.x, event.y)
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                multiTouch = true
                val index = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0) 1 else 0
                x = event.getX(index); y = event.getY(index)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - x; val dy = event.y - y
                travel += abs(dx) + abs(dy)
                if (event.pointerCount > 1) {
                    scrollRemainder += -dy / (24 * resources.displayMetrics.density)
                    val steps = scrollRemainder.toInt()
                    if (steps != 0) { remote()?.scroll(steps); scrollRemainder -= steps }
                } else if (!multiTouch) {
                    if (absolute) point(event.x, event.y)
                    else {
                        val scale = sensitivity / resources.displayMetrics.density
                        remainderX += dx * scale; remainderY += dy * scale
                        val mx = remainderX.toInt(); val my = remainderY.toInt()
                        remote()?.move(mx, my); remainderX -= mx; remainderY -= my
                    }
                }
                x = event.x; y = event.y
            }
            MotionEvent.ACTION_UP -> if (!multiTouch && travel < ViewConfiguration.get(context).scaledTouchSlop && event.eventTime - started < 300) performClick()
            MotionEvent.ACTION_CANCEL -> remote()?.release()
        }
        return true
    }
    private fun point(px: Float, py: Float) {
        remote()?.point((px / width.coerceAtLeast(1) * 32767).toInt().coerceIn(0, 32767),
            (py / height.coerceAtLeast(1) * 32767).toInt().coerceIn(0, 32767))
        x = px; y = py; invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (absolute) { canvas.drawLine(x - 12, y, x + 12, y, marker); canvas.drawLine(x, y - 12, x, y + 12, marker) }
    }
    override fun performClick(): Boolean { super.performClick(); remote()?.click(); return true }
}
