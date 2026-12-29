package dev.ngoloc.blueremote

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()
fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.label(value: String, size: Float = 14f, color: Int = 0xFF1B1B1B.toInt()) = TextView(this).apply {
    text = value; textSize = size; setPadding(0, dp(8), 0, dp(8))
    setTextColor(color)
}
fun Context.action(
    value: String, secondary: Boolean = false, textColor: Int? = null, run: () -> Unit
) = MaterialButton(
    this, null,
    if (secondary) com.google.android.material.R.attr.materialButtonOutlinedStyle
    else com.google.android.material.R.attr.materialButtonStyle
).apply {
    text = value; isAllCaps = false; textSize = 15f
    cornerRadius = dp(12); minHeight = dp(48)
    setTextColor(textColor ?: if (secondary) 0xFF245E91.toInt() else Color.WHITE)
    setOnClickListener { run() }
}

/** Rounded card background in a palette colour. */
fun Context.cardBackground(color: Int, radiusDp: Int = 16) = GradientDrawable().apply {
    setColor(color); cornerRadius = dp(radiusDp).toFloat()
}

fun View.haptic(enabled: Boolean) {
    if (enabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
}
