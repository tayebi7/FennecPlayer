package com.tayebi7.fennecplayer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tayebi7.fennecplayer.data.AppSettings
import com.tayebi7.fennecplayer.data.Resume
import com.tayebi7.fennecplayer.player.FennecPlayerManager

/** مشغل ملء الشاشة للأفلام والحلقات، مع الانتقال التلقائي للعنصر التالي. */
class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var tvTitle: TextView
    private var player: ExoPlayer? = null

    private var titles: List<String> = emptyList()
    private var urls: List<String> = emptyList()
    private var index = 0
    private var position = 0L
    private var aspect = 0
    private val triedHls = HashSet<Int>()
    private var uaIdx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.playerView)
        tvTitle = findViewById(R.id.tvTitle)

        if (pendingUrls.isNotEmpty()) { titles = pendingTitles; urls = pendingUrls }
        else { titles = lastTitles; urls = lastUrls }
        lastTitles = titles; lastUrls = urls; pendingTitles = emptyList(); pendingUrls = emptyList()
        index = savedInstanceState?.getInt("index") ?: intent.getIntExtra(EXTRA_INDEX, 0)
        position = savedInstanceState?.getLong("pos") ?: 0L

        if (urls.isEmpty()) {
            finish()
            return
        }
        hideSystemBars()
        playerView.requestFocus()

        aspect = AppSettings.aspect(this)
        applyAspect()
        findViewById<View>(R.id.btnAspect).setOnClickListener {
            aspect = (aspect + 1) % 3
            applyAspect()
        }
    }

    private fun applyAspect() {
        playerView.resizeMode = when (aspect) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStart() {
        super.onStart()
        startPlayer()
    }

    private fun startPlayer() {
        if (urls.isEmpty()) return
        val p = FennecPlayerManager.createPlayer(this, FennecPlayerManager.USER_AGENTS[uaIdx])
        player = p
        playerView.player = p
        val start = index.coerceIn(0, urls.size - 1)
        // متابعة المشاهدة من آخر نقطة محفوظة
        val startPos = if (position > 0) position else Resume.position(this, urls[start])
        p.setMediaItems(urls.map { MediaItem.fromUri(it) }, start, startPos)
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateTitle(p.currentMediaItemIndex)
            }

            override fun onPlayerError(error: PlaybackException) {
                val i = p.currentMediaItemIndex
                val u = urls.getOrNull(i).orEmpty()
                if (u.endsWith(".ts", true) && !triedHls.contains(i)) {
                    triedHls.add(i)
                    val pos = p.currentPosition
                    p.replaceMediaItem(i, MediaItem.fromUri(u.dropLast(3) + ".m3u8"))
                    p.seekTo(i, 0L)
                    p.prepare(); p.playWhenReady = true
                    return
                }
                if (uaIdx < FennecPlayerManager.USER_AGENTS.size - 1) {
                    // جرّب وكيل مستخدم آخر بنفس العنصر
                    uaIdx++
                    triedHls.clear()
                    index = i
                    position = 0
                    p.release()
                    player = null
                    playerView.player = null
                    startPlayer()
                    return
                }
                Toast.makeText(this@PlayerActivity, getString(R.string.play_error, FennecPlayerManager.describe(error)), Toast.LENGTH_LONG).show()
            }
        })
        updateTitle(p.currentMediaItemIndex)
        p.prepare()
        p.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        player?.let {
            index = it.currentMediaItemIndex
            position = it.currentPosition
            urls.getOrNull(index)?.let { u -> Resume.savePosition(this, u, position, it.duration.coerceAtLeast(0)) }
            it.release()
        }
        player = null
        playerView.player = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("index", index)
        outState.putLong("pos", position)
    }

    /** ريموت التلفزيون: زر القناة/الأسهم للتنقل بين العناصر عندما تكون أزرار التحكم مخفية. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val p = player
        if (p != null && urls.size > 1) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_CHANNEL_UP, android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> { p.seekToNextMediaItem(); return true }
                android.view.KeyEvent.KEYCODE_CHANNEL_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { p.seekToPreviousMediaItem(); return true }
            }
            if (!playerView.isControllerFullyVisible) {
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> { p.seekToPreviousMediaItem(); return true }
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { p.seekToNextMediaItem(); return true }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun updateTitle(i: Int) {
        tvTitle.text = titles.getOrNull(i).orEmpty()
    }

    companion object {
        private const val EXTRA_TITLES = "titles"
        private const val EXTRA_URLS = "urls"
        private const val EXTRA_INDEX = "index"

        @Volatile private var pendingTitles: List<String> = emptyList()
        @Volatile private var pendingUrls: List<String> = emptyList()
        @Volatile private var lastTitles: List<String> = emptyList()
        @Volatile private var lastUrls: List<String> = emptyList()

        // القوائم الكبيرة لا تمر عبر Intent (حدّها ~1MB وتسبب انهيار التطبيق)
        fun start(context: Context, titles: ArrayList<String>, urls: ArrayList<String>, index: Int) {
            pendingTitles = titles; pendingUrls = urls
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra(EXTRA_INDEX, index))
        }
    }
}
