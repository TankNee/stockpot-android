package cn.neeto.stockpot.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面轨迹状态机：切页、首帧只报一次、退后台结停留、回前台续计时。
 * 全是内存里的纯函数，边界场景在 JVM 上跑比在模拟器上点快得多。
 */
class PageTrackerTest {

    private val tracker = PageTracker { 0L }

    @Test
    fun enterReportsViewAndFirstDrawReportsRenderOnce() {
        val enter = tracker.enter("overview", startedAt = 1_000)
        assertEquals(listOf(PageTracker.Out.View("overview", resumed = false)), enter)
        assertEquals("overview", tracker.currentPage())

        val render = tracker.rendered(1_000, at = 1_040)
        assertEquals(PageTracker.Out.Render("overview", 40), render)
        // 动画里每帧重画、或者同一页再次 draw：都不再报
        assertNull(tracker.rendered(1_000, at = 1_060))
        // 别的令牌（上一页残留的绘制回调）对不上
        assertNull(tracker.rendered(999, at = 1_070))
    }

    @Test
    fun switchingPagesReportsDwellForOldAndViewForNew() {
        tracker.enter("overview", startedAt = 1_000)
        tracker.rendered(1_000, at = 1_030)

        val out = tracker.enter("entries", startedAt = 5_000)
        assertEquals(
            listOf(
                PageTracker.Out.Dwell("overview", 4_000, "switch"),
                PageTracker.Out.View("entries", resumed = false),
            ),
            out,
        )

        // 退场动画里的旧页面还在 draw：它带的是旧令牌，不能把重绘当新页首帧
        assertNull(tracker.rendered(1_000, at = 5_020))
        assertEquals(PageTracker.Out.Render("entries", 34), tracker.rendered(5_000, at = 5_034))
    }

    @Test
    fun backgroundPausesOnceAndResumeRestartsView() {
        tracker.enter("entries", startedAt = 1_000)
        tracker.rendered(1_000, at = 1_020)

        val pause = tracker.pause(at = 8_000, reason = "background")
        assertEquals(listOf(PageTracker.Out.Dwell("entries", 7_000, "background")), pause)
        assertNull(tracker.currentPage())
        assertEquals("entries", tracker.lastPage())
        // 重复退后台 / 退后台期间页面继续绘制：都不再产生停留或首帧
        assertTrue(tracker.pause(at = 9_000).isEmpty())
        assertNull(tracker.rendered(1_000, at = 9_500))

        val resume = tracker.resume(at = 12_000)
        assertEquals(listOf(PageTracker.Out.View("entries", resumed = true)), resume)
        assertEquals("entries", tracker.currentPage())
        // 恢复前台时界面本来就在，不量首帧
        assertNull(tracker.rendered(1_000, at = 12_016))

        // 再次切走：停留从恢复那刻（12_000）起算，而不是从最初进入算
        val next = tracker.enter("overview", startedAt = 15_000)
        assertEquals(
            listOf(
                PageTracker.Out.Dwell("entries", 3_000, "switch"),
                PageTracker.Out.View("overview", resumed = false),
            ),
            next,
        )
    }

    @Test
    fun repeatedEnterOnSameVisiblePageIsIgnored() {
        tracker.enter("overview", startedAt = 1_000)
        assertTrue(tracker.enter("overview", startedAt = 2_000).isEmpty())
        // 重复 enter 不改首帧令牌：原来那次首帧还是按 1000 起算，2_000 这个令牌对不上
        assertNull(tracker.rendered(2_000, at = 2_020))
        // 首帧仍从最早那次 enter（1000）起算：2030 才画出来就是 1030ms
        assertEquals(PageTracker.Out.Render("overview", 1_030), tracker.rendered(1_000, at = 2_030))
        // 时间基准也没被改写：切走时仍从 1000 起算
        val out = tracker.enter("settings", startedAt = 4_000)
        assertEquals(PageTracker.Out.Dwell("overview", 3_000, "switch"), out.first())
    }

    @Test
    fun enterAfterPauseWithoutResumeDoesNotDoubleCountDwell() {
        tracker.enter("overview", startedAt = 1_000)
        tracker.pause(at = 3_000)
        // 退后台期间路由被程序改了（通知点进来之类）：旧页已经结过，不能再报一次停留
        val out = tracker.enter("entries", startedAt = 10_000)
        assertEquals(listOf(PageTracker.Out.View("entries", resumed = false)), out)
        assertEquals("entries", tracker.currentPage())
    }

    @Test
    fun resumeWithoutAnyPageIsNoOp() {
        assertTrue(tracker.resume(at = 5_000).isEmpty())
        assertTrue(tracker.pause(at = 5_000).isEmpty())
        assertEquals(null, tracker.currentPage())
    }

    @Test
    fun renderBeforeEnterIsIgnored() {
        assertNull(tracker.rendered(100, at = 100))
        tracker.enter("overview", startedAt = 1_000)
        tracker.pause(at = 1_010)
        // 暂停后 pending 首帧作废
        assertNull(tracker.rendered(1_000, at = 1_020))
    }

    @Test
    fun resetClearsEverything() {
        tracker.enter("overview", startedAt = 1_000)
        tracker.reset()
        assertNull(tracker.currentPage())
        assertNull(tracker.lastPage())
        assertTrue(tracker.pause(at = 2_000).isEmpty())
        assertTrue(tracker.resume(at = 2_000).isEmpty())
    }
}
