package dev.xvsu.hutwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HutBalanceQueryTest {
    @Test fun readsOnlyTheCampusCardBalanceElement() {
        val html = """<p>订单金额 999.00</p><span class="wallet" name="showbalanceid">主钱包余额:￥12.30</span>"""
        assertEquals("12.30", parseSchoolBalance(html))
    }

    @Test fun supportsHtmlEntitiesAndARealZeroBalance() {
        assertEquals("0.00", parseSchoolBalance("""<span name='showbalanceid'>主钱包余额：&yen;0.00</span>"""))
    }

    @Test fun loginAndUnrecognizedValuesHaveNoInventedAmount() {
        assertNull(parseSchoolBalance("<form>请登录</form>"))
        assertNull(parseSchoolBalance("""<span name="showbalanceid">暂不可用</span>"""))
    }
}
