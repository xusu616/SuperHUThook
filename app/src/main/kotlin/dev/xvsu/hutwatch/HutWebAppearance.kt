package dev.xvsu.hutwatch

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.util.WeakHashMap

internal class HutWebAppearance(private val script: String) {
    private data class Options(val mode: Int, val disableRefresh: Boolean, val hasWallpaper: Boolean = false)

    private class Page {
        var background = Color.WHITE // WebView's default renderer background.
        var layer: PageBackdrop? = null
        var appliedFrom: PageBackdrop? = null
        var originalFill: Drawable? = null
        var webFill: PageBackdrop? = null
        var options = Options(0, false)
        var applied = Options(0, false)
        var transparentRenderer = false
        var client: Class<*>? = null
        var writing = false
        var registration: ScriptHandler? = null
    }

    private val pages = WeakHashMap<WebView, Page>()
    private val finished = mutableSetOf<Method>()

    fun install() {
        val setter = WebView::class.java.getMethod("setBackgroundColor", Int::class.javaPrimitiveType)
        XposedBridge.hookMethod(setter, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val page = pages.getOrPut(param.thisObject as WebView) { Page() }
                if (page.writing) return
                page.background = param.args[0] as Int
                if (page.transparentRenderer && isPaper(page.background)) param.args[0] = Color.TRANSPARENT
            }
        })
    }

    fun apply(view: WebView, layer: PageBackdrop?, disableRefresh: Boolean) {
        val page = pages.getOrPut(view) { Page() }
        val client = view.webViewClient.javaClass
        if (client !== page.client) {
            page.client = client
            val method = client.getMethod("onPageFinished", WebView::class.java, String::class.java)
            if (finished.add(method)) XposedBridge.hookMethod(method, afterMethod { call ->
                val source = call.args[0] as WebView
                val current = pages[source] ?: return@afterMethod
                render(source, current, newDocument = true)
            })
        }
        page.layer = layer
        configure(view, page, Options(when {
            layer == null -> 0
            layer.night -> 2
            else -> 1
        }, disableRefresh, hasWallpaper = layer?.image != null))
        render(view, page, newDocument = false)
    }

    fun clear(view: WebView) {
        val page = pages[view] ?: return
        page.layer = null
        configure(view, page, Options(0, false))
        render(view, page, newDocument = false)
    }

    fun resume(view: WebView) {
        val page = pages[view] ?: return
        render(view, page, newDocument = true)
    }

    fun forget(view: WebView) {
        pages.remove(view)
    }

    private fun javascript(options: Options) = "($script)(${options.mode},${options.disableRefresh},${options.hasWallpaper})"

    private fun configure(view: WebView, page: Page, options: Options) {
        if (options == page.options) return
        page.options = options
        page.registration?.remove()
        page.registration = if ((options.mode != 0 || options.disableRefresh) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // The script checks the main frame and the exact school/UniApp page origin itself.
            WebViewCompat.addDocumentStartJavaScript(view, javascript(options), setOf("*"))
        } else null
    }

    private fun render(view: WebView, page: Page, newDocument: Boolean) {
        val url = view.url?.let(Uri::parse)
        val school = url?.scheme in listOf("http", "https") &&
            (url?.host == "hut.edu.cn" || url?.host?.endsWith(".hut.edu.cn") == true)
        val localUniPage = url?.lastPathSegment == "__uniappview.html" &&
            (url.scheme == "file" || url.host == "localhost" || url.host == "127.0.0.1")
        val layer = page.layer
        // UniApp stacks full-page WebViews. Each page needs its own drawable bounds above the lower pages.
        if (localUniPage && layer != null) {
            if (page.appliedFrom !== layer || view.background !== page.webFill) {
                if (page.webFill == null || view.background !== page.webFill) page.originalFill = view.background
                page.webFill = PageBackdrop(layer.image, layer.imageOpacity, layer.night, layer.nightScrim)
                page.appliedFrom = layer
                view.replacePaint(page.webFill)
            }
        } else if (page.webFill != null) {
            if (view.background === page.webFill) view.replacePaint(page.originalFill)
            page.originalFill = null
            page.webFill = null
            page.appliedFrom = null
        }
        val options = if (school || localUniPage) page.options else Options(0, false)
        val transparentRenderer = options.mode != 0
        if (transparentRenderer != page.transparentRenderer || newDocument && transparentRenderer) {
            page.transparentRenderer = transparentRenderer
            page.writing = true
            try {
                view.setBackgroundColor(if (transparentRenderer && isPaper(page.background)) Color.TRANSPARENT else page.background)
            } finally {
                page.writing = false
            }
        }
        if ((newDocument || options != page.applied) && (school || localUniPage) && view.settings.javaScriptEnabled) {
            view.evaluateJavascript(javascript(options), null)
        }
        page.applied = options
    }
}
