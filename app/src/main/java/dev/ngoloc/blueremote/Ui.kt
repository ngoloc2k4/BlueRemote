package dev.ngoloc.blueremote

import android.content.Context
import android.graphics.Color
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.label(value: String, size: Float = 14f) = TextView(this).apply {
    text = value; textSize = size; setPadding(0, dp(8), 0, dp(8))
    setTextColor(0xFF1B1B1B.toInt())
}
fun Context.action(value: String, secondary: Boolean = false, run: () -> Unit) =
    MaterialButton(this, null, if (secondary) com.google.android.material.R.attr.materialButtonOutlinedStyle else com.google.android.material.R.attr.materialButtonStyle).apply {
        text = value; isAllCaps = false; textSize = 15f
        cornerRadius = dp(12); minHeight = dp(48)
        if (secondary) setTextColor(0xFF245E91.toInt()) else setTextColor(Color.WHITE)
        setOnClickListener { run() }
    }
