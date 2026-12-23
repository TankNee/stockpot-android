package cn.neeto.stockpot.core.telemetry

/**
 * 页面轨迹：把「进了哪一页、待了多久、第一帧画了多久」算清楚。
 *
 * 纯 Kotlin，只认调用方给的时钟（毫秒、单调即可），不碰 Android：
 * 状态机的边界（切页、退后台、回前台、动画里的旧页面还在画）都能在 JVM 单测里覆盖。
 *
 * 约定：
 * - 切页 / 回前台时发一次 `page_view`；
 * - 离开一页（切走、退后台）时发一次 `page_dwell`，毫秒数从这一页可见开始算；
 * - 新页面第一次真正画出来时发一次 `page_render`，只发一次（动画里每帧重画不再重复计）。
 */
class PageTracker(private val clock: () -> Long) {

    sealed interface Out {
        val page: String

        data class View(override val page: String, val resumed: Boolean) : Out
        data class Dwell(override val page: String, val ms: Long, val reason: String) : Out
        data class Render(override val page: String, val ms: Long) : Out
    }

    private var page: String? = null

    /** 当前这一页从什么时候开始可见（含切页那一刻的 [enter] 的 startedAt） */
    private var visibleSince = 0L

    /** 前台且这一页在显示 */
    private var active = false

    /**
     * 等首帧的令牌：进入这一页时记下 startedAt，页面第一次绘制时把同一个令牌带回来对上，
     * 才认为量到了这一页的首帧。这样「先绘制、后跑副作用」的时序也不会漏报。
     */
    private var renderToken: Long = NO_RENDER
    private var renderStart = 0L

    /** 正在显示（没退后台）的页面名；没有就是 null */
    fun currentPage(): String? = if (active) page else null

    /** 上次进入过的页面名，退后台后还留着 */
    fun lastPage(): String? = page

    /**
     * 进入一页。`startedAt` 用内容开始组合（或路由切换）的那一刻，这样首帧耗时
     * 才包含「组合 + 布局 + 绘制」整段，而不只是绘制那一下。
     */
    @Synchronized
    fun enter(newPage: String, startedAt: Long = clock()): List<Out> {
        if (newPage == page && active) return emptyList()
        val out = ArrayList<Out>(2)
        val prev = page
        if (prev != null && active) {
            // 同一页被重新 enter（比如退后台后前台触发了重新进入）：先结掉上一段可见时长
            out += Out.Dwell(prev, (startedAt - visibleSince).coerceAtLeast(0L), "switch")
        }
        page = newPage
        visibleSince = startedAt
        active = true
        renderToken = startedAt
        renderStart = startedAt
        out += Out.View(newPage, resumed = false)
        return out
    }

    /** 退后台 / 页面不可见：结掉当前页的停留时长。重复调用不会重复发。 */
    @Synchronized
    fun pause(at: Long = clock(), reason: String = "background"): List<Out> {
        if (!active || page == null) return emptyList()
        active = false
        renderToken = NO_RENDER
        val ms = (at - visibleSince).coerceAtLeast(0L)
        return listOf(Out.Dwell(page!!, ms, reason))
    }

    /** 回前台：接着上一页显示，重发一次 page_view（带 resumed 标记），停留时长重新起算。 */
    @Synchronized
    fun resume(at: Long = clock()): List<Out> {
        val current = page ?: return emptyList()
        if (active) return emptyList()
        active = true
        visibleSince = at
        // 恢复前台时不测首帧：界面本来就在，重新量出来的数字没有意义
        renderToken = NO_RENDER
        return listOf(Out.View(current, resumed = true))
    }

    /**
     * 页面的「第一次画出来」回调，[token] 是进入这一页时用的 startedAt。
     * 只有当前页、且这个令牌对得上时才算一次首帧；动画退场里的旧页面、
     * 同一帧里的后续重绘、后台恢复后的重画都返回 null。
     */
    @Synchronized
    fun rendered(token: Long, at: Long = clock()): Out.Render? {
        if (renderToken == NO_RENDER || token != renderToken) return null
        renderToken = NO_RENDER
        val current = page ?: return null
        return Out.Render(current, (at - renderStart).coerceAtLeast(0L))
    }

    /** 进程重建时清空（Telemetry 重新安装用）。 */
    @Synchronized
    fun reset() {
        page = null
        visibleSince = 0L
        active = false
        renderToken = NO_RENDER
        renderStart = 0L
    }

    private companion object {
        const val NO_RENDER = Long.MIN_VALUE
    }
}
