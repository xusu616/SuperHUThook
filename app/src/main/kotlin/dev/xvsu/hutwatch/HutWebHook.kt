package dev.xvsu.hutwatch

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

internal object HutWebHook {
    private const val ORIGIN = "https://v8mobile.hut.edu.cn"
    private val origins = setOf(ORIGIN)
    private const val INSTALLED = "hutwatch.webObserver"

    private class WebSession {
        var request: String? = null
        var notice: PopupNotice? = null
    }

    fun install(script: String, loader: ClassLoader) {
        val balanceQuery = HutBalanceQuery(loader)
        val beforeNavigation = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val view = param.thisObject as WebView
                val url = param.args.firstOrNull() as? String
                if (isWaterPage(url)) HookRuntime.hit(HookPoint.WEB)
                val installed = XposedHelpers.getAdditionalInstanceField(view, INSTALLED)
                if (installed is WebSession) {
                    installed.request = null
                    installed.notice?.dismiss()
                    return
                }
                if (installed == false) return
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) ||
                    !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    XposedHelpers.setAdditionalInstanceField(view, INSTALLED, false)
                    HookRuntime.error(HookPoint.WEB, UnsupportedOperationException())
                    hookLog("系统 WebView 缺少热水页面监听能力")
                    return
                }
                val session = WebSession()
                fun query(source: WebView, id: String, entry: Boolean) {
                    balanceQuery.query(source) balanceResult@ { result ->
                        if (session.request != id || !source.isAttachedToWindow || !isWaterPage(source.url)) return@balanceResult
                        HookRuntime.hit(HookPoint.BALANCE)
                        when (result) {
                            is HutBalanceResult.Available -> {
                                if (entry || session.notice?.isShowing != true) {
                                    session.notice = WarningPanel.showBalance(source, result.amount)
                                } else {
                                    session.notice?.updateBalance(WarningPanel.balanceText(result.amount, fresh = true))
                                }
                            }
                            else -> if (entry) {
                                session.notice = WarningPanel.showBalanceFailure(source, result)
                            } else {
                                session.notice?.updateBalance(WarningPanel.balanceText(null, fresh = true))
                            }
                        }
                    }
                }
                WebViewCompat.addWebMessageListener(view, "HutWaterMonitor", origins) { source, message, origin, mainFrame, _ ->
                    if (origin.toString().trimEnd('/') != ORIGIN || message.type != WebMessageCompat.TYPE_STRING) {
                        return@addWebMessageListener
                    }
                    val parts = message.data?.split(' ') ?: return@addWebMessageListener
                    if (parts.size != 2 || !isWaterPage(source.url)) return@addWebMessageListener
                    val id = parts[1]
                    when (parts[0]) {
                        "page" -> if (mainFrame) {
                            session.request = id
                            if (HookRuntime.enabled(Feature.HUT_BALANCE)) query(source, id, entry = true)
                        }
                        "start", "end" -> {
                            val event = if (parts[0] == "start") ShowerEvent.START else ShowerEvent.END
                            HookRuntime.hit(HookPoint.RESULT)
                            if (!HookRuntime.enabled(event)) return@addWebMessageListener
                            session.request = id
                            session.notice = WarningPanel.show(source, Alert(event, null), queryingBalance = true)
                            query(source, id, entry = false)
                        }
                    }
                }
                WebViewCompat.addDocumentStartJavaScript(view, script, origins)
                HookRuntime.installed(HookPoint.RESULT)
                HookRuntime.installed(HookPoint.BALANCE)
                XposedHelpers.setAdditionalInstanceField(view, INSTALLED, session)
            }
        }
        for (method in listOf("loadUrl", "postUrl", "loadData", "loadDataWithBaseURL", "restoreState", "reload")) {
            XposedBridge.hookAllMethods(WebView::class.java, method, beforeNavigation)
        }
        HookRuntime.installed(HookPoint.WEB)
        hookLog("HUT 热水页面监听已就绪")
    }

    private fun isWaterPage(url: String?): Boolean {
        if (url == null) return false
        val uri = Uri.parse(url)
        return uri.scheme == "https" && uri.host == "v8mobile.hut.edu.cn" &&
            (uri.path?.startsWith("/boiling/") == true || uri.path?.startsWith("/waterpage/") == true)
    }
}
