package dev.xvsu.hutwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlutterAlertsTest {
    private val tracker = FlutterAlerts()
    private val page = mapOf(1 to "正在使用热水", 2 to "校园卡余额: ¥12.30")

    @Test fun passiveRefreshAndFailureAreSilent() {
        assertTrue(tracker.update(page).isEmpty())
        assertTrue(tracker.update(page + (3 to "开启设备失败,余额不足")).isEmpty())
        assertTrue(tracker.update(page + (4 to "存在设备未关闭！")).isEmpty())
    }

    @Test fun snackbarEmitsOnceAndCanReappearAfterRemoval() {
        val frame = page + (8 to "提示\n开启设备成功！")
        val expected = listOf(Alert(ShowerEvent.START, "12.30"))
        assertEquals(expected, tracker.update(frame))
        assertTrue(tracker.update(frame).isEmpty())
        tracker.update(page)
        assertEquals(expected, tracker.update(frame))
    }

    @Test fun firstEventCanBeEndAndMissingAmountIsNotZero() {
        assertEquals(listOf(Alert(ShowerEvent.END, null)),
            tracker.update(mapOf(4 to "关闭设备成功！", 5 to "校园卡余额: ¥null")))
    }

    @Test fun changedEventOnSameNodeAndZeroBalance() {
        tracker.update(page + (3 to "开启设备成功！"))
        assertEquals(listOf(Alert(ShowerEvent.END, "0.00")),
            tracker.update(mapOf(3 to "关闭设备成功！", 5 to "校园卡余额：￥0.00")))
    }
}
