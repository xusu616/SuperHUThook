package dev.xvsu.hutwatch

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

internal const val DEVICE_CODE = "saved_device_code"
internal val deviceCodeUri get() = stateUri.buildUpon().appendPath("device_code").build()

internal fun isDeviceCodeDraft(value: String) = value.length <= 6 && value.all { it in '0'..'9' }
internal fun isValidDeviceCode(value: String) = isDeviceCodeDraft(value) && (value.isEmpty() || value.length == 6)

internal class DeviceCodeStore(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private companion object {
        val worker = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
    }

    fun load(): String? = try {
        resolver.call(stateUri, "device_code", null, null)?.getString(DEVICE_CODE)
    } catch (error: IllegalArgumentException) {
        hookLog("设备码配置无法读取 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
        null
    } catch (error: SecurityException) {
        hookLog("设备码配置读取被拒绝 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
        null
    }

    fun save(value: String, callback: (Boolean) -> Unit) {
        require(isValidDeviceCode(value))
        worker.execute {
            val saved = try {
                resolver.call(stateUri, "save_device_code", null, Bundle().apply { putString(DEVICE_CODE, value) })
                    ?.getBoolean("saved") == true
            } catch (error: IllegalArgumentException) {
                hookLog("设备码配置无法保存 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
                false
            } catch (error: SecurityException) {
                hookLog("设备码配置保存被拒绝 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
                false
            }
            main.post { callback(saved) }
        }
    }
}
