package cn.neeto.stockpot.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 算式脚本的测试。
 *
 * 模型之所以要这个工具，是因为它心算会错；所以这里盯的不是「能跑」，
 * 而是「算得对、错得清」：优先级、括号、变量、列表求和，还有出错时必须说人话。
 */
class CalcTest {

    private fun ok(script: String): CalcScript.Result.Ok {
        val result = CalcScript.run(script)
        assertTrue("应该算得出来，实际：$result", result is CalcScript.Result.Ok)
        return result as CalcScript.Result.Ok
    }

    private fun fail(script: String): String {
        val result = CalcScript.run(script)
        assertTrue("应该报错，实际：$result", result is CalcScript.Result.Fail)
        return (result as CalcScript.Result.Fail).message
    }

    @Test
    fun `乘除优先于加减`() {
        assertEquals("7", ok("1 + 2 * 3").summary)
        assertEquals("10", ok("(1 + 2) * 4 - 2").summary)
    }

    @Test
    fun `一元负号和右结合的乘方`() {
        assertEquals("-10", ok("-(2 + 3) * 2").summary)
        // 2^3^2 按右结合算 2^9；左结合会得出 64
        assertEquals("512", ok("2^3^2").summary)
    }

    @Test
    fun `多行变量能前后引用`() {
        val result = ok(
            """
            交通 = 38.5
            餐饮 = 600
            合计 = 交通 + 餐饮
            pct(餐饮, 合计)
            """.trimIndent(),
        )
        assertEquals("93.970243", result.summary)
        // 过程要摊出来，用户能核对每一步
        assertTrue(result.text.contains("合计 = 638.5"))
    }

    @Test
    fun `列表和统计函数`() {
        assertEquals("650.5", ok("sum([38.5, 12, 600])").summary)
        assertEquals("216.833333", ok("avg([38.5, 12, 600])").summary)
        assertEquals("4", ok("count([38.5, 12, 600, 1])").summary)
        assertEquals("12", ok("min(38.5, 12, 600)").summary)
        assertEquals("600", ok("max([38.5, 12, 600])").summary)
    }

    @Test
    fun `占比两个方向都对`() {
        assertEquals("93.970243", ok("pct(600, 638.5)").summary)
        // 「878.67 的 17.5%」是 153.77，不是 5020.97——参数顺序反过来就出这种笑话
        assertEquals("153.76725", ok("of(17.5, 878.67)").summary)
    }

    @Test
    fun `四舍五入按位数`() {
        assertEquals("2.35", ok("round(2.3456, 2)").summary)
        assertEquals("3", ok("round(2.5)").summary)
        assertEquals("2", ok("floor(2.9)").summary)
        assertEquals("3", ok("ceil(2.1)").summary)
    }

    @Test
    fun `浮点尾巴不会漏到答案里`() {
        // 0.1 + 0.2 在二进制里是 0.30000000000000004，直接吐出来很吓人
        assertEquals("0.3", ok("0.1 + 0.2").summary)
    }

    @Test
    fun `货币符号和科学计数都认`() {
        assertEquals("39.5", ok("¥38.5 + ￥1").summary)
        assertEquals("1000", ok("1e3").summary)
        assertEquals("0.00025", ok("2.5e-4").summary)
    }

    @Test
    fun `注释和分号都能用`() {
        val result = ok("a = 1 # 第一行注释\na + 1; a * 10")
        // 分号隔开的最后一条是 a * 10
        assertEquals("10", result.summary)
        assertTrue(result.text.contains("= 2"))
        assertEquals("2", ok("a = 1\nb = a + 1\nb").summary)
    }

    @Test
    fun `中文变量名也能当变量`() {
        assertEquals("300", ok("餐费 = 600\n餐费 / 2").summary)
    }

    @Test
    fun `出错要说人话，别甩一个异常`() {
        assertTrue(fail("1 / 0").contains("除以 0"))
        assertTrue(fail("x + 1").contains("没有叫「x」的变量"))
        assertTrue(fail("(1 + 2").contains("括号"))
        assertTrue(fail("foo(1)").contains("没有叫「foo」的函数"))
        assertTrue(fail("pct(1, 0)").contains("分母是 0"))
        // 两条语句粘在一行，得提示换行，而不是猜
        assertTrue(fail("a = 1 b = 2").contains("换行"))
    }
}
