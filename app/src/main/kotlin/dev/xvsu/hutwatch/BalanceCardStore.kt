package dev.xvsu.hutwatch

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

internal const val CARD_PREFIX = "hut_balance_card."

internal fun BalanceCardLayout.toBundle() = Bundle().apply {
    putFloat("x", x)
    putFloat("y", y)
    putFloat("width_dp", widthDp)
    putFloat("height_dp", heightDp)
    putBoolean("collapsed", collapsed)
}

internal fun Bundle.cardLayout() = BalanceCardLayout(getFloat("x"), getFloat("y"), getFloat("width_dp"),
    getFloat("height_dp"), getBoolean("collapsed"))

/** IPC keeps geometry in the module's private preferences, shared by all HUT WebViews. */
internal class BalanceCardStore(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private companion object {
        val worker = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
    }

    fun load(): BalanceCardLayout {
        return try {
            resolver.call(stateUri, "card_layout", null, null)?.cardLayout() ?: BalanceCardLayout()
        } catch (error: IllegalArgumentException) {
            hookLog("余额卡片布局无法读取 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
            BalanceCardLayout()
        } catch (error: SecurityException) {
            hookLog("余额卡片布局读取被拒绝 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
            BalanceCardLayout()
        }
    }

    fun save(layout: BalanceCardLayout, callback: (Boolean) -> Unit) {
        worker.execute {
            val saved = try {
                resolver.call(stateUri, "save_card_layout", null, layout.toBundle())?.getBoolean("saved") == true
            } catch (error: IllegalArgumentException) {
                hookLog("余额卡片布局无法保存 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
                false
            } catch (error: SecurityException) {
                hookLog("余额卡片布局保存被拒绝 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
                false
            }
            main.post { callback(saved) }
        }
    }
}
