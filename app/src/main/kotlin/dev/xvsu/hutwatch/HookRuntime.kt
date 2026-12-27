package dev.xvsu.hutwatch

import android.app.Activity
import android.app.Application
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.CopyOnWriteArraySet

internal object HookRuntime {
    private lateinit var context: Application
    private val reports = Executors.newSingleThreadExecutor()
    private val installedPoints = CopyOnWriteArraySet<HookPoint>()
    private var observing = false
    @Volatile private var settings: Bundle? = null
    private var appearanceChanged: ((Bundle?) -> Unit)? = null

    fun observeAppearance(listener: (Bundle?) -> Unit) {
        appearanceChanged = listener
        listener(settings)
    }

    fun initialize(host: Application) {
        context = host
        restoreAccess()
        context.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                restoreAccess()
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    private fun restoreAccess() {
        reload()
        if (settings == null || observing) return
        try {
            context.contentResolver.registerContentObserver(stateUri.buildUpon().appendPath("settings").build(),
                false, object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) { reload() }
                })
            observing = true
            for (point in installedPoints) report(point, "installed")
        } catch (error: SecurityException) {
            unavailable(error)
        }
    }

    private fun reload() {
        try {
            settings = context.contentResolver.call(stateUri, "settings", null, null)
            settings?.getString(LOG_LEVEL)?.let { ModuleLogger.level = ModuleLogLevel.valueOf(it) }
            appearanceChanged?.invoke(settings)
        } catch (error: IllegalArgumentException) {
            unavailable(error)
        } catch (error: SecurityException) {
            unavailable(error)
        }
    }

    private fun unavailable(error: RuntimeException) {
        settings = null
        appearanceChanged?.invoke(null)
        hookLog("无法读取模块开关，请检查应用隐藏设置。原因 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
    }

    fun enabled(feature: Feature) = settings?.getBoolean(feature.key) == true
    fun enabled(event: ShowerEvent) = enabled(if (event == ShowerEvent.START) Feature.START else Feature.END)

    fun installed(point: HookPoint) {
        installedPoints.add(point)
        report(point, "installed")
    }
    fun hit(point: HookPoint) {
        hookLog("Hook 触发 ${point.title}", ModuleLogLevel.DEBUG)
        report(point, "hit")
    }
    fun error(point: HookPoint, error: Throwable) = report(point, "error", error.javaClass.simpleName)

    private fun report(point: HookPoint, stage: String, error: String? = null) {
        reports.execute {
            if (settings == null) return@execute
            val values = Bundle().apply { putString("stage", stage); putString("error", error) }
            try {
                context.contentResolver.call(stateUri, "report", point.id, values)
            } catch (error: IllegalArgumentException) {
                hookLog("Hook 状态未能写入模块 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
            } catch (error: SecurityException) {
                hookLog("Hook 状态写入被拒绝 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
            }
        }
    }
}
