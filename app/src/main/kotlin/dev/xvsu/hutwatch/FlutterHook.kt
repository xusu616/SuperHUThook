package dev.xvsu.hutwatch

import android.view.View
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.nio.ByteBuffer

internal object FlutterHook {
    fun install(loader: ClassLoader) {
        val bridge = XposedHelpers.findClassIfExists("io.flutter.view.AccessibilityBridge", loader)
        val node = XposedHelpers.findClassIfExists("io.flutter.view.AccessibilityBridge\$SemanticsNode", loader)
        val channel = XposedHelpers.findClassIfExists("io.flutter.embedding.engine.systemchannels.AccessibilityChannel", loader)
        if (bridge == null || node == null || channel == null) {
            HookRuntime.error(HookPoint.FLUTTER, ClassNotFoundException())
            hookLog("此 Flutter 版本缺少已适配的语义桥", ModuleLogLevel.ERROR)
            return
        }

        // Resolve the embedding ABI once, before installing any callbacks.
        val treeField = XposedHelpers.findField(bridge, "flutterSemanticsTree")
        val rootViewField = XposedHelpers.findField(bridge, "rootAccessibilityView")
        val labelField = XposedHelpers.findField(node, "label")
        val update = bridge.getDeclaredMethod("updateSemantics", ByteBuffer::class.java,
            Array<String>::class.java, Array<ByteBuffer>::class.java)
        val disabled = channel.getDeclaredMethod("onAndroidAccessibilityDisabled")
        val enable = channel.getDeclaredMethod("onAndroidAccessibilityEnabled")

        XposedBridge.hookMethod(update, afterMethod { call ->
            val instance = call.thisObject
            val state = XposedHelpers.getAdditionalInstanceField(instance, "hutwatch.alerts") as? FlutterAlerts
            val changes = call.args[1] as Array<*>
            if (state?.hasVisibleAlert != true && changes.none { label ->
                    label is String && label.lineSequence().any { ShowerEvent.fromLabel(it) != null }
                }) return@afterMethod

            // The bridge has already applied this delta and pruned removed nodes.
            val tree = treeField.get(instance) as Map<*, *>
            val labels = buildMap {
                for ((id, item) in tree) {
                    val label = labelField.get(item) as? String ?: continue
                    put(id as Int, label)
                }
            }
            val tracker = state ?: FlutterAlerts().also {
                XposedHelpers.setAdditionalInstanceField(instance, "hutwatch.alerts", it)
            }
            val view = rootViewField.get(instance) as View
            for (alert in tracker.update(labels)) {
                HookRuntime.hit(HookPoint.FLUTTER)
                if (HookRuntime.enabled(alert.event)) WarningPanel.show(view, alert)
            }
        })

        // The bridge checks the system setting at attachment and when a service changes.
        // Its enabled callback only requests semantics on this Flutter engine.
        XposedBridge.hookMethod(disabled, afterMethod { call -> enable.invoke(call.thisObject) })
        HookRuntime.installed(HookPoint.FLUTTER)
        hookLog("SuperHUT 热水语义监听已就绪")
    }
}
