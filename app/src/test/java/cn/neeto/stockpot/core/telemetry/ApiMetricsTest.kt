package cn.neeto.stockpot.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 接口聚合器的纯 JVM 测试：记账口径、分位数、路径归类和并发。
 * 这些数字直接进管理台的「客户端接口」表，算错了看板就撒谎。
 */
class ApiMetricsTest {

    @Test
    fun accumulatesCountsLatencyAndPercentiles() {
        val metrics = ApiMetrics(maxKeys = 8, maxSamples = 64)
        // 20 次成功：1..20ms；1 次 500；1 次失败 40ms；1 次网络错误 0ms
        for (i in 1..20) metrics.record("api.stockpot.neeto.cn", "GET", "/api/v1/ledger", i.toLong(), ok = true, netErr = false)
        metrics.record("api.stockpot.neeto.cn", "GET", "/api/v1/ledger", 500, ok = true, netErr = false)
        metrics.record("api.stockpot.neeto.cn", "GET", "/api/v1/ledger", 40, ok = false, netErr = false)
        metrics.record("api.stockpot.neeto.cn", "GET", "/api/v1/ledger", 0, ok = false, netErr = true)

        val rows = metrics.drain(windowMs = 60_000)
        assertEquals(1, rows.size)
        val row = rows[0]
        assertEquals("api.ledger", row.ep)
        assertEquals("api.stockpot.neeto.cn", row.host)
        assertEquals("GET", row.method)
        assertEquals("/api/v1/ledger", row.path)
        assertEquals(23, row.calls)
        assertEquals(2, row.fails)
        assertEquals(1, row.netErrs)
        assertEquals(500, row.maxMs)
        // 总耗时 = 210 + 500 + 40 = 750，平均 32.6
        assertEquals(32.6, row.avgMs, 0.05)
        // 23 个样本排序：0,1..20,40,500 → 第 ceil(23*0.95)=22 个（下标 21）= 40
        assertEquals(40, row.p95Ms)
        // 23 次 / 60 秒 = 0.383
        assertEquals(0.383, row.qps, 0.002)

        // drain 之后窗口清零，下次为空
        assertTrue(metrics.drain(60_000).isEmpty())
    }

    @Test
    fun samplesAreCompressedButKeepTailLatency() {
        val metrics = ApiMetrics(maxKeys = 4, maxSamples = 16)
        // 前 50 次 10ms（快），后 50 次 100ms（慢）：样本压缩后 P95 仍应落在慢的那一档
        repeat(50) { metrics.record("llm.example.com", "POST", "/v1/chat/completions", 10, ok = true, netErr = false) }
        repeat(50) { metrics.record("llm.example.com", "POST", "/v1/chat/completions", 100, ok = true, netErr = false) }
        val row = metrics.drain(60_000).single()
        assertEquals("llm.chat", row.ep)
        assertEquals(100, row.calls)
        assertEquals(100, row.maxMs)
        assertEquals(55.0, row.avgMs, 0.01)
        assertEquals(100, row.p95Ms)
    }

    @Test
    fun capsDistinctEndpointsSoMemoryIsBounded() {
        val metrics = ApiMetrics(maxKeys = 3)
        for (i in 1..10) {
            metrics.record("host$i.example.com", "GET", "/x", 5, ok = true, netErr = false)
        }
        val rows = metrics.drain(60_000)
        assertEquals(3, rows.size)
        assertEquals(3, rows.sumOf { it.calls })
    }

    @Test
    fun endpointNamesAreReadableAndStable() {
        assertEquals("api.ledger", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/ledger"))
        assertEquals("api.auth.login", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/auth/login"))
        assertEquals("api.auth.2fa", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/auth/2fa"))
        assertEquals("api.me.avatar", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/me/avatar"))
        assertEquals("api.me.2fa.setup", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/me/2fa/setup"))
        assertEquals("api.ai.chat", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/ai/chat"))
        assertEquals("api.app.latest", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/app/latest"))
        assertEquals("api.item.cutout", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/api/v1/item/cutout"))
        assertEquals("download", ApiMetrics.endpointOf("api.stockpot.neeto.cn", "/download/stockpot.apk"))
        assertEquals("quote.tencent", ApiMetrics.endpointOf("qt.gtimg.cn", "/q"))
        assertEquals("quote.search", ApiMetrics.endpointOf("smartbox.gtimg.cn", "/s3/"))
        assertEquals("quote.fund_nav", ApiMetrics.endpointOf("fundmobapi.eastmoney.com", "/FundMNewApi/FundMNFInfo"))
        assertEquals("quote.kline", ApiMetrics.endpointOf("web.ifzq.gtimg.cn", "/appstock/app/fqkline/get"))
        assertEquals("quote.minute", ApiMetrics.endpointOf("web.ifzq.gtimg.cn", "/appstock/app/minute/query"))
        assertEquals("quote.fx", ApiMetrics.endpointOf("hq.sinajs.cn", "/list=fx_susdcny"))
        assertEquals("llm.chat", ApiMetrics.endpointOf("api.deepseek.com", "/v1/chat/completions"))
        assertEquals("llm.messages", ApiMetrics.endpointOf("my-proxy.example.com", "/v1/messages"))
    }

    @Test
    fun normalizePathDropsQueryAndVolatileIds() {
        assertEquals("/api/v1/ledger", ApiMetrics.normalizePath("/api/v1/ledger?rev=12"))
        assertEquals("/q", ApiMetrics.normalizePath("/q=sh600396,sz000001"))
        assertEquals("/s3", ApiMetrics.normalizePath("/s3/?t=all&q=abc#x"))
        assertEquals("/users/:id/items/:id", ApiMetrics.normalizePath("/users/123/items/456"))
        assertEquals("/a/:id/b", ApiMetrics.normalizePath("/a/550e8400-e29b-41d4-a716-446655440000/b"))
        assertEquals("/", ApiMetrics.normalizePath(""))
    }

    @Test
    fun recordIsThreadSafe() {
        val metrics = ApiMetrics(maxKeys = 4, maxSamples = 32)
        val threads = 8
        val perThread = 250
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) { t ->
            Thread {
                start.await()
                repeat(perThread) {
                    metrics.record("api.stockpot.neeto.cn", "GET", "/api/v1/ledger", (t + it) % 7L, ok = true, netErr = false)
                }
                done.countDown()
            }.start()
        }
        start.countDown()
        assertTrue(done.await(10, TimeUnit.SECONDS))
        val row = metrics.drain(60_000).single()
        assertEquals(threads * perThread, row.calls)
        assertEquals(0, row.fails)
    }

    @Test
    fun drainReturnsEmptyBeforeAnyRecord() {
        assertTrue(ApiMetrics().drain(60_000).isEmpty())
        assertNull(ApiMetrics().drain(0).firstOrNull())
    }
}
