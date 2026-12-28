package dev.xvsu.hutwatch

import android.net.Uri
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

internal fun isHutProfileScript(source: String?): Boolean {
    val path = source?.let { Uri.parse(it).path } ?: return false
    return path == "pages/myInfo/myInfo.js" || path.endsWith("/pages/myInfo/myInfo.js")
}

internal object HutAvatarHook {
    private const val PICKER = ",_clickIndex:function(e){"
    private const val PERMISSIONS = ",getAndriodPermissions:function("
    private const val PORTRAIT = """a=o?"".concat(r,"&imageUrl=").concat(o):r"""
    private const val ENCODED_PORTRAIT = """a=o?r+"&imageUrl="+encodeURIComponent(o):r"""

    fun install(loader: ClassLoader, pickerFactory: String) {
        val instance = loader.loadClass("com.taobao.weex.WXSDKInstance")
        val strategy = loader.loadClass("com.taobao.weex.common.WXRenderStrategy")
        val bundleUrl = instance.getMethod("getBundleUrl")
        val render = instance.getMethod("render", String::class.java, String::class.java,
            Map::class.java, String::class.java, strategy)
        XposedBridge.hookMethod(render, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!isHutProfileScript(bundleUrl.invoke(param.thisObject) as? String)) return
                val code = param.args[1] as? String ?: return
                val patched = patch(code, pickerFactory)
                if (patched == null) {
                    hookLog("个人信息脚本与当前头像适配版本不一致", ModuleLogLevel.WARN)
                    return
                }
                param.args[1] = patched
                HookRuntime.hit(HookPoint.PROFILE_AVATAR)
            }
        })
        HookRuntime.installed(HookPoint.PROFILE_AVATAR)
    }

    internal fun patch(code: String, pickerFactory: String): String? {
        val start = code.indexOf(PICKER)
        if (start < 0 || PORTRAIT !in code) return null
        val end = code.indexOf(PERMISSIONS, start + PICKER.length)
        if (end < 0) return null
        val stock = code.substring(start, end)
        if (listOf("uni.chooseImage(", "(0,u.uploadPic)(", "(0,u.savePic)(", "a.default.myServiceBase").any { it !in stock })
            return null
        // Keep the stock server calls and permissions. The same configured base also loads the saved image.
        val picker = ",_clickIndex:($pickerFactory)(u,s.BaseUrl,i.transStandUrl)"
        return code.replaceRange(start, end, picker).replace(PORTRAIT, ENCODED_PORTRAIT)
    }
}
