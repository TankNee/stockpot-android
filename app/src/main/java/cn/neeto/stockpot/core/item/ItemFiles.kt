package cn.neeto.stockpot.core.item

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 物品图片的落盘。
 *
 * 存 `filesDir/items/`，账本里只记文件名——一份账本会被同步到服务器、
 * 导出成 JSON，把几 MB 的照片写进去，同步一下就废了。
 *
 * 命名：`<itemId>-src.jpg` 原图、`<itemId>-card.png` 白边展示图。
 * 同一件物品重拍就覆盖同名文件，不留垃圾。
 */
object ItemFiles {

    private const val DIR = "items"

    /** 长边压到这么长就够了：卡片上显示 160dp，高清屏也就 500px 左右 */
    private const val MAX_SOURCE_SIDE = 1400

    /** 缩略图缓存：一屏十几张卡片，滚动时别每次都从磁盘解 JPEG */
    private val cache = ConcurrentHashMap<String, Bitmap>()

    private fun dir(context: Context): File =
        File(context.filesDir, DIR).apply { if (!exists()) mkdirs() }

    fun fileOf(context: Context, name: String): File = File(dir(context), name)

    fun sourceName(itemId: String) = "$itemId-src.jpg"

    /**
     * 展示图的名字带时间戳：同一件物品重拍之后文件名变了，Compose 那边
     * 不用手动清缓存也知道该重新加载；旧的那张由调用方顺手删掉。
     */
    fun cardName(itemId: String, version: Long = System.currentTimeMillis()) = "$itemId-card-$version.png"

    /**
     * 存原图：等比缩到长边 1400 再压 JPEG。
     * 名字里带 id，重拍直接覆盖——旧图不会留在磁盘上。
     */
    fun saveSource(context: Context, itemId: String, bitmap: Bitmap): String {
        val scaled = scaleTo(bitmap, MAX_SOURCE_SIDE)
        val name = sourceName(itemId)
        fileOf(context, name).outputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        cache[name] = scaled
        return name
    }

    /** 存白边展示图：PNG，要有透明背景，不能压 JPEG */
    fun saveCard(context: Context, itemId: String, bitmap: Bitmap): String {
        val name = cardName(itemId)
        fileOf(context, name).outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        cache[name] = bitmap
        return name
    }    fun load(context: Context, name: String): Bitmap? {
        if (name.isBlank()) return null
        cache[name]?.let { return it }
        val file = fileOf(context, name)
        if (!file.exists()) return null
        val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        cache[name] = bitmap
        return bitmap
    }

    fun dropCache(name: String) {
        cache.remove(name)
    }

    fun delete(context: Context, vararg names: String) {
        names.forEach { name ->
            if (name.isBlank()) return@forEach
            cache.remove(name)
            runCatching { fileOf(context, name).delete() }
        }
    }

    fun scaleTo(bitmap: Bitmap, maxSide: Int): Bitmap {
        val long = maxOf(bitmap.width, bitmap.height)
        if (long <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / long
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
