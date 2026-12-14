package cn.neeto.stockpot.core.item

import android.graphics.Bitmap
import android.graphics.Color

/** 展示图的底色 */
enum class ItemBackdrop { TRANSPARENT, WHITE }

enum class CutoutMode {
    /** 先试着抠主体，抠不出来（背景太乱）就退回相框 */
    AUTO,

    /** 一定要抠 */
    CUT,

    /** 不抠，整张照片装进白边相框 */
    FRAME,
}

/**
 * 生成一张物品展示图的参数。
 *
 * 数值都是「处理后图片」的像素：外面传 dp 之前先按显示尺寸折算一下，
 * 或者直接用默认值——默认值是按 900px 长边调过的。
 */
data class CutoutSpec(
    /** 白边粗细，0 就是不加白边 */
    val edgePx: Int = 12,
    /** 背景色容差：越大抠得越狠，也越容易把浅色物品啃掉一块 */
    val tolerance: Int = 46,
    /** 四周留白占长边的比例 */
    val padding: Float = 0.10f,
    val backdrop: ItemBackdrop = ItemBackdrop.TRANSPARENT,
    /** 处理时长边上限。越大越细，也越慢 */
    val maxSide: Int = 900,
    val mode: CutoutMode = CutoutMode.AUTO,
)

/**
 * 物品白边展示图的能力口子。
 *
 * 两个实现：
 * - [LocalItemCutout]：本机算法，离线、照片不出设备，背景干净时效果够用；
 * - [RemoteItemCutout]：把图送到自己的服务器上跑分割模型，背景再乱也能抠准。
 *
 * 界面和 AI 两侧都只认这个接口，换实现时它们一行都不用改。
 */
interface ItemCutout {
    /**
     * [CutoutOutcome.subjectFound] 为 false 时 [CutoutOutcome.bitmap] 就是原图——
     * 界面拿它提示「这张没认出主体」，别让用户以为白底图生成坏了。
     */
    suspend fun render(source: Bitmap, spec: CutoutSpec = CutoutSpec()): Result<CutoutOutcome>
}

/** 一次抠图的结果：图 + 到底认没认出主体 */
data class CutoutOutcome(val bitmap: Bitmap, val subjectFound: Boolean)

/**
 * 本机实现：从四边泛洪找背景，剩下的当主体，再往外扩一圈白边。
 *
 * 为什么不上模型：模型要下几十 MB、要 GMS，且拉不下来就整页废掉。
 * 拍物品大多在桌面、白纸、纯色台面上，泛洪 + 最大连通域已经够用；
 * 认不出来的时候（背景太花）自动退回「相框」模式，至少不会出白图。
 */
object LocalItemCutout : ItemCutout {

    override suspend fun render(source: Bitmap, spec: CutoutSpec): Result<CutoutOutcome> = runCatching {
        val work = ItemFiles.scaleTo(source, spec.maxSide)
        val w = work.width
        val h = work.height
        if (w <= 2 || h <= 2) return@runCatching CutoutOutcome(work, false)

        // 「不抠」就是原图，不套白底白框：认不出主体时给一块白底方块，
        // 比直接放原图难看得多，用户要的是「别搞那么多背景」
        if (spec.mode == CutoutMode.FRAME) return@runCatching CutoutOutcome(work, false)

        val px = IntArray(w * h)
        work.getPixels(px, 0, w, 0, 0, w, h)
        val backdrop = estimateBackdrop(px, w, h)
        val mask = foregroundMask(px, w, h, backdrop, spec.tolerance)
        val usable = mask != null && believable(mask)
        if (!usable) {
            if (spec.mode == CutoutMode.CUT) error("这张图的背景太杂，认不出物品轮廓")
            return@runCatching CutoutOutcome(work, false)
        }
        val soft = blurAlpha(mask!!, w, h)
        CutoutOutcome(composeCard(px, w, h, mask, soft, spec), true)
    }

    /* ------------------------------ 背景估计 ------------------------------ */

    /**
     * 取四边各 6% 宽的一条带，逐通道求中位数。
     * 中位数而不是平均值：画面里偶尔压着一根手指、一个杯子，平均数会被它拉走。
     */
    private fun estimateBackdrop(px: IntArray, w: Int, h: Int): Int {
        val bandX = (w * 0.06f).toInt().coerceAtLeast(1)
        val bandY = (h * 0.06f).toInt().coerceAtLeast(1)
        val step = ((w + h) / 400).coerceAtLeast(1)
        val cap = ((w + h) / step * 4 + 64).coerceAtLeast(64)
        val samplesR = ArrayList<Int>(cap)
        val samplesG = ArrayList<Int>(cap)
        val samplesB = ArrayList<Int>(cap)
        fun take(x: Int, y: Int) {
            val c = px[y * w + x]
            samplesR.add(Color.red(c))
            samplesG.add(Color.green(c))
            samplesB.add(Color.blue(c))
        }
        for (y in 0 until h step step) {
            for (x in 0 until bandX) take(x, y)
            for (x in w - bandX until w) take(x, y)
        }
        for (x in 0 until w step step) {
            for (y in 0 until bandY) take(x, y)
            for (y in h - bandY until h) take(x, y)
        }
        fun median(list: ArrayList<Int>): Int {
            list.sort()
            return list[list.size / 2]
        }
        return Color.rgb(median(samplesR), median(samplesG), median(samplesB))
    }

    private fun distance(a: Int, b: Int): Int {
        val dr = kotlin.math.abs(Color.red(a) - Color.red(b))
        val dg = kotlin.math.abs(Color.green(a) - Color.green(b))
        val db = kotlin.math.abs(Color.blue(a) - Color.blue(b))
        // 取三通道里差最多的那个：比欧氏距离宽容，浅色渐变上不会漏
        return maxOf(dr, dg, db)
    }

    /* ------------------------------ 主体掩膜 ------------------------------ */

    /**
     * 四边泛洪：贴着画布边缘、颜色接近背景色的像素连成一片，都算背景。
     * 返回 null 表示一个背景像素都没有（整张图都是主体，抠了也没意义）。
     */
    private fun foregroundMask(px: IntArray, w: Int, h: Int, backdrop: Int, tolerance: Int): BooleanArray? {
        val background = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        // 除了「和背景色像」，还允许「和已经判定成背景的邻居像」——
        // 桌面上那种从白到灰的渐变，单看绝对色差会一路超标，
        // 但每一步的局部差很小，跟着长过去就吃干净了
        val localTolerance = (tolerance / 3).coerceAtLeast(12)
        fun push(x: Int, y: Int, from: Int) {
            val i = y * w + x
            if (background[i]) return
            val nearBackdrop = distance(px[i], backdrop) <= tolerance
            val nearNeighbor = from >= 0 && distance(px[i], px[from]) <= localTolerance
            if (!nearBackdrop && !nearNeighbor) return
            background[i] = true
            queue[tail++] = i
        }
        for (x in 0 until w) {
            push(x, 0, -1)
            push(x, h - 1, -1)
        }
        for (y in 0 until h) {
            push(0, y, -1)
            push(w - 1, y, -1)
        }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            if (x > 0) push(x - 1, y, i)
            if (x < w - 1) push(x + 1, y, i)
            if (y > 0) push(x, y - 1, i)
            if (y < h - 1) push(x, y + 1, i)
        }
        var bgCount = 0
        for (b in background) if (b) bgCount++
        if (bgCount == 0) return null
        val mask = BooleanArray(w * h) { !background[it] }
        return largestRegion(mask, w, h)
    }

    /** 只留最大的一块（8 连通），桌面上的杂点、反光不至于跟着一起进图。 */
    private fun largestRegion(mask: BooleanArray, w: Int, h: Int): BooleanArray {
        val seen = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        var best: IntArray? = null
        var bestSize = 0
        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                val y = i / w
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                        val ni = ny * w + nx
                        if (!mask[ni] || seen[ni]) continue
                        seen[ni] = true
                        queue[tail++] = ni
                    }
                }
            }
            if (tail > bestSize) {
                bestSize = tail
                best = queue.copyOf(tail)
            }
        }
        if (best == null) return mask
        val kept = BooleanArray(mask.size)
        best.forEach { kept[it] = true }
        return kept
    }

    /** 主体占 2%~90% 才可信；剩一点点或几乎满屏，都不像抠成功。 */
    private fun believable(mask: BooleanArray): Boolean {
        val count = mask.count { it }
        val ratio = count.toFloat() / mask.size
        return ratio in 0.02f..0.90f
    }

    /* ------------------------------ 出图 ------------------------------ */

    /**
     * 云端抠图回来的图已经是透明的（背景 alpha=0），这里把它的 alpha 当掩膜，
     * 套上同一套白边和留白——两条路出来的卡片长得一样。
     */
    internal fun composeFromAlpha(foreground: Bitmap, spec: CutoutSpec): CutoutOutcome {
        val w = foreground.width
        val h = foreground.height
        if (w <= 2 || h <= 2) return CutoutOutcome(foreground, false)
        val px = IntArray(w * h)
        foreground.getPixels(px, 0, w, 0, 0, w, h)
        val soft = IntArray(w * h) { (px[it] ushr 24) and 0xFF }
        val mask = BooleanArray(w * h) { soft[it] > 8 }
        // 整张几乎不透明 = 服务端给的还是原图（或者解码时丢了 alpha）：
        // 这时候再套白边就是把一整块照片框起来，不如直接交原图
        val ratio = mask.count { it }.toFloat() / mask.size
        if (ratio > 0.92f || ratio < 0.02f) return CutoutOutcome(foreground, false)
        return CutoutOutcome(composeCard(px, w, h, mask, soft, spec), true)
    }

    /** 取包围盒：没有前景就返回 null */
    internal fun boundsOf(mask: BooleanArray, w: Int, h: Int): IntArray? {
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (i in mask.indices) {
            if (!mask[i]) continue
            val x = i % w
            val y = i / w
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        if (maxX < minX || maxY < minY) return null
        return intArrayOf(minX, minY, maxX, maxY)
    }

    /**
     * 拿一张「前景掩膜」合成展示图：主体原色 + 软边 alpha，外面扩一圈白边，四周留白。
     *
     * 本机算法和云端抠图共用这一段——[softAlpha] 是自己模糊出来的 0~255 软掩膜，
     * 云端那边直接拿返回图的 alpha 通道填进来。所以两条路出来的卡片长得一模一样。
     */
    internal fun composeCard(
        px: IntArray,
        w: Int,
        h: Int,
        mask: BooleanArray,
        softAlpha: IntArray,
        spec: CutoutSpec,
    ): Bitmap {
        val box = boundsOf(mask, w, h)
        if (box == null) {
            val plain = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            plain.setPixels(px, 0, w, 0, 0, w, h)
            return plain
        }
        val minX = box[0]
        val minY = box[1]
        val bw = box[2] - minX + 1
        val bh = box[3] - minY + 1

        // 裁到包围盒，后面的膨胀/羽化都在这一小块上做，省一半时间
        val local = BooleanArray(bw * bh)
        val localSoft = IntArray(bw * bh)
        for (y in 0 until bh) {
            val row = (y + minY) * w + minX
            for (x in 0 until bw) {
                local[y * bw + x] = mask[row + x]
                localSoft[y * bw + x] = softAlpha[row + x]
            }
        }

        val edge = spec.edgePx.coerceAtLeast(0)
        val dilated = if (edge > 0) dilate(local, bw, bh, edge) else local
        val softEdge = if (edge > 0) blurAlpha(dilated, bw, bh) else localSoft

        val pad = (maxOf(w, h) * spec.padding).toInt().coerceAtLeast(0) + edge
        val ow = bw + pad * 2
        val oh = bh + pad * 2
        val out = IntArray(ow * oh)

        val back = if (spec.backdrop == ItemBackdrop.WHITE) Color.WHITE else Color.TRANSPARENT
        for (y in 0 until oh) {
            val ly = y - pad
            for (x in 0 until ow) {
                val lx = x - pad
                out[y * ow + x] = if (lx in 0 until bw && ly in 0 until bh) {
                    val li = ly * bw + lx
                    val a = localSoft[li]
                    if (a > 0) {
                        // 主体：原色 + 软边 alpha，边缘不会有一圈硬锯齿
                        val c = px[(ly + minY) * w + (lx + minX)]
                        val alpha = a.coerceIn(0, 255)
                        (c and 0x00FFFFFF) or (alpha shl 24)
                    } else if (dilated[li]) {
                        // 白边：主体外围那一圈
                        val ea = softEdge[li].coerceIn(0, 255)
                        (0x00FFFFFF) or (ea shl 24)
                    } else {
                        back
                    }
                } else {
                    back
                }
            }
        }
        return Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
    }

    /* ------------------------------ 形态学 ------------------------------ */

    /**
     * 方形结构元膨胀，分离成「先横后竖」两遍。
     * 逐像素扫整个窗口是 radius² 的活，900px 图能卡上几秒；用单调队列滑窗是线性的。
     */
    private fun dilate(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val radius = r.coerceAtLeast(1)
        // 横向两遍（左→右、右→左），再纵向两遍：四个方向都扫过一遍，
        // 结果正好是半径 radius 的方形膨胀，复杂度还是线性的
        val horiz = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var last = -1
            for (x in 0 until w) {
                if (src[row + x]) last = x
                if (last >= x - radius) horiz[row + x] = true
            }
            last = -1
            for (x in w - 1 downTo 0) {
                if (src[row + x]) last = x
                if (last >= 0 && last <= x + radius) horiz[row + x] = true
            }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var last = -1
            for (y in 0 until h) {
                val i = y * w + x
                if (horiz[i]) last = y
                if (last >= y - radius) out[i] = true
            }
            last = -1
            for (y in h - 1 downTo 0) {
                val i = y * w + x
                if (horiz[i]) last = y
                if (last >= 0 && last <= y + radius) out[i] = true
            }
        }
        return out
    }

    /** 3×3 均值模糊两遍：把布尔掩膜变成 0~255 的软边，边界不会像剪纸。 */
    private fun blurAlpha(mask: BooleanArray, w: Int, h: Int): IntArray {
        var current = IntArray(mask.size) { if (mask[it]) 255 else 0 }
        repeat(2) {
            val next = IntArray(mask.size)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sum = 0
                    var n = 0
                    for (dy in -1..1) {
                        val ny = y + dy
                        if (ny < 0 || ny >= h) continue
                        for (dx in -1..1) {
                            val nx = x + dx
                            if (nx < 0 || nx >= w) continue
                            sum += current[ny * w + nx]
                            n++
                        }
                    }
                    next[y * w + x] = sum / n
                }
            }
            current = next
        }
        return current
    }
}
