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
        val next = if (PlaylistStore.load(this) == null) ActivationActivity::class.java else LiveTvActivity::class.java
        startActivity(Intent(this, next))
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        findViewById<View>(R.id.splashContent).animate().alpha(1f).setDuration(700).start()
        handler.postDelayed(go, 1300)
    }

    override fun onDestroy() {
        handler.removeCallbacks(go)
        super.onDestroy()
    }
}
