package dev.xvsu.hutwatch

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.webkit.WebMessageCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method
import org.json.JSONObject

internal object HutWebHook {
    private const val ORIGIN = "https://v8mobile.hut.edu.cn"
    private const val INSTALLED = "hutwatch.webObserver"
    private val origins = setOf(ORIGIN)

    private class DocumentState(var id: String? = null)

    private class WaterScreen(private val activity: Activity, private val query: HutBalanceQuery,
        private val deviceCodes: DeviceCodeStore) {
        var view: WebView? = null
        private var active = false
        private var closed = false
        private var generation = 0
        private var card: BalanceCard? = null
        private var documentId: String? = null
        private var reply: JavaScriptReplyProxy? = null

        fun page(source: WebView, id: String, proxy: JavaScriptReplyProxy) {
            documentId = id
            reply = proxy
            enter(source)
            fillDeviceCode()
        }

        fun enter(source: WebView) {
            view = source
            if (active) return
            active = true
            closed = false
            card?.beginVisit()
            if (HookRuntime.enabled(Feature.HUT_BALANCE)) showCard()
            refresh()
        }

        fun exit() {
            if (!active) return
            active = false
            card?.hide()
            refresh()
        }

        fun navigating(source: WebView) {
            if (view === source) {
                reply = null
                documentId = null
            }
        }

        fun resume() {
            val source = view ?: return
            source.post {
                if (source.isShown && isWaterPage(source.url)) {
                    enter(source)
                    fillDeviceCode()
                }
            }
        }

        fun event(source: WebView, event: ShowerEvent) {
            if (!active || view !== source) return
            if (HookRuntime.enabled(event)) {
                if (closed) Toast.makeText(activity, event.title, Toast.LENGTH_LONG).show()
                else {
                    showCard()
                    card?.event(event)
                }
            }
            refresh()
        }

        private fun showCard() {
            if (card == null) card = BalanceCard(activity.window.decorView,
                onClose = { closed = true }, onDeviceCodeSaved = ::fillDeviceCode)
            card?.show()
        }

        private fun fillDeviceCode() {
            if (!active || !HookRuntime.enabled(Feature.AUTO_DEVICE_CODE)) return
            val source = view ?: return
            val url = source.url ?: return
            if (!source.isShown || !isWaterPage(url) || Uri.parse(url).path != "/waterpage/waterHomePage") return
            val code = deviceCodes.load() ?: return
            if (code.length != 6 || !isValidDeviceCode(code)) return
            val id = documentId ?: return
            reply?.postMessage(JSONObject().put("type", "fill_device_code").put("document", id)
                .put("code", code).toString())
        }

        private fun refresh() {
            if (!HookRuntime.enabled(Feature.HUT_BALANCE) && card == null) return
            val request = ++generation
            card?.querying()
            query.query { result ->
                if (request != generation) return@query
                HookRuntime.hit(HookPoint.BALANCE)
                card?.update(result)
            }
        }
    }

    fun install(script: String, loader: ClassLoader, application: Application) {
        val balanceQuery = HutBalanceQuery(loader)
        val deviceCodes = DeviceCodeStore(application)
        val screens = mutableMapOf<Activity, WaterScreen>()
        val observedClients = mutableSetOf<Method>()
        fun screen(view: WebView): WaterScreen? {
            val activity = view.context.activity() ?: return null
            return screens.getOrPut(activity) { WaterScreen(activity, balanceQuery, deviceCodes) }
        }
        fun observeNavigation(view: WebView) {
            val method = view.webViewClient.javaClass.getMethod("onPageStarted", WebView::class.java,
                String::class.java, Bitmap::class.java)
            if (!observedClients.add(method)) return
            XposedBridge.hookMethod(method, afterMethod { call ->
                val source = call.args[0] as WebView
                val document = XposedHelpers.getAdditionalInstanceField(source, INSTALLED) as? DocumentState ?: return@afterMethod
                document.id = null
                val owner = source.context.activity() ?: return@afterMethod
                screens[owner]?.navigating(source)
                if (!isWaterPage(call.args[1] as? String)) {
                    screens[owner]?.takeIf { it.view === source }?.exit()
                }
            })
        }

        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { screens[activity]?.resume() }
            override fun onActivityStopped(activity: Activity) { screens[activity]?.exit() }
            override fun onActivityDestroyed(activity: Activity) { screens.remove(activity)?.exit() }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })

        val beforeNavigation = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val view = param.thisObject as WebView
                if (isWaterPage(param.args.firstOrNull() as? String)) HookRuntime.hit(HookPoint.WEB)
                val installed = XposedHelpers.getAdditionalInstanceField(view, INSTALLED)
                if (installed == false) return
                observeNavigation(view)
                if (installed is DocumentState) return
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) ||
                    !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    XposedHelpers.setAdditionalInstanceField(view, INSTALLED, false)
                    HookRuntime.error(HookPoint.WEB, UnsupportedOperationException())
                    hookLog("系统 WebView 缺少热水页面监听能力", ModuleLogLevel.WARN)
                    return
                }
                val document = DocumentState()
                WebViewCompat.addWebMessageListener(view, "HutWaterMonitor", origins) { source, message, origin, mainFrame, proxy ->
                    if (!mainFrame || origin.toString().trimEnd('/') != ORIGIN ||
                        message.type != WebMessageCompat.TYPE_STRING || !isWaterPage(source.url)) return@addWebMessageListener
                    val parts = message.data?.split(' ') ?: return@addWebMessageListener
                    if (parts.size != 2) return@addWebMessageListener
                    val current = screen(source) ?: return@addWebMessageListener
                    when (parts[0]) {
                        "page" -> {
                            document.id = parts[1]
                            current.page(source, parts[1], proxy)
                        }
                        "filled" -> {
                            val id = document.id ?: return@addWebMessageListener
                            if (parts[1].startsWith("$id-")) HookRuntime.hit(HookPoint.DEVICE_CODE)
                        }
                        "start", "end" -> {
                            val id = document.id ?: return@addWebMessageListener
                            if (!parts[1].startsWith("$id-")) return@addWebMessageListener
                            HookRuntime.hit(HookPoint.RESULT)
                            current.event(source, if (parts[0] == "start") ShowerEvent.START else ShowerEvent.END)
                        }
                    }
                }
                WebViewCompat.addDocumentStartJavaScript(view, script, origins)
                HookRuntime.installed(HookPoint.RESULT)
                HookRuntime.installed(HookPoint.BALANCE)
                HookRuntime.installed(HookPoint.DEVICE_CODE)
                XposedHelpers.setAdditionalInstanceField(view, INSTALLED, document)
            }
        }
        for (method in listOf("loadUrl", "postUrl", "loadData", "loadDataWithBaseURL", "restoreState", "reload")) {
            XposedBridge.hookAllMethods(WebView::class.java, method, beforeNavigation)
        }
        HookRuntime.installed(HookPoint.WEB)
        hookLog("HUT 热水页面监听已就绪")
    }

    private fun Context.activity(): Activity? {
        var current = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun isWaterPage(url: String?): Boolean {
        if (url == null) return false
        val uri = Uri.parse(url)
        return uri.scheme == "https" && uri.host == "v8mobile.hut.edu.cn" &&
            (uri.path?.startsWith("/boiling/") == true || uri.path?.startsWith("/waterpage/") == true)
    }
}
