package dev.xvsu.hutwatch

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.zip.ZipFile

internal const val HUT = "com.supwisdom.hut"
internal const val SUPER_HUT = "com.zhiquxy.rice"

class HookEntry : IXposedHookLoadPackage, IXposedHookZygoteInit {
    private lateinit var modulePath: String

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        modulePath = startupParam.modulePath
    }

    override fun handleLoadPackage(param: XC_LoadPackage.LoadPackageParam) {
        when (param.packageName) {
            HUT -> {
                if (param.processName.startsWith("$HUT:unimp")) {
                    WeexStartupHook.install(param.classLoader)
                }
                val script = ZipFile(modulePath).use { apk ->
                    apk.getInputStream(apk.getEntry("assets/hut-water.js")).bufferedReader().use { it.readText() }
                }
                HutWebHook.install(script)
            }
            SUPER_HUT -> if (param.processName == SUPER_HUT) FlutterHook.install(param.classLoader)
        }
    }
}

internal fun afterMethod(action: (XC_MethodHook.MethodHookParam) -> Unit) = object : XC_MethodHook() {
    override fun afterHookedMethod(param: MethodHookParam) {
        if (!param.hasThrowable()) action(param)
    }
}

internal fun hookLog(message: String) = XposedBridge.log("${BuildConfig.MODULE_NAME} | $message")
