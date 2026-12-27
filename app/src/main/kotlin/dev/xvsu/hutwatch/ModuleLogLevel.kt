package dev.xvsu.hutwatch

internal const val LOG_LEVEL = "log_level"

internal enum class ModuleLogLevel(val label: String, val priority: Int) {
    DEBUG("Debug", 3), INFO("Info", 4), WARN("Warn", 5), ERROR("Error", 6), OFF("关闭", Int.MAX_VALUE);

    fun accepts(message: ModuleLogLevel) = this != OFF && message != OFF && message.priority >= priority
}
