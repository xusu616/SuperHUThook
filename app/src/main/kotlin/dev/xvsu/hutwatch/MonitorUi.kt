package dev.xvsu.hutwatch

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun panel(fill: Int, radius: Float) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = radius
}

internal fun Context.label(value: String, size: Int, color: Int, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding = false
    }

internal fun LinearLayout.pad(x: Int, y: Int) = setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))
internal fun LinearLayout.space(height: Int) = addView(View(context), 1, context.dp(height))
