package cn.neeto.stockpot.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * 附件：图片压一压再存成自己的文件，文本文件原样存下来。
 *
 * 不把原图存进聊天记录（那是 base64，几 MB 起步，翻一次历史卡一次），
 * 也不直接引用相册的 uri——那个授权活不过一次清理。存一份自己的副本最省心。
 */
object AiFiles {

    /** 转给模型之前先把长边压到这里。再大也只是烧 token，看不清的东西压小了还是看不清 */
    private const val MAX_EDGE = 1400
    private const val JPEG_QUALITY = 82
    /** 文本文件最多读这么多字：再长的该自己截，读进来只会把上下文冲掉 */
    private const val MAX_TEXT = 40_000

    fun dir(context: Context): File {
        val d = File(context.filesDir, "ai/att")
        if (!d.exists()) d.mkdirs()
        return d
    }

    /** 相册里挑的一张图：解码 → 按长边缩到 1400 → 存成 jpg */
    fun importImage(context: Context, uri: Uri): AiAttachment? = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        // 先只读尺寸，决定要不要抽样；一张 4000px 的原图直接解码能吃掉几十兆
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = sampleSize(bounds.outWidth, bounds.outHeight)
        val bitmap = BitmapFactory.decodeByteArray(
            raw,
            0,
            raw.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        val scaled = scaleDown(bitmap)
        val file = File(dir(context), "img_" + UUID.randomUUID().toString().take(8) + ".jpg")
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            file.writeBytes(out.toByteArray())
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()

        val name = queryName(context, uri) ?: "图片.jpg"
        AiAttachment(kind = AiAttachment.KIND_IMAGE, name = name, path = file.absolutePath)
    }.getOrNull()

    /** 文本文件：能当文本读的留下前 4 万字，读不了的（压缩包、pdf、docx）返回 null 让上层提示 */
    fun importFile(context: Context, uri: Uri): AiAttachment? = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (raw.isEmpty()) return null
        // 带 NUL 的当二进制：让它假装是文本，模型只会读出一堆乱码
        if (raw.take(2048).any { it == 0.toByte() }) return null
        val text = String(raw, Charsets.UTF_8)
        val body = text.take(MAX_TEXT)
        val name = queryName(context, uri) ?: "附件.txt"
        val file = File(dir(context), "txt_" + UUID.randomUUID().toString().take(8) + ".txt")
        file.writeText(body)

        AiAttachment(
            kind = AiAttachment.KIND_FILE,
            name = name,
            path = file.absolutePath,
            chars = body.length,
        )
    }.getOrNull()

    /** 图片转成 data URL：OpenAI 兼容接口只认这个，不认本地路径 */
    fun dataUrl(path: String): String? = runCatching {
        val bytes = File(path).readBytes()
        if (bytes.isEmpty()) return null
        "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }.getOrNull()

    fun readText(path: String): String = runCatching { File(path).readText() }.getOrDefault("")

    /** 删掉某条对话的附件：只删聊天目录下的，别的一律不碰 */
    fun delete(path: String) {
        runCatching {
            val file = File(path)
            if (file.exists() && file.absolutePath.contains("/ai/att/")) file.delete()
        }
    }

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= MAX_EDGE) {
            longest /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_EDGE) return bitmap
        val ratio = MAX_EDGE.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    private fun queryName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
}
