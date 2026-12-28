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
import android.widget.ImageView
import android.widget.TextView
import java.util.WeakHashMap

internal class HutPageSurface(private val root: ViewGroup, private val web: HutWebAppearance, private val tabs: HutTabBar,
    private val profiles: HutProfileAppearance) {
    private data class Replacement<T>(val original: T, val applied: T)
    private val fills = WeakHashMap<View, Replacement<Drawable>>()
    private val inks = WeakHashMap<TextView, Replacement<ColorStateList>>()
    private val browsers = WeakHashMap<WebView, Boolean>()
    private val tabBars = WeakHashMap<View, Boolean>()
    private val profileViews = WeakHashMap<ViewGroup, Boolean>()
    private val onLayout = ViewTreeObserver.OnGlobalLayoutListener { styleTree(root) }
    private var originalRoot: Drawable? = null
    private var backdrop: PageBackdrop? = null
    private var disableServiceRefresh = false
    private var observing = false

    fun update(image: Bitmap?, opacity: Int, night: Boolean, nightScrim: Int, disableRefresh: Boolean) {
        val previous = backdrop
        val refreshChanged = disableServiceRefresh != disableRefresh
        disableServiceRefresh = disableRefresh
        val paint = image != null || night
        if (!paint && previous != null) {
            clearPaint(previous)
            backdrop = null
        } else if (paint && (previous == null || previous.image !== image || previous.night != night ||
                previous.imageOpacity != opacity || previous.nightScrim != nightScrim)) {
            if (previous == null || root.background !== previous) originalRoot = root.background
            backdrop = PageBackdrop(image, opacity, night, nightScrim)
            root.replacePaint(backdrop)
            if (previous == null) HookRuntime.hit(HookPoint.APPEARANCE)
        }
        if (!paint && !disableRefresh) {
            if (!observing) return
            root.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
            observing = false
            for (view in browsers.keys) web.clear(view)
            browsers.clear()
            return
        }
        if (!observing) {
            root.viewTreeObserver.addOnGlobalLayoutListener(onLayout)
            observing = true
        }
        if (backdrop !== previous || refreshChanged) styleTree(root)
    }

    private fun clearPaint(previous: PageBackdrop) {
        if (root.background === previous) root.replacePaint(originalRoot)
        for ((view, swap) in fills) if (view.background === swap.applied) view.replacePaint(swap.original)
        for ((view, swap) in inks) if (view.textColors === swap.applied) view.setTextColor(swap.original)
        for (view in tabBars.keys) tabs.update(view, false)
        for (view in profileViews.keys) profiles.clear(view)
        fills.clear()
        inks.clear()
        tabBars.clear()
        profileViews.clear()
        originalRoot = null
    }

    fun resume() {
        if (!observing) return
        styleTree(root)
        for (view in browsers.keys) web.resume(view)
    }

    fun dispose() {
        root.viewTreeObserver.removeOnGlobalLayoutListener(onLayout)
        for (view in browsers.keys) web.forget(view)
        for (view in profileViews.keys) profiles.forget(view)
    }

    private fun styleTree(view: View) {
        val layer = backdrop
        if (view is WebView) {
            browsers[view] = true
            web.apply(view, layer, disableServiceRefresh)
            return
        }
        if (layer == null) {
            if (view is ViewGroup) for (index in 0 until view.childCount) styleTree(view.getChildAt(index))
            return
        }
        if (view is ViewGroup && profiles.apply(view, layer)) {
            profileViews[view] = true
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
        } else if (view !is ImageView && !tabs.isBar(view)) {
            val pageFill = view is ViewGroup && root.width > 0 && view.width >= root.width * .9f &&
                view.height >= root.height * .65f
            updatePaperFill(view, pageFill, layer.night)
        }
        if (view is TextView) updateInk(view, layer.night && onDarkSurface(view))
        if (view is ViewGroup) for (index in 0 until view.childCount) styleTree(view.getChildAt(index))
    }

    private fun updatePaperFill(view: View, pageFill: Boolean, night: Boolean) {
        val current = view.background ?: return
        val previous = fills[view]
        val original = if (previous?.applied === current) previous.original else current
        val color = original.fill() ?: return
        if (!isPaper(color)) return
        if (!pageFill && !night) {
            if (current !== original) view.replacePaint(original)
            fills.remove(view)
            return
        }
        val target = if (pageFill) Color.TRANSPARENT else 0xFF202124.toInt()
        if (current !== original && current.fill() == target) return
        val replacement = when (original) {
            is ColorDrawable -> ColorDrawable(target)
            is GradientDrawable -> {
                val copy = original.constantState?.newDrawable(view.resources)?.mutate() as? GradientDrawable ?: return
                copy.setColor(target)
                copy
            }
            else -> return
        }
        fills[view] = Replacement(original, replacement)
        view.replacePaint(replacement)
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
            if (fill != null && Color.alpha(fill) >= 224) return Color.luminance(fill) < .22f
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
    val changed = paddingTop != top || paddingBottom != bottom || isPaddingRelative != relative ||
        (if (relative) paddingStart != first || paddingEnd != last else paddingLeft != first || paddingRight != last)
    if (changed) {
        if (relative) setPaddingRelative(first, top, last, bottom) else setPadding(first, top, last, bottom)
    }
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

internal fun isDarkInk(color: Int): Boolean {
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
