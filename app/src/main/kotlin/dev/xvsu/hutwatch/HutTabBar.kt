package dev.xvsu.hutwatch

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Field
import java.util.WeakHashMap

internal class HutTabBar(private val loader: ClassLoader) {
    private val active = WeakHashMap<ViewGroup, Boolean>()
    private val darkFills = WeakHashMap<Drawable, Boolean>()
    private val originalFilters = WeakHashMap<ImageView, ColorFilter?>()
    private val serviceFrames = WeakHashMap<View, Boolean>()
    private val darkPaint = Paint().apply { color = 0xFF202124.toInt() }
    private val invert = ColorMatrixColorFilter(floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    ))
    private val barClass by lazy { loader.loadClass("supwisdom.pv") }
    private lateinit var stripField: Field
    private lateinit var selectedField: Field
    private lateinit var itemsField: Field
    private var colorsInstalled = false

    fun install() {
        try {
            stripField = barClass.getField("b")
            selectedField = barClass.getField("o")
            itemsField = barClass.getField("r")
            installTabColors()
            installServiceRefresh()
        } catch (error: ReflectiveOperationException) {
            HookRuntime.error(HookPoint.APPEARANCE, error)
            hookLog("当前智慧工大版本的底栏或刷新容器无法适配", ModuleLogLevel.WARN)
        }
    }

    private fun installTabColors() {
        val fill = loader.loadClass("supwisdom.pv\$e")
        val updates = listOf(barClass.getMethod("e"), barClass.getMethod("f"))
        XposedBridge.hookMethod(fill.getMethod("draw", Canvas::class.java), object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val drawable = param.thisObject as Drawable
                if (darkFills[drawable] != true) return
                (param.args[0] as Canvas).drawRect(drawable.bounds, darkPaint)
                param.result = null
            }
        })
        // e() redraws the strip, f() changes the active icon and text colors.
        for (method in updates) {
            XposedBridge.hookMethod(method, afterMethod { call ->
                val bar = call.thisObject as ViewGroup
                if (active[bar] == true) update(bar, true)
            })
        }
        colorsInstalled = true
    }

    private fun installServiceRefresh() {
        val tabs = loader.loadClass("io.dcloud.common.core.ui.TabBarWebview")
        val frame = loader.loadClass("io.dcloud.common.core.ui.b")
        val barField = tabs.getField("mTabBar")
        val mainView = frame.getMethod("obtainMainView")
        XposedBridge.hookMethod(tabs.getMethod("tabItemActive", frame), afterMethod { call ->
            val item = call.args[0] ?: return@afterMethod
            val bar = barField.get(call.thisObject) as ViewGroup
            val index = selectedIndex(bar) ?: return@afterMethod
            val tab = items(bar).getOrNull(index) as? View ?: return@afterMethod
            val title = tab.findViewById<TextView>(id(tab, "tabTV"))?.text
            serviceFrames[mainView.invoke(item) as View] = title?.toString() == "服务中心"
        })
        val refresh = loader.loadClass("io.dcloud.common.adapter.ui.fresh.PullToRefreshBase")
        val methods = listOf(refresh.getMethod("isPullRefreshEnabled"), refresh.getMethod("isPullLoadEnabled"))
        for (method in methods) XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!HookRuntime.enabled(Feature.DISABLE_SERVICE_REFRESH)) return
                var view = param.thisObject as View
                while (true) {
                    if (serviceFrames[view] == true) {
                        param.result = false
                        return
                    }
                    view = view.parent as? View ?: return
                }
            }
        })
    }

    fun isBar(view: View): Boolean = colorsInstalled && view.javaClass === barClass

    fun update(view: View, dark: Boolean) {
        if (view !is ViewGroup || !isBar(view)) return
        val strip = stripField.get(view) as? View ?: return
        val fill = strip.background
        if (dark) active[view] = true else active.remove(view)
        if (fill != null && (darkFills[fill] == true) != dark) {
            if (dark) darkFills[fill] = true else darkFills.remove(fill)
            fill.invalidateSelf()
        }
        val selected = selectedIndex(view) ?: return
        val iconId = id(view, "tabIV")
        for ((index, item) in items(view).withIndex()) {
            val icon = (item as? View)?.findViewById<ImageView>(iconId) ?: continue
            if (dark && index != selected) {
                if (!originalFilters.containsKey(icon)) originalFilters[icon] = icon.colorFilter
                if (icon.colorFilter !== invert) icon.colorFilter = invert
            } else if (originalFilters.containsKey(icon)) {
                if (icon.colorFilter === invert) icon.colorFilter = originalFilters[icon]
                originalFilters.remove(icon)
            }
        }
    }

    private fun selectedIndex(bar: ViewGroup) = (selectedField.get(bar) as? String)?.toIntOrNull()
    private fun items(bar: ViewGroup) = (itemsField.get(bar) as? List<*>).orEmpty()
    @Suppress("DiscouragedApi")
    private fun id(view: View, name: String) = view.resources.getIdentifier(name, "id", HUT)
}
