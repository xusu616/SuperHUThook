package dev.xvsu.hutwatch

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebView
import android.widget.TextView
import java.util.WeakHashMap

internal class HutPageSurface(private val root: ViewGroup, private val web: HutWebAppearance, private val tabs: HutTabBar) {
    private data class Replacement<T>(val original: T, val applied: T)
    private val fills = WeakHashMap<View, Replacement<Drawable>>()
    private val inks = WeakHashMap<TextView, Replacement<ColorStateList>>()
    private val browsers = WeakHashMap<WebView, Boolean>()
    private val tabBars = WeakHashMap<View, Boolean>()
    private val onLayout = ViewTreeObserver.OnGlobalLayoutListener { styleTree(root) }
    private var originalRoot: Drawable? = null
    private var backdrop: PageBackdrop? = null

    fun update(image: Bitmap?, opacity: Int, night: Boolean, nightScrim: Int) {
        val previous = backdrop
        if (image == null && !night) {
            if (previous == null) return
            root.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
            if (root.background === previous) root.replacePaint(originalRoot)
            for ((view, swap) in fills) if (view.background === swap.applied && swap.applied.fill() == Color.TRANSPARENT)
                view.replacePaint(swap.original)
            for ((view, swap) in inks) if (view.textColors === swap.applied) view.setTextColor(swap.original)
            for (view in browsers.keys) web.clear(view)
            for (view in tabBars.keys) tabs.update(view, false)
            fills.clear()
            inks.clear()
            browsers.clear()
            tabBars.clear()
            originalRoot = null
            backdrop = null
            return
        }
        if (previous?.image === image && previous?.night == night && previous.imageOpacity == opacity &&
            previous.nightScrim == nightScrim) return
        if (previous == null) {
            root.viewTreeObserver.addOnGlobalLayoutListener(onLayout)
            HookRuntime.hit(HookPoint.APPEARANCE)
        }
        if (previous == null || root.background !== previous) originalRoot = root.background
        backdrop = PageBackdrop(image, opacity, night, nightScrim)
        root.replacePaint(backdrop)
        styleTree(root)
    }

    fun resume() {
        if (backdrop == null) return
        styleTree(root)
        for (view in browsers.keys) web.resume(view)
    }

    fun dispose() {
        root.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
        for (view in browsers.keys) web.forget(view)
    }

    private fun styleTree(view: View) {
        val layer = backdrop ?: return
        if (view is WebView) {
            browsers[view] = true
            web.apply(view, layer)
            return
        }
        if (tabs.isBar(view)) {
            tabBars[view] = true
            tabs.update(view, layer.night)
        }
        if (view === root) {
            if (view.background !== layer) {
                originalRoot = view.background
                view.replacePaint(layer)
            }
        } else if (view is ViewGroup && view.width >= root.width * .9f &&
            view.height >= root.height * .65f && !tabs.isBar(view)) {
            clearPaperFill(view)
        }
        if (view is TextView) updateInk(view, layer.night && onDarkSurface(view))
        if (view is ViewGroup) for (index in 0 until view.childCount) styleTree(view.getChildAt(index))
    }

    private fun clearPaperFill(view: View) {
        val current = view.background ?: return
        val color = current.fill() ?: return
        if (!isPaper(color)) return
        val transparent = when (current) {
            is ColorDrawable -> ColorDrawable(Color.TRANSPARENT)
            is GradientDrawable -> {
                val copy = current.constantState?.newDrawable(view.resources)?.mutate() as? GradientDrawable ?: return
                copy.setColor(Color.TRANSPARENT)
                copy
            }
            else -> return
        }
        fills[view] = Replacement(current, transparent)
        view.replacePaint(transparent)
    }

    private fun updateInk(view: TextView, night: Boolean) {
        val current = view.textColors
        val previous = inks[view]
        if (previous != null && current === previous.applied) {
            if (night) return
            view.setTextColor(previous.original)
        }
        inks.remove(view)
        if (!night || !isDarkInk(current.defaultColor)) return
        val white = if (Build.VERSION.SDK_INT >= 31) current.withLStar(100f)
            else ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(0x99FFFFFF.toInt(), Color.WHITE))
        inks[view] = Replacement(current, white)
        view.setTextColor(white)
    }

    private fun onDarkSurface(text: TextView): Boolean {
        var view: View? = text
        while (view != null && view !== root) {
            if (tabs.isBar(view)) return true
            val fill = view.background?.fill()
            if (fill != null && Color.alpha(fill) >= 224) return !isPaper(fill)
            view = view.parent as? View
        }
        return true
    }
}

// Swapping a Drawable may apply its padding. Keep the host's content insets.
internal fun View.replacePaint(drawable: Drawable?) {
    val relative = isPaddingRelative
    val first = if (relative) paddingStart else paddingLeft
    val last = if (relative) paddingEnd else paddingRight
    val top = paddingTop
    val bottom = paddingBottom
    background = drawable
    if (relative) setPaddingRelative(first, top, last, bottom) else setPadding(first, top, last, bottom)
}

private fun Drawable.fill(): Int? = when (this) {
    is ColorDrawable -> color
    is GradientDrawable -> color?.takeUnless { it.isStateful }?.defaultColor
    else -> null
}

internal fun isPaper(color: Int): Boolean {
    val low = minOf(Color.red(color), Color.green(color), Color.blue(color))
    val high = maxOf(Color.red(color), Color.green(color), Color.blue(color))
    return Color.alpha(color) >= 224 && low >= 230 && high - low <= 16
}

private fun isDarkInk(color: Int): Boolean {
    val low = minOf(Color.red(color), Color.green(color), Color.blue(color))
    val high = maxOf(Color.red(color), Color.green(color), Color.blue(color))
    return Color.alpha(color) > 0 && high < 192 && high - low <= 40
}

internal class PageBackdrop(val image: Bitmap?, val imageOpacity: Int, val night: Boolean, val nightScrim: Int) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()
    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipRect(bounds)
        canvas.drawColor(if (night) 0xFF17181B.toInt() else Color.WHITE)
        val bitmap = image
        if (bitmap != null) drawImage(canvas, bitmap)
        canvas.restoreToCount(save)
    }

    private fun drawImage(canvas: Canvas, bitmap: Bitmap) {
        val scale = maxOf(bounds.width().toFloat() / bitmap.width, bounds.height().toFloat() / bitmap.height)
        val w = bitmap.width * scale / 2
        val h = bitmap.height * scale / 2
        target.set(bounds.exactCenterX() - w, bounds.exactCenterY() - h,
            bounds.exactCenterX() + w, bounds.exactCenterY() + h)
        paint.alpha = imageOpacity * 255 / 100
        canvas.drawBitmap(bitmap, null, target, paint)
        if (nightScrim > 0) canvas.drawColor(Color.argb(nightScrim * 255 / 100, 0, 0, 0))
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
