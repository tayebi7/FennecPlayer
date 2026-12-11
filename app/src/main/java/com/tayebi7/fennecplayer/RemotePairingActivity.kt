package com.tayebi7.fennecplayer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.tayebi7.fennecplayer.data.Playlist
import com.tayebi7.fennecplayer.data.PlaylistStore
import com.tayebi7.fennecplayer.data.PlaylistType
import com.tayebi7.fennecplayer.data.Repo
import com.tayebi7.fennecplayer.ui.applySystemBarsPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * إضافة قائمة عن بُعد: رمز QR + رمز من 8 أرقام. بيانات الاشتراك لا توضع داخل QR،
 * وتصل مشفّرة من الخادم بعد موافقة صريحة من المستخدم على هذا الجهاز.
 */
class RemotePairingActivity : AppCompatActivity() {
    private lateinit var qrImage: ImageView
    private lateinit var qrProgress: View
    private lateinit var codeText: TextView
    private lateinit var statusText: TextView
    private var deviceToken: String? = null
    private var handlingRequest = false
    private var pairJob: Job? = null

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val baseUrl: String get() = BuildConfig.FENNEC_API_BASE_URL.trim().trimEnd('/')

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_remote_pairing)
        findViewById<View>(R.id.rpRoot).applySystemBarsPadding()
        qrImage = findViewById(R.id.qrImage)
        qrProgress = findViewById(R.id.qrProgress)
        codeText = findViewById(R.id.codeText)
        statusText = findViewById(R.id.statusText)

        findViewById<Button>(R.id.btnManual).setOnClickListener {
            startActivity(Intent(this, ActivationActivity::class.java))
        }
        findViewById<Button>(R.id.btnNewCode).setOnClickListener { startPairing() }
        findViewById<View>(R.id.btnManual).requestFocus()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (PlaylistStore.load(this@RemotePairingActivity) == null) finishAffinity() else finish()
            }
        })
        startPairing()
    }

    override fun onResume() {
        super.onResume()
        // عاد المستخدم من الإدخال اليدوي وقد حفظ قائمة
        if (PlaylistStore.load(this) != null && !handlingRequest) goHome()
    }

    private fun goHome() {
        startActivity(Intent(this, HomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        })
        finish()
    }

    private fun startPairing() {
        pairJob?.cancel()
        handlingRequest = false
        deviceToken = null
        qrImage.setImageDrawable(null)
        findViewById<View>(R.id.qrBox).setBackgroundColor(0x14000000)
        codeText.text = "---- ----"
        if (baseUrl.isEmpty() || baseUrl.contains("YOUR-RENDER-SERVICE")) {
            qrProgress.visibility = View.GONE
            statusText.setText(R.string.rp_not_configured)
            return
        }
        qrProgress.visibility = View.VISIBLE
        statusText.setText(R.string.rp_creating)
        pairJob = lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { api("POST", "/api/pairings/start", "{}") }
                val code = result.get("pairingCode").asString
                deviceToken = result.get("deviceToken").asString
                val pairUrl = result.get("pairUrl").asString
                codeText.text = code.chunked(4).joinToString(" ")
                qrImage.setImageBitmap(makeQr(pairUrl, 560))
                findViewById<View>(R.id.qrBox).setBackgroundColor(Color.WHITE)
                qrProgress.visibility = View.GONE
                statusText.setText(R.string.rp_hint)
                pollForRequest()
            } catch (e: Exception) {
                qrProgress.visibility = View.GONE
                statusText.text = getString(R.string.rp_fail, e.message ?: "?")
            }
        }
    }

    private suspend fun pollForRequest() {
        val token = deviceToken ?: return
        while (lifecycleScope.coroutineContext.isActive) {
            delay(3000)
            try {
                val status = withContext(Dispatchers.IO) { api("GET", "/api/pairings/status", token = token) }
                when (status.get("status")?.asString) {
                    "pending" -> {
                        if (!handlingRequest) {
                            handlingRequest = true
                            askApproval(status.get("requestId").asString, status.getAsJsonObject("playlist"))
                        }
                        return
                    }
                    "expired" -> { statusText.setText(R.string.rp_expired); return }
                    "rejected" -> { statusText.setText(R.string.rp_rejected); return }
                }
            } catch (_: Exception) {
                // انقطاع مؤقت: نعيد المحاولة حتى انتهاء الرمز
            }
        }
    }

    private fun askApproval(requestId: String, info: JsonObject?) {
        val name = info?.get("name")?.asString ?: "Playlist"
        val type = info?.get("type")?.asString ?: "IPTV"
        AlertDialog.Builder(this)
            .setTitle(R.string.rp_ap_title)
            .setMessage(getString(R.string.rp_ap_msg, name, type))
            .setCancelable(false)
            .setPositiveButton(R.string.rp_allow) { _, _ -> approve(requestId) }
            .setNegativeButton(R.string.rp_deny) { _, _ -> reject(requestId) }
            .show()
    }

    private fun approve(requestId: String) {
        lifecycleScope.launch {
            statusText.setText(R.string.rp_verifying)
            try {
                val token = deviceToken ?: throw IOException("no session")
                val response = withContext(Dispatchers.IO) {
                    api("POST", "/api/pairings/approve", """{"requestId":"$requestId"}""", token)
                }
                val p = response.getAsJsonObject("playlist")
                val isM3u = p.get("type")?.asString == "M3U"
                val playlist = Playlist(
                    name = p.get("name")?.asString ?: "Fennec IPTV",
                    type = if (isM3u) PlaylistType.M3U else PlaylistType.XTREAM,
                    server = p.get("server")?.asString ?: "",
                    username = p.get("username")?.asString ?: "",
                    password = p.get("password")?.asString ?: "",
                    m3uUrl = p.get("m3uUrl")?.asString ?: ""
                )
                val error = Repo.verify(this@RemotePairingActivity, playlist)
                if (error != null) throw IOException(error)
                PlaylistStore.save(this@RemotePairingActivity, playlist)
                Toast.makeText(this@RemotePairingActivity, R.string.rp_ok, Toast.LENGTH_LONG).show()
                goHome()
            } catch (e: Exception) {
                statusText.text = getString(R.string.rp_verify_fail, e.message ?: "?")
                handlingRequest = false
            }
        }
    }

    private fun reject(requestId: String) {
        lifecycleScope.launch {
            runCatching {
                val token = deviceToken ?: return@runCatching
                withContext(Dispatchers.IO) { api("POST", "/api/pairings/reject", """{"requestId":"$requestId"}""", token) }
            }
            statusText.setText(R.string.rp_rejected)
        }
    }

    private fun api(method: String, path: String, json: String? = null, token: String? = null): JsonObject {
        val builder = Request.Builder().url(baseUrl + path).header("Accept", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (method == "POST") builder.post((json ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType())) else builder.get()
        http.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val parsed = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
            if (!response.isSuccessful) throw IOException(parsed?.get("error")?.asString ?: "HTTP ${response.code}")
            return parsed ?: throw IOException("Invalid response")
        }
    }

    private fun makeQr(value: String, size: Int): Bitmap {
        val matrix = MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) pixels[y * size + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
