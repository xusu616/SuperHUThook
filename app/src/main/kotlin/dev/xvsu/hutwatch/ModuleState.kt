package dev.xvsu.hutwatch

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

internal val stateUri: Uri = Uri.parse("content://dev.xvsu.hutwatch.state")

internal enum class Feature(val key: String, val defaultEnabled: Boolean = true) {
    START("start_alert"), END("end_alert"), WEEX("weex_fix"), HUT_BALANCE("hut_balance"),
    AUTO_DEVICE_CODE("auto_device_code", false), HUT_NIGHT("hut_night"),
    DISABLE_SERVICE_REFRESH("disable_service_refresh", false)
}

internal enum class HookPoint(val id: String, val host: String, val title: String, val method: String) {
    WEB("web", HUT, "热水网页", "WebView.loadUrl / postUrl / loadData / loadDataWithBaseURL / restoreState / reload\nWebViewClient.onPageStarted"),
    RESULT("result", HUT, "启停结果", "WebMessageListener.onPostMessage"),
    BALANCE("balance", HUT, "学校余额", "GET /homezzdx/openHomePage"),
    DEVICE_CODE("device_code", HUT, "设备码填入", "JavaScriptReplyProxy.postMessage → #code1 … #code6"),
    APPEARANCE("appearance", HUT, "背景与夜间外观", "Activity.onResume / ViewTreeObserver.onGlobalLayout / WebViewClient.onPageFinished"),
    PROFILE_AVATAR("profile_avatar", HUT, "个人信息头像", "WXSDKInstance.render → 读取个人信息、上传并保存头像"),
    THEME_RECREATION("theme_recreation", HUT, "日夜切换重建", "DCUniMPActivity.uniMPServerCallBack"),
    FLUTTER("flutter", SUPER_HUT, "热水语义", "AccessibilityBridge.updateSemantics\nAccessibilityChannel.onAndroidAccessibilityDisabled"),
    WEEX("weex", HUT, "小程序启动", "WXBridgeManager.restart")
}

internal fun Context.modulePreferences() = getSharedPreferences("module_state", Context.MODE_PRIVATE)

/** A URI grant also makes this provider visible to Android 11+ host packages. */
internal fun Context.grantHostAccess() {
    for (host in listOf(HUT, SUPER_HUT)) {
        try {
            packageManager.getApplicationInfo(host, 0)
            grantUriPermission(host, stateUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: PackageManager.NameNotFoundException) {
            // The host can be installed after the module.
        }
    }
}

internal data class HookRecord(
    val point: HookPoint,
    val installedAt: Long,
    val hits: Long,
    val lastHitAt: Long,
    val error: String?
)

internal fun Context.hookRecords(): List<HookRecord> {
    val prefs = modulePreferences()
    return HookPoint.entries.map { point ->
        HookRecord(point, prefs.getLong("${point.id}.installed", 0),
            prefs.getLong("${point.id}.hits", 0), prefs.getLong("${point.id}.lastHit", 0),
            prefs.getString("${point.id}.error", null))
    }
}
