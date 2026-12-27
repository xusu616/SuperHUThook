package dev.xvsu.hutwatch

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

internal object HookRuntime {
    private lateinit var context: Context
    private val reports = Executors.newSingleThreadExecutor()
    @Volatile private var settings: Bundle? = null

    fun initialize(host: Context) {
        context = host
        reload()
        context.contentResolver.registerContentObserver(stateUri.buildUpon().appendPath("settings").build(),
            false, object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { reload() }
            })
    }

    private fun reload() {
        try {
            settings = context.contentResolver.call(stateUri, "settings", null, null)
        } catch (error: IllegalArgumentException) {
            unavailable(error)
        } catch (error: SecurityException) {
            unavailable(error)
        }
    }

    private fun unavailable(error: RuntimeException) {
        settings = null
        hookLog("无法读取模块开关，请检查应用隐藏设置。原因 ${error.javaClass.simpleName}")
    }

    fun enabled(feature: Feature) = settings?.getBoolean(feature.key) == true
    fun enabled(event: ShowerEvent) = enabled(if (event == ShowerEvent.START) Feature.START else Feature.END)

    fun installed(point: HookPoint) = report(point, "installed")
    fun hit(point: HookPoint) = report(point, "hit")
    fun error(point: HookPoint, error: Throwable) = report(point, "error", error.javaClass.simpleName)

    private fun report(point: HookPoint, stage: String, error: String? = null) {
        reports.execute {
            val values = Bundle().apply { putString("stage", stage); putString("error", error) }
            try {
                context.contentResolver.call(stateUri, "report", point.id, values)
            } catch (error: IllegalArgumentException) {
                hookLog("Hook 状态未能写入模块 ${error.javaClass.simpleName}")
            } catch (error: SecurityException) {
                hookLog("Hook 状态写入被拒绝 ${error.javaClass.simpleName}")
            }
        }
    }
}
