package cn.neeto.stockpot.core.telemetry

import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * 客户端接口指标的内存聚合器。
 *
 * 设计约束：只在请求线程上做「一次记账」，绝不做 IO、绝不分配大对象、绝不加锁超过几条语句——
 * 网络请求不能因为埋点变慢。聚合好的窗口数据由后台线程定时 [drain] 后批量上报。
 *
 * 纯 Kotlin、不碰 Android API：JVM 单测可以直接把多线程/多接口的场景跑一遍。
 */
class ApiMetrics(
    /** 最多同时跟踪多少种接口：自定义 LLM/MCP 地址再多也不至于把内存撑开 */
    private val maxKeys: Int = 64,
    /** 每个接口窗口内保留的耗时样本上限；超过就隔一个丢一个，内存封顶、分布不走样 */
    private val maxSamples: Int = 512,
) {
    /** 一条聚合结果，对应一条 `api_metrics` 埋点。 */
    data class Snapshot(
        val ep: String,
        val host: String,
        val method: String,
        val path: String,
        val calls: Int,
        val fails: Int,
        val netErrs: Int,
        val avgMs: Double,
        val p95Ms: Long,
        val maxMs: Long,
        val qps: Double,
    )

    private class Bucket(
        val ep: String,
        val host: String,
        val method: String,
        val path: String,
        val samples: IntArray,
    ) {
        var calls = 0
        var fails = 0
        var netErrs = 0
        var sumMs = 0L
        var maxMs = 0L
        var sampleCount = 0
    }

    private val lock = Any()
    private val buckets = HashMap<String, Bucket>(32)

    /**
     * 记一次接口调用。
     *
     * @param ok `false` 表示 HTTP 非 2xx 或异常（失败调用量）
     * @param netErr 连不上 / 超时 / 读写中断——没拿到响应的那种失败
     */
    fun record(host: String, method: String, path: String, durationMs: Long, ok: Boolean, netErr: Boolean) {
        val h = host.trim().lowercase()
        val m = method.trim().uppercase().ifEmpty { "GET" }
        val p = normalizePath(path)
        val ep = endpointOf(h, p)
        val key = "$h|$m|$ep"
        val ms = durationMs.coerceIn(0L, MAX_MS.toLong()).toInt()
        synchronized(lock) {
            var bucket = buckets[key]
            if (bucket == null) {
                if (buckets.size >= maxKeys) return
                bucket = Bucket(ep, h, m, p, IntArray(maxSamples.coerceAtLeast(8)))
                buckets[key] = bucket
            }
            bucket.calls++
            if (!ok || netErr) bucket.fails++
            if (netErr) bucket.netErrs++
            bucket.sumMs += ms
            if (ms > bucket.maxMs) bucket.maxMs = ms.toLong()
            addSample(bucket, ms)
        }
    }

    /** 把当前窗口的聚合结果取走并清零；后续请求开始新的窗口。 */
    fun drain(windowMs: Long): List<Snapshot> {
        val rows: List<Snapshot>
        synchronized(lock) {
            if (buckets.isEmpty()) return emptyList()
            val windowSec = (windowMs.coerceAtLeast(1L)) / 1000.0
            rows = buckets.values
                .filter { it.calls > 0 }
                .map { b ->
                    val avg = b.sumMs.toDouble() / b.calls
                    Snapshot(
                        ep = b.ep,
                        host = b.host,
                        method = b.method,
                        path = b.path,
                        calls = b.calls,
                        fails = b.fails,
                        netErrs = b.netErrs,
                        avgMs = (avg * 10).roundToLong() / 10.0,
                        p95Ms = percentile(b.samples, b.sampleCount, 0.95),
                        maxMs = b.maxMs,
                        qps = ((b.calls / windowSec) * 1000).roundToLong() / 1000.0,
                    )
                }
                .sortedByDescending { it.calls }
            buckets.clear()
        }
        return rows
    }

    /** 丢弃当前窗口但不产生上报（例如退出登录/关闭采集），正常路径用不到。 */
    fun clear() {
        synchronized(lock) { buckets.clear() }
    }

    companion object {
        const val MAX_MS = 600_000

        private fun addSample(bucket: Bucket, ms: Int) {
            if (bucket.sampleCount >= bucket.samples.size) {
                // 隔一个丢一个，腾出一半位置继续采样：常见的 P95 估算方式，内存封顶
                var w = 0
                var i = 0
                while (i < bucket.sampleCount) {
                    bucket.samples[w++] = bucket.samples[i]
                    i += 2
                }
                bucket.sampleCount = w
            }
            bucket.samples[bucket.sampleCount++] = ms
        }

        private fun percentile(samples: IntArray, count: Int, p: Double): Long {
            if (count <= 0) return 0
            val copy = samples.copyOf(count)
            copy.sort()
            val index = ceil(count * p).toInt() - 1
            return copy[index.coerceIn(0, count - 1)].toLong()
        }

        /**
         * 路径归一化：去掉 query / fragment，数字段、长 id、`k=v` 这类参数段换成占位符。
         * 账本、接口地址里带的各种 id 不该让接口种类爆炸。
         */
        fun normalizePath(raw: String): String {
            val clean = raw.substringBefore('?').substringBefore('#')
            if (clean.isEmpty()) return "/"
            val out = ArrayList<String>(4)
            for (seg in clean.split('/')) {
                if (seg.isEmpty()) continue
                val mapped = when {
                    seg.all { it.isDigit() } -> ":id"
                    seg.length > 24 -> ":id"
                    seg.contains('=') -> seg.substringBefore('=')
                    seg.length >= 16 && seg.count { it.isDigit() } >= 6 -> ":id"
                    else -> seg
                }
                out.add(mapped)
                if (out.size >= 6) break
            }
            return "/" + out.joinToString("/")
        }

        private val KNOWN: Map<String, String> = mapOf(
            "qt.gtimg.cn" to "quote.tencent",
            "smartbox.gtimg.cn" to "quote.search",
            "fundmobapi.eastmoney.com" to "quote.fund_nav",
            "fundsuggest.eastmoney.com" to "quote.fund_search",
            "hq.sinajs.cn" to "quote.fx",
        )

        /**
         * 接口的可读名称（管理台「客户端接口」表第一列）。
         * 同一个 host 下尽量细到动作，看板上一眼知道是哪条接口在拖慢。
         */
        fun endpointOf(host: String, path: String): String {
            if (host == "api.stockpot.neeto.cn" || host.endsWith(".stockpot.neeto.cn")) {
                if (path.startsWith("/download")) return "download"
                val seg = path.split('/').filter { it.isNotEmpty() }
                if (seg.size >= 3 && seg[0] == "api" && seg[1] == "v1") {
                    val area = seg[2]
                    val action = seg.getOrNull(3)
                    val label = when {
                        area == "auth" && action != null -> "auth.$action"
                        area == "me" && action == "2fa" && seg.size >= 5 -> "me.2fa.${seg[4]}"
                        area == "me" && action != null -> "me.$action"
                        area == "ai" && action == "chat" -> "ai.chat"
                        area == "app" && action == "latest" -> "app.latest"
                        area == "item" && action != null -> "item.$action"
                        action != null -> "$area.$action"
                        else -> area
                    }
                    return "api.$label"
                }
                return "api"
            }
            KNOWN[host]?.let { return it }
            if (host == "web.ifzq.gtimg.cn") {
                return when {
                    path.contains("/minute/") -> "quote.minute"
                    path.contains("/fqkline/") || path.contains("/kline/") -> "quote.kline"
                    else -> "quote.ifzq"
                }
            }
            return when {
                path.endsWith("/chat/completions") -> "llm.chat"
                path.endsWith("/completions") -> "llm.completions"
                path.endsWith("/messages") -> "llm.messages"
                path.endsWith("/embeddings") -> "llm.embeddings"
                path.endsWith("/models") -> "llm.models"
                path.endsWith("/mcp") || path.endsWith("/mcp/") -> "mcp"
                path.endsWith("/search") -> "web.search"
                else -> {
                    val shortHost = host.removePrefix("api.").removePrefix("www.")
                    "$shortHost$path".take(64)
                }
            }
        }
    }
}
