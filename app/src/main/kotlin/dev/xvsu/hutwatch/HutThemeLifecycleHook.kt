package dev.xvsu.hutwatch

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Bundle
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

internal object HutThemeLifecycleHook {
    fun install(loader: ClassLoader, slot: Int) {
        val activity = loader.loadClass("io.dcloud.feature.sdk.multi.DCUniMPActivity$slot")
        val callback = activity.getMethod("uniMPServerCallBack", String::class.java, Bundle::class.java)
        XposedBridge.hookMethod(callback, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (param.args[0] != "uni_oncloseapp") return
                val current = param.thisObject as Activity
                if (current.isChangingConfigurations &&
                    current.changingConfigurations and ActivityInfo.CONFIG_UI_MODE != 0) {
                    // DCloud handles this as a real close and clears the running page after a delay.
                    // A theme recreation must leave the host's running mini-app registration in place.
                    param.result = null
                    HookRuntime.hit(HookPoint.THEME_RECREATION)
                }
            }
        })
        HookRuntime.installed(HookPoint.THEME_RECREATION)
    }
}
