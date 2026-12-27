package dev.xvsu.hutwatch

import android.webkit.WebView
import android.widget.TextView
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference

internal object HutWebHook {
    private const val ORIGIN = "https://v8mobile.hut.edu.cn"
    private val origins = setOf(ORIGIN)
    private const val INSTALLED = "hutwatch.webObserver"

    fun install(script: String) {
        val beforeNavigation = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val view = param.thisObject as WebView
                val url = param.args.firstOrNull() as? String
                if (url?.startsWith("$ORIGIN/boiling/") == true) HookRuntime.hit(HookPoint.WEB)
                if (XposedHelpers.getAdditionalInstanceField(view, INSTALLED) == true) return
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    XposedHelpers.setAdditionalInstanceField(view, INSTALLED, true)
                    hookLog("系统 WebView 缺少文档起始脚本支持")
                    HookRuntime.error(HookPoint.WEB, UnsupportedOperationException())
                    return
                }
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    XposedHelpers.setAdditionalInstanceField(view, INSTALLED, true)
                    hookLog("系统 WebView 缺少来源限定消息支持")
                    HookRuntime.error(HookPoint.WEB, UnsupportedOperationException())
                    return
                }
                var currentRequest: String? = null
                var amountView = WeakReference<TextView>(null)
                WebViewCompat.addWebMessageListener(view, "HutWaterMonitor", origins) { source, message, origin, _, reply ->
                    if (origin.toString().trimEnd('/') != ORIGIN) return@addWebMessageListener
                    if (message.type != WebMessageCompat.TYPE_STRING) return@addWebMessageListener
                    val data = message.data ?: return@addWebMessageListener
                    val parts = data.split(' ')
                    if (parts.size !in 2..3) return@addWebMessageListener
                    when (parts[0]) {
                        "start", "end" -> if (parts.size == 2) {
                            val event = if (parts[0] == "start") ShowerEvent.START else ShowerEvent.END
                            HookRuntime.hit(HookPoint.RESULT)
                            if (!HookRuntime.enabled(event)) return@addWebMessageListener
                            currentRequest = parts[1]
                            amountView = WeakReference(WarningPanel.show(source, Alert(event, null), queryingBalance = true))
                            reply.postMessage("query " + parts[1])
                        }
                        "balance" -> if (parts.size == 3 && parts[1] == currentRequest) {
                            HookRuntime.hit(HookPoint.BALANCE)
                            val amount = parts[2].takeIf(amountPattern::matches)
                            amountView.get()?.text = WarningPanel.balanceText(amount, fresh = true)
                        }
                    }
                }
                WebViewCompat.addDocumentStartJavaScript(view, script, origins)
                HookRuntime.installed(HookPoint.RESULT)
                HookRuntime.installed(HookPoint.BALANCE)
                XposedHelpers.setAdditionalInstanceField(view, INSTALLED, true)
            }
        }
        HookRuntime.installed(HookPoint.WEB)
        for (method in listOf("loadUrl", "postUrl", "loadData", "loadDataWithBaseURL", "restoreState")) {
            XposedBridge.hookAllMethods(WebView::class.java, method, beforeNavigation)
        }
        hookLog("HUT 热水页面监听已就绪")
    }
}
