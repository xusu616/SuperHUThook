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

internal data class BalanceUpdate(val amount: String?, val entering: Boolean)

/** Wait for the hot-water route's title and status, then track that visit's balance. */
internal class FlutterBalanceTracker {
    var visible = false
        private set
    private var lastAmount: String? = null

    fun update(labels: Iterable<String>): BalanceUpdate? {
        var hasTitle = false
        var hasStatus = false
        for (label in labels) {
            for (line in label.lineSequence()) {
                when (line.trim()) {
                    "洗澡热水" -> hasTitle = true
                    "正在使用热水", "未开启热水" -> hasStatus = true
                }
            }
        }
        if (!hasTitle || !hasStatus) {
            visible = false
            lastAmount = null
            return null
        }
        val entering = !visible
        val amount = findCampusBalance(labels)
        visible = true
        if (!entering && amount == lastAmount) return null
        lastAmount = amount
        return BalanceUpdate(amount, entering)
    }
}
