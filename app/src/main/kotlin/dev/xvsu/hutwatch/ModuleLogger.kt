package dev.xvsu.hutwatch

import android.util.Log

/** The module UI uses Android logging; HookEntry installs the LSPosed destination in hosts. */
internal object ModuleLogger {
    @Volatile var level = ModuleLogLevel.INFO
    @Volatile var destination: (ModuleLogLevel, String) -> Unit = { severity, message ->
        Log.println(severity.priority, BuildConfig.MODULE_NAME, message)
    }

    fun write(message: String, severity: ModuleLogLevel) {
        if (level.accepts(severity)) destination(severity, "${BuildConfig.MODULE_NAME} | ${severity.label} | $message")
    }
}

internal fun hookLog(message: String, level: ModuleLogLevel = ModuleLogLevel.INFO) = ModuleLogger.write(message, level)
