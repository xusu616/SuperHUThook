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
        val expected = listOf(ShowerEvent.START)
        assertEquals(expected, tracker.update(frame))
        assertTrue(tracker.update(frame).isEmpty())
        tracker.update(page)
        assertEquals(expected, tracker.update(frame))
    }

    @Test fun firstEventCanBeEndWithoutAnAmount() {
        assertEquals(listOf(ShowerEvent.END),
            tracker.update(mapOf(4 to "关闭设备成功！", 5 to "校园卡余额: ¥null")))
    }

    @Test fun changedEventOnSameNodeIsRecorded() {
        tracker.update(page + (3 to "开启设备成功！"))
        assertEquals(listOf(ShowerEvent.END),
            tracker.update(mapOf(3 to "关闭设备成功！", 5 to "校园卡余额：￥0.00")))
    }
}
