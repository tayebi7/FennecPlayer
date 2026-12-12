package com.tayebi7.fennecplayer.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.tayebi7.fennecplayer.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * عميل خفيف لدوال Supabase Edge Functions. لا يحمل أي مفتاح سري:
 * الدوال تتحقق برمز الجهاز/رمز الجلسة، والتطبيق لا يعرف service role.
 */
object SupabaseClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    val baseUrl: String get() = BuildConfig.FENNEC_API_BASE_URL.trim().trimEnd('/')
    val isConfigured: Boolean get() = baseUrl.startsWith("http")

    /** استدعاء دالة: POST /functions/v1/<name> بجسم JSON. يرمي IOException برسالة الخادم عند الفشل. */
    fun call(function: String, body: String = "{}"): JsonObject {
        val req = Request.Builder()
            .url("$baseUrl/functions/v1/$function")
            .header("Accept", "application/json")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val parsed = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
            if (!r.isSuccessful) throw IOException(parsed?.get("error")?.asString ?: "HTTP ${r.code}")
            return parsed ?: throw IOException("Invalid response")
        }
    }
}
