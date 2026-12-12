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
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.tayebi7.fennecplayer.data.PlaylistStore
import com.tayebi7.fennecplayer.data.RemotePlaylistRepository
import com.tayebi7.fennecplayer.data.SupabaseClient
import com.tayebi7.fennecplayer.data.Repo
import com.tayebi7.fennecplayer.ui.applySystemBarsPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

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
        if (!SupabaseClient.isConfigured) {
            qrProgress.visibility = View.GONE
            statusText.setText(R.string.rp_not_configured)
            return
        }
        qrProgress.visibility = View.VISIBLE
        statusText.setText(R.string.rp_creating)
        pairJob = lifecycleScope.launch {
            try {
                val session = withContext(Dispatchers.IO) { RemotePlaylistRepository.createSession() }
                deviceToken = session.deviceToken
                val code = session.code
                val pairUrl = session.pairUrl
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
                val st = withContext(Dispatchers.IO) { RemotePlaylistRepository.status(token) }
                when (st.status) {
                    "pending" -> {
                        if (!handlingRequest) {
                            handlingRequest = true
                            askApproval(st.requestId ?: return, st.name, st.type)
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

    private fun askApproval(requestId: String, nameIn: String?, typeIn: String?) {
        val name = nameIn ?: "Playlist"
        val type = typeIn ?: "IPTV"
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
                val playlist = withContext(Dispatchers.IO) { RemotePlaylistRepository.approve(token, requestId) }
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
                withContext(Dispatchers.IO) { RemotePlaylistRepository.reject(token, requestId) }
            }
            statusText.setText(R.string.rp_rejected)
        }
    }

    private fun makeQr(value: String, size: Int): Bitmap {
        val matrix = MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) pixels[y * size + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
