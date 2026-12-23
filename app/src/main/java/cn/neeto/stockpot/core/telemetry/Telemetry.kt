package cn.neeto.stockpot.core.telemetry

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import cn.neeto.stockpot.BuildConfig
import cn.neeto.stockpot.core.util.Diag
import com.mixpanel.android.mpmetrics.MixpanelAPI
import com.mixpanel.android.mpmetrics.MixpanelOptions
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * 客户端埋点总入口：Mixpanel Android SDK（Apache-2.0，自指向自家的 /api/v1/telemetry 收口）。
 *
 * 为什么不直接在界面/网络回调里调 SDK：
 * - 主线程只做「更新内存状态 + 往单线程队列里丢一条」——几十纳秒，不碰磁盘、不碰网络、不解析 JSON；
 * - Mixpanel 的初始化、JSON 拼装、落盘、批量上报全部在 `stockpot-telemetry` 后台线程里做；
 * - 接口指标在请求线程上只记到一个纯内存的 [ApiMetrics] 里，每 60 秒由后台线程汇总成一条
 *   `api_metrics`（QPS / 平均 / P95 / 最大 / 失败 / 网络错误），不会一请求一条把队列和流量打爆；
 * - 退后台时把当前页停留和已攒的接口汇总立刻发出去，进程被杀也不丢上一段。
 *
 * 上报内容一览：
 * - `tab_click`   底部每个 tab 的点击（含重复点同一个）
 * - `page_view` / `page_dwell` / `page_render`  页面浏览、停留时长、首帧耗时
 * - `app_launch`  启动耗时（进程起到首帧、Application 起到首帧）
 * - `sync_result` 每轮账本同步的结果与耗时
 * - `api_metrics` 所有网络接口的窗口聚合（见 [ApiMetrics]）
 */
object Telemetry {

    /** Mixpanel 项目 token：只是协议里的一个字段，自建收口不校验，固定值即可 */
    private const val TOKEN = "stockpot-android"
    private const val INSTANCE = "stockpot"
    private const val ENDPOINT_PATH = "/api/v1/telemetry/mixpanel"

    private const val PREFS = "stockpot_telemetry"
    private const val KEY_SID = "sid"
    private const val KEY_SEEN = "seen"

    /** 退后台超过这么久再回来算新会话（和常见统计分析口径一致） */
    private const val SESSION_GAP_MS = 30 * 60 * 1000L
    private const val FLUSH_INTERVAL_MS = 60_000L
    private const val SEEN_WRITE_GAP_MS = 30_000L
    private const val THREAD_NAME = "stockpot-telemetry"

    private val apiMetrics = ApiMetrics()
    private val pageTracker = PageTracker { SystemClock.uptimeMillis() }

    /** 首帧的「已画」和「已进入」可能谁先到，用同一把锁把它们排成确定的顺序 */
    private val renderLock = Any()
    private var lastDrawnToken = Long.MIN_VALUE
    private var lastDrawnAt = 0L

    /** 单线程守护队列：SDK 相关操作全在这条线程上，和主线程、OkHttp 线程彻底隔开 */
    private val executor = ScheduledThreadPoolExecutor(1) { runnable ->
        Thread(runnable, THREAD_NAME).apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }.apply { removeOnCancelPolicy = true }

    @Volatile
    private var installed = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var serverBase: String = ""

    @Volatile
    private var sdk: MixpanelAPI? = null

    @Volatile
    private var sdkFailed = false

    @Volatile
    private var sessionId: String = ""

    /** 当前可见（或最近可见）的页面，用来给接口指标等非页面事件附上上下文 */
    @Volatile
    private var pageContext: String = ""

    @Volatile
    private var tabContext: String = "overview"

    @Volatile
    private var appCreateUptime: Long = 0L

    @Volatile
    private var processStartUptime: Long = 0L

    @Volatile
    private var launchReported = false

    // 下面两个只在 telemetry 后台线程里读写
    private var lastDrainAt = 0L
    private var lastSeenWriteAt = 0L

    /**
     * 进程启动时由 [cn.neeto.stockpot.PotApp] 调一次。只记几个数字、挂一个后台定时器，
     * 主线程上不做任何 IO；Mixpanel 实例也留到后台线程里再建。
     */
    fun install(app: Application, serverUrl: String) {
        if (installed) return
        appContext = app.applicationContext
        serverBase = normalizeBase(serverUrl)
        processStartUptime = runCatching { Process.getStartUptimeMillis() }.getOrDefault(SystemClock.uptimeMillis())
        appCreateUptime = SystemClock.uptimeMillis()
        installed = true
        executor.scheduleWithFixedDelay({ tick() }, FLUSH_INTERVAL_MS, FLUSH_INTERVAL_MS, TimeUnit.MILLISECONDS)
        // 提前把 SDK 建好（后台线程），第一条事件不用等初始化
        executor.execute { ensureSdk() }
    }

    /** 用户在设置里换了同步服务器：埋点跟着去同一台服务器，管理台才看得到自己的数据。 */
    fun setServerBase(serverUrl: String) {
        val next = normalizeBase(serverUrl)
        if (next == serverBase) return
        serverBase = next
        if (!installed) return
        executor.execute {
            runCatching { sdk?.setServerURL(endpointBase()) }
                .onFailure { Diag.step("telemetry.base", it.javaClass.simpleName) }
        }
    }

    /* ------------------------------ 事件 API ------------------------------ */

    /** 当前 tab（底栏高亮的那一格），给非页面事件附上下文用。 */
    fun setTab(tab: String) {
        if (tab.isNotEmpty()) tabContext = tab
    }

    /**
     * 底部 tab 点击。`from` 是点击前所在的 tab，`same` 表示原地又点了一次
     * （很多界面会顺手滚回顶部，但埋在统计里它是真实的一次点击，不能漏）。
     */
    fun tabClick(tab: String, from: String, same: Boolean) {
        if (!installed) return
        val page = pageContext
        enqueue("tab_click", mapOf("tab" to tab, "from" to from, "same" to same, "page" to page))
    }

    /**
     * 进入页面（切 tab / 进叠加页）。按页面轨迹自动补发上一页的停留时长。
     * [startedAt] 是这一页内容开始组合的时刻，[pageDrawn] 带回同一个值来配首帧。
     */
    fun enterPage(page: String, startedAt: Long = SystemClock.uptimeMillis()) {
        if (!installed || page.isEmpty()) return
        synchronized(renderLock) {
            val out = pageTracker.enter(page, startedAt)
            pageContext = page
            for (event in out) emitPage(event)
            // Compose 可能在副作用（enterPage）之前就已经画完第一帧：把那次绘制补成 page_render
            if (lastDrawnToken == startedAt) {
                val render = pageTracker.rendered(startedAt, lastDrawnAt)
                if (render != null) enqueue("page_render", mapOf("page" to render.page, "ms" to render.ms))
            }
        }
    }

    /** 退后台：结掉当前页停留，并立刻把已攒的埋点送出去。 */
    fun pausePage(reason: String = "background") {
        if (!installed) return
        val out = pageTracker.pause(SystemClock.uptimeMillis(), reason)
        if (out.isEmpty()) return
        for (event in out) emitPage(event)
        flush()
    }

    /** 回前台：接着上一页继续计时，并补一次 page_view（resumed=true）。 */
    fun resumePage() {
        if (!installed) return
        val out = pageTracker.resume(SystemClock.uptimeMillis())
        for (event in out) emitPage(event)
    }

    /**
     * 页面第一次真正画出来（由根布局的 draw 回调触发，只调一次）。
     * [token] 与 [enterPage] 的 startedAt 相同才配对成功；顺带在首帧时补一条 `app_launch`——
     * 它就是用户看到界面的那一刻。
     */
    fun pageDrawn(token: Long) {
        if (!installed) return
        val now = SystemClock.uptimeMillis()
        synchronized(renderLock) {
            lastDrawnToken = token
            lastDrawnAt = now
            val render = pageTracker.rendered(token, now)
            if (render != null) enqueue("page_render", mapOf("page" to render.page, "ms" to render.ms))
        }
        if (!launchReported) {
            launchReported = true
            val sinceCreate = (now - appCreateUptime).coerceAtLeast(0L)
            val sinceProcess = (now - processStartUptime).coerceAtLeast(0L)
            enqueue(
                "app_launch",
                mapOf("cold" to true, "since_create_ms" to sinceCreate, "since_process_ms" to sinceProcess),
            )
        }
    }

    /** 一轮账本同步的结果与耗时。 */
    fun syncResult(ok: Boolean, ms: Long, err: String? = null) {
        if (!installed) return
        val props = HashMap<String, Any?>(4)
        props["ok"] = ok
        props["ms"] = ms.coerceAtLeast(0L)
        if (!err.isNullOrEmpty()) props["err"] = err.take(40)
        enqueue("sync_result", props)
    }

    /* ------------------------------ 网络指标 ------------------------------ */

    /**
     * OkHttp 拦截器：给所有走 OkHttp 的接口（同步、AI、MCP、联网工具、抠图）统一计时。
     * 只做一次 `nanoTime` 和一次内存记账；异常原样往外抛，不改请求/响应。
     */
    val apiInterceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val startedAt = System.nanoTime()
        var ok = false
        var netErr = false
        try {
            val response = chain.proceed(request)
            ok = response.isSuccessful
            response
        } catch (error: IOException) {
            netErr = true
            throw error
        } finally {
            val ms = (System.nanoTime() - startedAt) / 1_000_000L
            if (installed) {
                runCatching {
                    apiMetrics.record(request.url.host, request.method, request.url.encodedPath, ms, ok, netErr)
                }
            }
        }
    }

    /** 行情那类走 `HttpURLConnection` 的请求，由调用方在 finally 里补记一笔。 */
    fun recordUrl(url: String, durationMs: Long, ok: Boolean, netErr: Boolean) {
        if (!installed) return
        runCatching {
            val parsed = url.toHttpUrlOrNull() ?: return
            apiMetrics.record(parsed.host, "GET", parsed.encodedPath, durationMs, ok, netErr)
        }
    }

    /** 把当前窗口的接口聚合立刻汇总上报并催一次 flush。 */
    fun flush() {
        if (!installed) return
        executor.execute { flushOnThread() }
    }

    /* ------------------------------ 内部实现 ------------------------------ */

    private fun emitPage(event: PageTracker.Out) {
        when (event) {
            is PageTracker.Out.View -> enqueue("page_view", mapOf("page" to event.page, "resumed" to event.resumed))
            is PageTracker.Out.Dwell -> enqueue(
                "page_dwell",
                mapOf("page" to event.page, "ms" to event.ms, "reason" to event.reason),
            )
            is PageTracker.Out.Render -> enqueue("page_render", mapOf("page" to event.page, "ms" to event.ms))
        }
    }

    private fun enqueue(name: String, props: Map<String, Any?>) {
        if (!installed) return
        executor.execute { send(name, props) }
    }

    /** 只能在 telemetry 线程上调用。 */
    private fun send(name: String, props: Map<String, Any?>) {
        val obj = JSONObject()
        for ((key, value) in props) putValue(obj, key, value)
        sendObject(name, obj)
    }

    /** 只能在 telemetry 线程上调用；补公共属性后交给 SDK 入队（SDK 自己还有一层后台写入）。 */
    private fun sendObject(name: String, obj: JSONObject) {
        try {
            val mp = ensureSdk() ?: return
            if (!obj.has("page") && pageContext.isNotEmpty()) obj.put("page", pageContext)
            if (!obj.has("tab") && tabContext.isNotEmpty()) obj.put("tab", tabContext)
            if (!obj.has("sid") && sessionId.isNotEmpty()) obj.put("sid", sessionId)
            mp.track(name, obj)
        } catch (t: Throwable) {
            Diag.step("telemetry.send", t.javaClass.simpleName)
        }
    }

    private fun putValue(obj: JSONObject, key: String, value: Any?) {
        when (value) {
            null -> Unit
            is Number, is Boolean, is String -> obj.put(key, value)
            else -> obj.put(key, value.toString())
        }
    }

    private fun endpointBase(): String = normalizeBase(serverBase) + ENDPOINT_PATH

    private fun normalizeBase(url: String): String =
        url.trim().trimEnd('/').ifBlank { BuildConfig.DEFAULT_SERVER.trimEnd('/') }

    /** 只能在 telemetry 线程上调用。 */
    @Suppress("DEPRECATION")
    private fun ensureSdk(): MixpanelAPI? {
        sdk?.let { return it }
        if (sdkFailed) return null
        val ctx = appContext ?: return null
        return try {
            if (sessionId.isEmpty()) initSession(ctx)
            val options = MixpanelOptions.Builder()
                .instanceName(INSTANCE)
                .serverURL(endpointBase())
                .optOutTrackingDefault(false)
                // 埋点全走自己定义的事件：不要自动事件、不要远程特性开关（会多打 /flags 接口）
                .featureFlagsEnabled(false)
                .superProperties(
                    JSONObject().apply {
                        put("app_version", BuildConfig.VERSION_NAME)
                        put("platform", "android")
                        put("device", Build.MANUFACTURER + " " + Build.MODEL)
                        put("os_version", Build.VERSION.RELEASE)
                    },
                )
                .build()
            val mp = MixpanelAPI.getInstance(ctx, TOKEN, false, options)
            sdk = mp
            mp
        } catch (t: Throwable) {
            sdkFailed = true
            Diag.step("telemetry.sdk", t.javaClass.simpleName)
            null
        }
    }

    /** 会话号：退后台 30 分钟以内沿用，超过算新会话；读写都在后台线程。 */
    private fun initSession(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val saved = prefs.getString(KEY_SID, null)
        val seen = prefs.getLong(KEY_SEEN, 0L)
        val sid = if (!saved.isNullOrEmpty() && now - seen in 0..SESSION_GAP_MS) {
            saved
        } else {
            "s" + java.lang.Long.toString(now, 36) + "_" + UUID.randomUUID().toString().replace("-", "").take(8)
        }
        sessionId = sid
        lastSeenWriteAt = now
        prefs.edit().putString(KEY_SID, sid).putLong(KEY_SEEN, now).apply()
    }

    /** 每 60 秒一次：把接口聚合发出去、把会话活跃时间落一下、催 SDK flush。 */
    private fun tick() {
        if (!installed) return
        try {
            emitApiWindow()
            val now = System.currentTimeMillis()
            if (sessionId.isNotEmpty() && now - lastSeenWriteAt >= SEEN_WRITE_GAP_MS) {
                lastSeenWriteAt = now
                appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putLong(KEY_SEEN, now)?.apply()
            }
            sdk?.flush()
        } catch (t: Throwable) {
            Diag.step("telemetry.tick", t.javaClass.simpleName)
        }
    }

    private fun flushOnThread() {
        if (!installed) return
        try {
            emitApiWindow()
            sdk?.flush()
        } catch (t: Throwable) {
            Diag.step("telemetry.flush", t.javaClass.simpleName)
        }
    }

    /** 只能在 telemetry 线程上调用：取走上个窗口的接口聚合，每条变成一条 `api_metrics`。 */
    private fun emitApiWindow() {
        val now = System.currentTimeMillis()
        val windowMs = if (lastDrainAt == 0L) FLUSH_INTERVAL_MS else (now - lastDrainAt).coerceAtLeast(1_000L)
        lastDrainAt = now
        val rows = apiMetrics.drain(windowMs)
        if (rows.isEmpty()) return
        ensureSdk() ?: return
        for (row in rows) {
            val obj = JSONObject()
            obj.put("ep", row.ep)
            obj.put("host", row.host)
            obj.put("method", row.method)
            obj.put("path", row.path)
            obj.put("n", row.calls)
            obj.put("fail", row.fails)
            obj.put("net_err", row.netErrs)
            obj.put("avg_ms", row.avgMs)
            obj.put("p95_ms", row.p95Ms)
            obj.put("max_ms", row.maxMs)
            obj.put("qps", row.qps)
            obj.put("window_ms", windowMs)
            sendObject("api_metrics", obj)
        }
    }
}
