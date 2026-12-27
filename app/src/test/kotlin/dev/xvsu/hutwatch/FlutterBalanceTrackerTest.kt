package dev.xvsu.hutwatch

import org.junit.Assert.*
import org.junit.Test

class FlutterBalanceTrackerTest {
    private val tracker = FlutterBalanceTracker()
    private val page = listOf("洗澡热水", "未开启热水", "校园卡余额: ¥12.30")

    @Test fun entryEmitsOnceAcrossRepeatedFrames() {
        assertEquals(BalanceUpdate("12.30", true), tracker.update(page))
        assertNull(tracker.update(page))
        assertNull(tracker.update(page + "其他界面刷新"))
    }

    @Test fun asynchronousBalanceUpdatesTheSameVisit() {
        assertNull(tracker.update(listOf("洗澡热水")))
        assertEquals(BalanceUpdate(null, true), tracker.update(page.take(2)))
        assertEquals(BalanceUpdate("12.30", false), tracker.update(page))
        assertEquals(BalanceUpdate("0.00", false),
            tracker.update(listOf("洗澡热水\n正在使用热水", "校园卡余额：￥0.00")))
    }

    @Test fun reentryEmitsEvenWithAnUnchangedBalance() {
        tracker.update(page)
        assertNull(tracker.update(listOf("首页", "洗澡热水")))
        assertFalse(tracker.visible)
        assertEquals(BalanceUpdate("12.30", true), tracker.update(page))
    }

    @Test fun unrelatedPagesAndMalformedBalancesDoNotBecomeAmounts() {
        assertNull(tracker.update(listOf("饮水", "校园卡余额: ¥12.30")))
        assertEquals(BalanceUpdate(null, true),
            tracker.update(listOf("洗澡热水", "未开启热水", "校园卡余额: ¥null")))
    }
}
