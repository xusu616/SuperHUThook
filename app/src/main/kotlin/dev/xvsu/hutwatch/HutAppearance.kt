package dev.xvsu.hutwatch

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import java.io.IOException
import java.util.concurrent.Executors

internal class HutAppearance(private val app: Application, script: String, loader: ClassLoader) : Application.ActivityLifecycleCallbacks,
    ComponentCallbacks {
    private val web = HutWebAppearance(script)
    private val tabs = HutTabBar(loader)
    private val profiles = HutProfileAppearance(loader)
    private val screens = mutableMapOf<Activity, HutPageSurface>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var selected: String? = null
    private var bitmap: Bitmap? = null
    private var loading = false
    private var generation = 0
    private var nightEnabled = false
    private var opacity = DEFAULT_OPACITY
    private var nightScrim = DEFAULT_NIGHT_SCRIM
    private var disableServiceRefresh = false

    fun install() {
        web.install()
        tabs.install()
        HookRuntime.observeAppearance { settings ->
            if (settings == null) return@observeAppearance
            val name = settings.getString(WALLPAPER)
            if (name != selected) {
                generation++
                selected = name
                bitmap = null
                loading = false
            }
            nightEnabled = settings.getBoolean(Feature.HUT_NIGHT.key, Feature.HUT_NIGHT.defaultEnabled)
            opacity = settings.getInt(WALLPAPER_OPACITY, DEFAULT_OPACITY)
            nightScrim = settings.getInt(WALLPAPER_NIGHT_SCRIM, DEFAULT_NIGHT_SCRIM)
            disableServiceRefresh = settings.getBoolean(Feature.DISABLE_SERVICE_REFRESH.key)
            refresh()
        }
        app.registerComponentCallbacks(this)
        app.registerActivityLifecycleCallbacks(this)
        HookRuntime.installed(HookPoint.APPEARANCE)
    }

    private fun refresh() {
        for ((activity, screen) in screens) {
            val night = nightEnabled && activity.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            screen.update(bitmap, opacity, night, if (night) nightScrim else 0, disableServiceRefresh)
        }
        val name = selected ?: return
        if (bitmap != null || loading || screens.isEmpty()) return
        loading = true
        val request = generation
        worker.execute {
            val decoded = try {
                app.contentResolver.openInputStream(wallpaperUri(name))?.use(BitmapFactory::decodeStream)
            } catch (_: IOException) {
                null // The module can replace or remove this image before the host opens it.
            } catch (_: SecurityException) {
                null
            }
            main.post {
                if (request != generation) return@post
                loading = false
                if (decoded == null) {
                    hookLog("智慧工大背景图片读取失败", ModuleLogLevel.WARN)
                } else {
                    bitmap = decoded
                    refresh()
                }
            }
        }
    }

    override fun onActivityResumed(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val previous = screens[activity]
        val screen = if (previous?.root === root) previous else {
            previous?.dispose()
            HutPageSurface(root, web, tabs, profiles).also { screens[activity] = it }
        }
        refresh()
        screen.resume()
    }

    override fun onActivityDestroyed(activity: Activity) {
        screens.remove(activity)?.dispose()
        if (screens.isEmpty() && !activity.isChangingConfigurations) {
            generation++
            loading = false
            bitmap = null
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        // Application callbacks can run before the host applies the new configuration to its Activities.
        main.post {
            refresh()
            for (screen in screens.values) screen.resume()
        }
    }
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    @Deprecated("Deprecated in Android")
    override fun onLowMemory() = Unit
}
