package dev.xvsu.hutwatch

import android.webkit.CookieManager
import android.os.Handler
import android.os.Looper
import de.robv.android.xposed.XposedHelpers
import org.jsoup.Jsoup
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.Executors

internal sealed interface HutBalanceResult {
    data class Available(val amount: String) : HutBalanceResult
    data object LoginRequired : HutBalanceResult
    data object Unavailable : HutBalanceResult
}

/** Uses the same current idToken that H5Activity adds to its school requests. */
internal class HutBalanceQuery(loader: ClassLoader) {
    private val tokenField = XposedHelpers.findField(
        XposedHelpers.findClass("supwisdom.p91", loader), "x")
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun query(callback: (HutBalanceResult) -> Unit) {
        val token = tokenField.get(null) as String?
        if (token.isNullOrBlank()) {
            callback(HutBalanceResult.LoginRequired)
            return
        }
        val cookie = CookieManager.getInstance().getCookie("https://v8mobile.hut.edu.cn")
        worker.execute {
            val result = request(token, cookie)
            main.post { callback(result) }
        }
    }

    private fun request(token: String, cookie: String?): HutBalanceResult {
        val encoded = URLEncoder.encode(token, Charsets.UTF_8.name())
        val connection = URI("https://v8mobile.hut.edu.cn/homezzdx/openHomePage?X-Id-Token=$encoded")
            .toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("X-Id-Token", token)
            if (cookie != null) connection.setRequestProperty("Cookie", cookie)
            val status = connection.responseCode
            if (status in 300..399 || status == 401 || status == 403) return HutBalanceResult.LoginRequired
            if (status !in 200..299) {
                hookLog("学校余额接口返回 HTTP $status", ModuleLogLevel.WARN)
                return HutBalanceResult.Unavailable
            }
            val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val amount = parseSchoolBalance(html) ?: return HutBalanceResult.Unavailable
            return HutBalanceResult.Available(amount)
        } catch (error: IOException) {
            hookLog("学校余额查询失败 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
            return HutBalanceResult.Unavailable
        } finally {
            connection.disconnect()
        }
    }
}

internal fun parseSchoolBalance(html: String): String? {
    val label = Jsoup.parse(html).selectFirst("span[name=showbalanceid]")?.text() ?: return null
    val match = Regex("""(?:主钱包余额\s*[:：]\s*)?[￥¥]?\s*(-?\d{1,9}(?:\.\d{1,2})?)\s*元?""")
        .matchEntire(label.trim())
    return match?.groupValues?.get(1)
}
