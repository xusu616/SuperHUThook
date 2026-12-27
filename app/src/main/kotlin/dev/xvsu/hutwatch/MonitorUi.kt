package dev.xvsu.hutwatch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal object Ink {
    val ground = Color.rgb(18, 21, 15)
    val panel = Color.rgb(31, 36, 27)
    val line = Color.rgb(66, 75, 56)
    val bright = Color.rgb(200, 250, 67)
    val amber = Color.rgb(255, 191, 94)
    val text = Color.rgb(239, 243, 231)
    val muted = Color.rgb(177, 188, 163)
}

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun panel(fill: Int, edge: Int? = null, radius: Float = 0f) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = radius
    if (edge != null) setStroke(1, edge)
}

internal fun Context.label(value: String, size: Int, color: Int, bold: Boolean = false, mono: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        typeface = if (mono) Typeface.MONOSPACE else Typeface.create("sans-serif", Typeface.NORMAL)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
    }

internal fun LinearLayout.pad(x: Int, y: Int) = setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))
internal fun LinearLayout.space(height: Int) = addView(View(context), 1, context.dp(height))
internal fun LinearLayout.rule() = addView(View(context).apply { setBackgroundColor(Ink.line) }, -1, 1)

internal class HazardStripe @JvmOverloads constructor(context: Context, color: Int = Ink.bright) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val stripe = Path()

    override fun onDraw(canvas: Canvas) {
        val step = context.dp(15)
        var x = -step.toFloat()
        while (x < width) {
            stripe.reset()
            stripe.moveTo(x, height.toFloat())
            stripe.lineTo(x + height, 0f)
            stripe.lineTo(x + height + step / 2f, 0f)
            stripe.lineTo(x + step / 2f, height.toFloat())
            stripe.close()
            canvas.drawPath(stripe, paint)
            x += step
        }
    }
}
