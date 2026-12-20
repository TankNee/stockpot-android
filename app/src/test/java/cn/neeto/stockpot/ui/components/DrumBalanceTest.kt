package cn.neeto.stockpot.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 3D 滚筒的步进规则照搬参考实现：
 * 沿最短方向滚，超过 5 步掉头；正好 5 步时上涨往前、下跌往后。
 */
class DrumBalanceTest {

    @Test
    fun `rolls along the shortest way round the drum`() {
        // 上升 9 → 0 往前滚 1 步
        assertEquals(4, drumNextPosition(3, 4, rising = true))
        // 9 是第 9 位，下一目标是 0：从 9 到 10（即 0 面）
        assertEquals(10, drumNextPosition(9, 0, rising = true))
        // 下跌 1 → 0：从 11 退回 10（即 0 面）
        assertEquals(10, drumNextPosition(11, 0, rising = false))
        // 已经停在 0 面再滚到 0：不动
        assertEquals(10, drumNextPosition(10, 0, rising = false))
    }

    @Test
    fun `exact half turn depends on direction`() {
        // 5 步正好在对面：涨了往前 (+5)，跌了往后 (-5)
        assertEquals(5, drumNextPosition(0, 5, rising = true))
        assertEquals(-5, drumNextPosition(0, 5, rising = false))
        // 6 步其实反向只走 4 步
        assertEquals(-4, drumNextPosition(0, 6, rising = true))
        assertEquals(4, drumNextPosition(0, 4, rising = false))
        // 已经是同一个数字：不动
        assertEquals(7, drumNextPosition(7, 7, rising = true))
    }
}
