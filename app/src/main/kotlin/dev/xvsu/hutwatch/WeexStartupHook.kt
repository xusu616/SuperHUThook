package dev.xvsu.hutwatch

import android.os.Handler
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/** The bundled SDK loads weexcore asynchronously, but can reset it from Activity.onCreate. */
internal object WeexStartupHook {
    fun install(loader: ClassLoader) {
        val engine = XposedHelpers.findClass("com.taobao.weex.WXSDKEngine", loader)
        val bridge = XposedHelpers.findClass("com.taobao.weex.bridge.WXBridgeManager", loader)
        val restart = bridge.getDeclaredMethod("restart")
        val nativeReady = engine.getDeclaredMethod("isSoInitialized")
        val initStarted = XposedHelpers.findField(engine, "mIsInit")
        val jsHandler = XposedHelpers.findField(bridge, "mJSHandler")

        XposedBridge.hookMethod(restart, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                HookRuntime.hit(HookPoint.WEEX)
                if (!HookRuntime.enabled(Feature.WEEX)) return
                if (!initStarted.getBoolean(null) || nativeReady.invoke(null) == true) return
                val instance = param.thisObject
                val handler = jsHandler.get(instance) as Handler
                // The SDK's doInitWeexSdkInternal task is already on this queue.
                // Calling the original bypasses this hook and preserves actual loader failures.
                val accepted = handler.post {
                    XposedBridge.invokeOriginalMethod(restart, instance, emptyArray())
                }
                if (accepted) {
                    param.result = null
                    hookLog("Weex 重启已排到原生库加载任务之后")
                }
            }
        })
        HookRuntime.installed(HookPoint.WEEX)
        hookLog("Weex 启动顺序修复已就绪")
    }
}
