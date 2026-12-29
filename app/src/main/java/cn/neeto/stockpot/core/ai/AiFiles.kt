package cn.neeto.stockpot.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import cn.neeto.stockpot.core.importer.TableImport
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

    /**
     * 表格文件（Excel / CSV / TSV）：原文件原样留在应用私有目录，给模型看的是一份
     * 「表头 + 几行样例 + 列概况」的摘要（存在同名的 `.digest` 里）。
     *
     * 为什么不把整张表塞给模型：账单动辄上千行，又费 token 又容易抄错；
     * 真正导入时由本地按列映射重新读原文件，走和设置页导入同一套引擎。
     */
    fun importTable(context: Context, uri: Uri): AiAttachment? = runCatching {
        val name = queryName(context, uri) ?: "表格.xlsx"
        val raw = readCapped(context, uri, TableImport.MAX_BYTES) ?: return null
        if (raw.isEmpty()) return null
        val rows = TableImport.readTable(raw, name) ?: return null
        if (rows.isEmpty()) return null
        val ext = when {
            name.lowercase().endsWith(".xlsm") -> "xlsm"
            name.lowercase().endsWith(".tsv") -> "tsv"
            TableImport.looksLikeXlsx(raw) -> "xlsx"
            else -> "csv"
        }
        val file = File(dir(context), "tbl_" + UUID.randomUUID().toString().take(8) + "." + ext)
        file.writeBytes(raw)
        val digest = TableImport.digest(rows, name)
        File(file.absolutePath + DIGEST_SUFFIX).writeText(digest)
        AiAttachment(
            kind = AiAttachment.KIND_TABLE,
            name = name,
            path = file.absolutePath,
            rows = rows.size,
        )
    }.getOrNull()

    /**
     * 选文件入口的统一分发：图片另走 [importImage]，这里把「表格」和「文本」按文件类型分开。
     * 旧版 `.xls` 读不了，返回 null（上层提示另存为 .xlsx / CSV）。
     */
    fun importAny(context: Context, uri: Uri): AiAttachment? = runCatching {
        val name = queryName(context, uri).orEmpty()
        val lower = name.lowercase()
        val raw = readCapped(context, uri, maxOf(TableImport.MAX_BYTES, 4 * 1024 * 1024)) ?: return null
        if (raw.isEmpty()) return null
        when {
            lower.endsWith(".xls") && !TableImport.looksLikeXlsx(raw) -> return null
            lower.endsWith(".xlsx") || lower.endsWith(".xlsm") ||
                TableImport.looksLikeXlsx(raw) -> return importTableBytes(context, name.ifEmpty { "表格.xlsx" }, raw)
            lower.endsWith(".csv") || lower.endsWith(".tsv") -> {
                val rows = TableImport.readTable(raw, name) ?: return null
                if (rows.isEmpty()) return null
                // 只有一列的「表格」多半是普通文本（txt 改后缀），还给文本通道
                if (rows.maxOf { it.size } < 2 && rows.size < 3) return importTextBytes(context, name, raw)
                importTableBytes(context, name, raw)
            }
            lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".json") ||
                lower.endsWith(".log") || lower.endsWith(".yaml") || lower.endsWith(".yml") -> importTextBytes(context, name, raw)
            raw.take(2048).any { it == 0.toByte() } -> null
            else -> {
                // 没写后缀但像 CSV 的文本：行数不少于 3 且每行都有分隔符，就当表格
                if (looksLikeDelimited(raw)) importTableBytes(context, if (name.isEmpty()) "表格.csv" else name, raw)
                else importTextBytes(context, name.ifEmpty { "附件.txt" }, raw)
            }
        }
    }.getOrNull()

    private fun looksLikeDelimited(raw: ByteArray): Boolean {
        val text = runCatching { String(raw, Charsets.UTF_8) }.getOrNull() ?: return false
        if (text.any { it == '\u0000' }) return false
        val lines = text.lineSequence().filter { it.isNotBlank() }.take(6).toList()
        if (lines.size < 2) return false
        return lines.count { it.contains(',') || it.contains('\t') } >= 2
    }

    private fun importTableBytes(context: Context, name: String, raw: ByteArray): AiAttachment? {
        val rows = TableImport.readTable(raw, name) ?: return null
        if (rows.isEmpty()) return null
        val ext = when {
            name.lowercase().endsWith(".xlsm") -> "xlsm"
            name.lowercase().endsWith(".tsv") -> "tsv"
            TableImport.looksLikeXlsx(raw) -> "xlsx"
            else -> "csv"
        }
        val file = File(dir(context), "tbl_" + UUID.randomUUID().toString().take(8) + "." + ext)
        file.writeBytes(raw)
        File(file.absolutePath + DIGEST_SUFFIX).writeText(TableImport.digest(rows, name))
        return AiAttachment(kind = AiAttachment.KIND_TABLE, name = name, path = file.absolutePath, rows = rows.size)
    }

    private fun importTextBytes(context: Context, name: String, raw: ByteArray): AiAttachment? {
        if (raw.isEmpty()) return null
        if (raw.take(2048).any { it == 0.toByte() }) return null
        var text = String(raw, Charsets.UTF_8)
        // 支付宝 / 银行导出的 csv 常是 GBK：UTF-8 解出来全是替换符，换 GB18030 再读一遍
        if (text.count { it == '\uFFFD' } > 4 && name.lowercase().endsWith(".csv")) {
            text = runCatching { String(raw, java.nio.charset.Charset.forName("GB18030")) }.getOrDefault(text)
        }
        val body = text.take(MAX_TEXT)
        val file = File(dir(context), "txt_" + UUID.randomUUID().toString().take(8) + ".txt")
        file.writeText(body)
        return AiAttachment(kind = AiAttachment.KIND_FILE, name = name, path = file.absolutePath, chars = body.length)
    }

    private fun readCapped(context: Context, uri: Uri, cap: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > cap) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }.getOrNull()

    /** 给模型看的表格摘要；没有摘要文件（老附件 / 被清掉）就现读原表生成一份 */
    fun tableDigest(path: String): String {
        runCatching { File(path + DIGEST_SUFFIX).readText() }.getOrNull()?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return runCatching {
            val file = File(path)
            val rows = TableImport.readTable(file.readBytes(), file.name) ?: return ""
            TableImport.digest(rows, file.name)
        }.getOrDefault("")
    }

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
            val digest = File(path + DIGEST_SUFFIX)
            if (digest.exists() && digest.absolutePath.contains("/ai/att/")) digest.delete()
        }
    }

    private const val DIGEST_SUFFIX = ".digest"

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
