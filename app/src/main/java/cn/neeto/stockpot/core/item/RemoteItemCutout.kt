package cn.neeto.stockpot.core.item

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * 云端抠图：把照片发给自己的服务器，拿回一张透明背景的 PNG，再在本机套白边。
 *
 * 为什么白边还在本机做：白边粗细、底色、留白都是用户能调的设置项，
 * 每次调都要重算；放在手机上算不用再传一次图，也省服务器 CPU。
 * 服务器只负责它擅长的那件事——认出主体。
 *
 * 照片会离开手机（发到用户自己的服务器），设置里会明说这一点。
 */
class RemoteItemCutout(
    /** 服务器地址，一般是同步用的那个；末尾斜杠会被去掉 */
    private val baseUrl: () -> String,
) : ItemCutout {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            // 手机上传 + 服务端 CPU 推理，给足 60 秒；超时就说超时，别一直转
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(cn.neeto.stockpot.core.telemetry.Telemetry.apiInterceptor)
            .build()
    }

    override suspend fun render(source: Bitmap, spec: CutoutSpec): Result<CutoutOutcome> =
        withContext(Dispatchers.IO) {
            runCatching {
                val scaled = ItemFiles.scaleTo(source, spec.maxSide)
                val jpeg = ByteArrayOutputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    out.toByteArray()
                }
                val payload = buildJsonObject {
                    put("image", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                }.toString()
                val request = Request.Builder()
                    .url("${baseUrl().trim().trimEnd('/')}/api/v1/item/cutout")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .build()

                http.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        // 服务端把原因写在 error 里（模型没装、图太大…），直接透给用户
                        val why = runCatching {
                            Json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull()
                        error(why?.takeIf { it.isNotBlank() } ?: "抠图服务返回 ${response.code}")
                    }
                    val png = runCatching {
                        Json.parseToJsonElement(body).jsonObject["png"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: error("抠图服务没返回图片")
                    val bytes = Base64.decode(png, Base64.DEFAULT)
                    val foreground = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: error("抠图结果读不出来")
                    LocalItemCutout.composeFromAlpha(foreground, spec)
                }
            }
        }
}
