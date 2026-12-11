package com.tayebi7.fennecplayer

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.tayebi7.fennecplayer.data.PlaylistStore

/** شاشة البداية: شعار بظهور تدريجي ثم الانتقال إلى القنوات (أو شاشة الدخول إن لم توجد قائمة). */
class SplashActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val go = Runnable {
        val next = if (PlaylistStore.load(this) == null) RemotePairingActivity::class.java else HomeActivity::class.java
        startActivity(Intent(this, next))
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        com.tayebi7.fennecplayer.network.XtreamApiService.restoreUserAgent(this)
        findViewById<View>(R.id.splashContent).animate().alpha(1f).setDuration(700).start()
        val crash = java.io.File(filesDir, "crash.txt")
        if (crash.exists()) {
            val text = runCatching { crash.readText() }.getOrDefault("")
            crash.delete()
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.crash_title)
                .setMessage(text.take(1200))
                .setPositiveButton(R.string.close) { _, _ -> handler.postDelayed(go, 200) }
                .setCancelable(false)
                .show()
        } else {
            handler.postDelayed(go, 1300)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(go)
        super.onDestroy()
    }
}
