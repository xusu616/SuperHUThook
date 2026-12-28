package dev.xvsu.hutwatch

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.text.Layout
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import java.util.WeakHashMap

/** Profile is a Weex nvue page, separate from the UniApp WebViews. */
internal class HutProfileAppearance(loader: ClassLoader) {
    private val sdk = try {
        Sdk(loader)
    } catch (error: ReflectiveOperationException) {
        hookLog("个人信息外观未能绑定 Weex ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
        null
    }
    private val pages = WeakHashMap<ViewGroup, ProfilePage>()

    fun apply(view: ViewGroup, appearance: PageBackdrop): Boolean {
        val api = sdk ?: return false
        if (!api.wrapper.isInstance(view)) return false
        val path = (api.source.invoke(view) as? String)?.let { Uri.parse(it).path }
        if (path == null || !("/" + path.trimStart('/')).endsWith("/pages/myInfo/myInfo.js")) {
            clear(view)
            return false
        }
        pages.getOrPut(view) { ProfilePage(api) }.update(view, appearance)
        return true
    }

    fun clear(view: ViewGroup) {
        pages.remove(view)?.restore(view)
    }

    fun forget(view: ViewGroup) {
        pages.remove(view)
    }

    private class Sdk(loader: ClassLoader) {
        val wrapper = loader.loadClass("io.dcloud.feature.weex.WXViewWrapper")
        val source = wrapper.getMethod("getSrcPath")
        val border = loader.loadClass("com.taobao.weex.ui.view.border.BorderDrawable")
        val readColor = border.getMethod("getColor")
        val writeColor = border.getMethod("setColor", Int::class.javaPrimitiveType)
        val rounded = border.getMethod("isRounded")
        val hasImage = border.getMethod("hasImage")
        val text = loader.loadClass("com.taobao.weex.ui.view.WXTextView")
        val textLayout = text.getMethod("getTextLayout")

        fun fill(view: View): Drawable? {
            val drawable = view.background ?: return null
            if (drawable is ColorDrawable || border.isInstance(drawable)) return drawable
            if (drawable is LayerDrawable) {
                for (index in 0 until drawable.numberOfLayers) {
                    val layer = drawable.getDrawable(index)
                    if (border.isInstance(layer)) return layer
                }
            }
            return null
        }

        fun color(drawable: Drawable): Int =
            if (drawable is ColorDrawable) drawable.color else readColor.invoke(drawable) as Int

        fun recolor(drawable: Drawable, color: Int) {
            if (drawable is ColorDrawable) drawable.color = color else writeColor.invoke(drawable, color)
        }
    }

    private class ProfilePage(private val sdk: Sdk) {
        private data class Colors(val original: Int, val applied: Int)
        private val fills = WeakHashMap<Drawable, Colors>()
        private val textColors = WeakHashMap<View, Pair<Layout, Colors>>()
        private val icons = WeakHashMap<ImageView, ColorFilter?>()
        private val sheetColor = 0xFF202124.toInt()
        // The stock icons are opaque PNGs. Map their white pixels to the sheet color when inverting.
        private val invertedIcon = ColorMatrixColorFilter(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f + Color.red(sheetColor),
            0f, -1f, 0f, 0f, 255f + Color.green(sheetColor),
            0f, 0f, -1f, 0f, 255f + Color.blue(sheetColor),
            0f, 0f, 0f, 1f, 0f
        ))
        private var background: Drawable? = null
        private var applied: PageBackdrop? = null
        private var source: PageBackdrop? = null

        fun update(root: ViewGroup, appearance: PageBackdrop) {
            if (source !== appearance || root.background !== applied) {
                if (root.background !== applied || source == null) background = root.background
                source = appearance
                applied = PageBackdrop(appearance.image, appearance.imageOpacity, appearance.night, appearance.nightScrim)
                root.replacePaint(applied)
            }
            styleChildren(root, root, appearance.night, insideSheet = false)
        }

        private fun styleChildren(view: View, root: ViewGroup, night: Boolean, insideSheet: Boolean) {
            val fill = sdk.fill(view)
            val rounded = fill != null && sdk.border.isInstance(fill) && sdk.rounded.invoke(fill) == true
            // The full-width rounded avatar sheet keeps its own fill. The scrim is a separate view.
            val sheet = insideSheet || rounded && root.width > 0 && view.width >= root.width * .95f
            if (fill != null) {
                val backdrop = !sheet && root.width > 0 && root.height > 0 &&
                    view.width >= root.width * .9f && view.height >= root.height * .5f
                styleFill(fill, backdrop, night)
            }
            if (sdk.text.isInstance(view)) styleText(view, night)
            if (view is ImageView && sheet) styleIcon(view, night)
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) styleChildren(view.getChildAt(index), root, night, sheet)
            }
        }

        private fun styleFill(fill: Drawable, backdrop: Boolean, night: Boolean) {
            if (sdk.border.isInstance(fill) && sdk.hasImage.invoke(fill) == true) return
            val current = sdk.color(fill)
            val original = fills[fill]?.takeIf { current == it.applied }?.original ?: current
            if (!isPaper(original)) {
                fills.remove(fill)
                return
            }
            val target = when {
                backdrop -> Color.TRANSPARENT
                !night -> original
                Color.red(original) < 246 -> 0xFF303238.toInt()
                else -> sheetColor
            }
            if (target == original) fills.remove(fill) else fills[fill] = Colors(original, target)
            if (current != target) sdk.recolor(fill.mutate(), target)
        }

        private fun styleText(view: View, night: Boolean) {
            val layout = sdk.textLayout.invoke(view) as? Layout ?: return
            val current = layout.paint.color
            val previous = textColors[view]
            val original = if (previous?.first === layout && current == previous.second.applied) previous.second.original else current
            val target = if (night && isDarkInk(original)) Color.argb(Color.alpha(original), 255, 255, 255) else original
            if (target == original) textColors.remove(view) else textColors[view] = layout to Colors(original, target)
            if (current != target) {
                layout.paint.color = target
                view.invalidate()
            }
        }

        private fun styleIcon(view: ImageView, night: Boolean) {
            if (night) {
                if (view.colorFilter !== invertedIcon) {
                    icons[view] = view.colorFilter
                    view.colorFilter = invertedIcon
                }
            } else if (icons.containsKey(view)) {
                if (view.colorFilter === invertedIcon) view.colorFilter = icons[view]
                icons.remove(view)
            }
        }

        fun restore(root: ViewGroup) {
            if (root.background === applied) root.replacePaint(background)
            for ((fill, colors) in fills) if (sdk.color(fill) == colors.applied) sdk.recolor(fill, colors.original)
            for ((view, state) in textColors) {
                val (layout, colors) = state
                if (layout.paint.color == colors.applied) {
                    layout.paint.color = colors.original
                    view.invalidate()
                }
            }
            for ((view, filter) in icons) if (view.colorFilter === invertedIcon) view.colorFilter = filter
        }
    }
}
