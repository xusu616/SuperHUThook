package dev.xvsu.hutwatch

import android.app.Application
import android.content.Context
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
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
        val hutProcess = param.packageName == HUT &&
            (param.processName == HUT || param.processName.startsWith("$HUT:unimp"))
        val superProcess = param.packageName == SUPER_HUT && param.processName == SUPER_HUT
        if (!hutProcess && !superProcess) return
        XposedHelpers.findAndHookMethod(Application::class.java, "attach", Context::class.java, afterMethod { call ->
            val application = call.thisObject as Application
            ModuleLogger.destination = { _, message -> XposedBridge.log(message) }
            HookRuntime.initialize(application)
            installHooks(param, application)
        })
    }

    private fun installHooks(param: XC_LoadPackage.LoadPackageParam, application: Application) {
        when (param.packageName) {
            HUT -> {
                if (param.processName.startsWith("$HUT:unimp")) {
                    install(HookPoint.WEEX) { WeexStartupHook.install(param.classLoader) }
                    val slot = param.processName.removePrefix("$HUT:unimp").toIntOrNull()
                    if (slot != null) install(HookPoint.THEME_RECREATION) {
                        HutThemeLifecycleHook.install(param.classLoader, slot)
                    }
                }
                ZipFile(modulePath).use { apk ->
                    fun asset(name: String) = apk.getInputStream(apk.getEntry("assets/$name")).bufferedReader().use { it.readText() }
                    install(HookPoint.APPEARANCE) {
                        HutAppearance(application, asset("hut-appearance.js"), param.classLoader).install()
                    }
                    install(HookPoint.PROFILE_AVATAR) {
                        HutAvatarHook.install(param.classLoader, asset("hut-profile-avatar.js"))
                    }
                    install(HookPoint.WEB) { HutWebHook.install(asset("hut-water.js"), param.classLoader, application) }
                }
            }
            SUPER_HUT -> install(HookPoint.FLUTTER) { FlutterHook.install(param.classLoader) }
        }
    }

    private fun install(point: HookPoint, action: () -> Unit) {
        try {
            action()
        } catch (error: ReflectiveOperationException) {
            HookRuntime.error(point, error)
            hookLog("${point.title} 适配失败 ${error.javaClass.simpleName}", ModuleLogLevel.ERROR)
        } catch (error: LinkageError) {
            HookRuntime.error(point, error)
            hookLog("${point.title} 适配失败 ${error.javaClass.simpleName}", ModuleLogLevel.ERROR)
        }
    }
}

internal fun afterMethod(action: (XC_MethodHook.MethodHookParam) -> Unit) = object : XC_MethodHook() {
    override fun afterHookedMethod(param: MethodHookParam) {
        if (!param.hasThrowable()) action(param)
    }
}
