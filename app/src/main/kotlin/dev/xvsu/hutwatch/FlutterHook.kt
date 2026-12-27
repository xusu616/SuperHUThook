package dev.xvsu.hutwatch

import android.view.View
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.nio.ByteBuffer

internal object FlutterHook {
    private class ScreenState {
        val alerts = FlutterAlerts()
        val balance = FlutterBalanceTracker()
        var balanceNotice: PopupNotice? = null
        var balanceShown = false
    }

    fun install(loader: ClassLoader) {
        val bridge = XposedHelpers.findClassIfExists("io.flutter.view.AccessibilityBridge", loader)
        val node = XposedHelpers.findClassIfExists("io.flutter.view.AccessibilityBridge\$SemanticsNode", loader)
        val channel = XposedHelpers.findClassIfExists("io.flutter.embedding.engine.systemchannels.AccessibilityChannel", loader)
        if (bridge == null || node == null || channel == null) {
            HookRuntime.error(HookPoint.FLUTTER, ClassNotFoundException())
            HookRuntime.error(HookPoint.SUPER_BALANCE, ClassNotFoundException())
            hookLog("此 Flutter 版本缺少已适配的语义桥")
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
            val state = XposedHelpers.getAdditionalInstanceField(instance, "hutwatch.screen") as? ScreenState
            val changes = call.args[1] as Array<*>
            if (state?.alerts?.hasVisibleAlert != true && state?.balance?.visible != true && changes.none { label ->
                    label is String && label.lineSequence().any { line ->
                        line.trim() in listOf("洗澡热水", "正在使用热水", "未开启热水") ||
                            ShowerEvent.fromLabel(line) != null
                    }
                }) return@afterMethod

            // The bridge has already applied this delta and pruned removed nodes.
            val tree = treeField.get(instance) as Map<*, *>
            val labels = buildMap {
                for ((id, item) in tree) {
                    val label = labelField.get(item) as? String ?: continue
                    put(id as Int, label)
                }
            }
            val tracker = state ?: ScreenState().also {
                XposedHelpers.setAdditionalInstanceField(instance, "hutwatch.screen", it)
            }
            val view = rootViewField.get(instance) as View
            val balanceUpdate = tracker.balance.update(labels.values)
            if (balanceUpdate?.entering == true) {
                HookRuntime.hit(HookPoint.SUPER_BALANCE)
                tracker.balanceShown = false
            }
            if (!tracker.balance.visible || !HookRuntime.enabled(Feature.BALANCE_ENTRY)) {
                tracker.balanceNotice?.dismiss()
                tracker.balanceNotice = null
                if (!tracker.balance.visible) tracker.balanceShown = false
            } else if (balanceUpdate?.amount != null) {
                if (!tracker.balanceShown) {
                    tracker.balanceShown = true
                    tracker.balanceNotice = WarningPanel.showBalance(view, balanceUpdate.amount)
                } else {
                    tracker.balanceNotice?.updateBalance(WarningPanel.entryBalanceText(balanceUpdate.amount))
                }
            }
            for (alert in tracker.alerts.update(labels)) {
                HookRuntime.hit(HookPoint.FLUTTER)
                if (HookRuntime.enabled(alert.event)) WarningPanel.show(view, alert)
            }
        })

        // The bridge checks the system setting at attachment and when a service changes.
        // Its enabled callback only requests semantics on this Flutter engine.
        XposedBridge.hookMethod(disabled, afterMethod { call -> enable.invoke(call.thisObject) })
        HookRuntime.installed(HookPoint.FLUTTER)
        HookRuntime.installed(HookPoint.SUPER_BALANCE)
        hookLog("SuperHUT 热水语义监听已就绪")
    }
}
