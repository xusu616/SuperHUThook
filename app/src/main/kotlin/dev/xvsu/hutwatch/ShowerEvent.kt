package dev.xvsu.hutwatch

internal enum class ShowerEvent(val title: String, val instruction: String) {
    START("热水已开启", "用完请关闭设备，避免继续计费。"),
    END("热水已关闭", "请核对本次用水记录和结算金额。");

    companion object {
        fun fromLabel(line: String): ShowerEvent? = when (line.trim()) {
            "开启设备成功！" -> START
            "关闭设备成功！" -> END
            else -> null
        }
    }
}

internal data class Alert(val event: ShowerEvent, val balance: String?)

internal val amountPattern = Regex("""-?\d{1,9}(?:\.\d{1,2})?""")
private val balanceLabel = Regex("""校园卡余额\s*[:：]\s*[¥￥]\s*(${amountPattern.pattern})""")

internal fun findCampusBalance(labels: Iterable<String>): String? {
    for (label in labels) {
        for (line in label.lineSequence()) {
            val match = balanceLabel.matchEntire(line.trim())
            if (match != null) return match.groupValues[1]
        }
    }
    return null
}

/** Flutter may publish the same snackbar node in many consecutive frames. */
internal class FlutterAlerts {
    private var visible = emptyMap<Int, ShowerEvent>()
    val hasVisibleAlert get() = visible.isNotEmpty()

    fun update(labels: Map<Int, String>): List<Alert> {
        val current = mutableMapOf<Int, ShowerEvent>()
        val balance = findCampusBalance(labels.values)
        for ((id, label) in labels) {
            for (line in label.lineSequence()) {
                val text = line.trim()
                ShowerEvent.fromLabel(text)?.let { current[id] = it }
            }
        }
        val added = current.filter { (id, event) -> visible[id] != event }
        visible = current
        return added.values.distinct().map { Alert(it, balance) }
    }
}

