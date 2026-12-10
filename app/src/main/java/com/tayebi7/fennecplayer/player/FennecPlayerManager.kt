package com.tayebi7.fennecplayer.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tayebi7.fennecplayer.network.XtreamApiService

object FennecPlayerManager {

    /** بعض المزودين يحجبون وكيل مستخدم دون آخر: نجرب هذه القائمة بالتتابع عند الفشل. */
    val USER_AGENTS = listOf(
        "VLC/3.0.20 LibVLC/3.0.20",
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
        "okhttp/4.12.0"
    )

    /** نص الخطأ مع رمز HTTP إن وُجد، ليعرف المستخدم السبب الحقيقي. */
    @OptIn(UnstableApi::class)
    fun describe(e: PlaybackException): String {
        var c: Throwable? = e
        while (c != null) {
            if (c is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) return "${e.errorCodeName} (HTTP ${c.responseCode})"
            c = c.cause
        }
        return e.errorCodeName
    }

    /** ينشئ مشغلاً جديداً. على كل شاشة أن تحرره بنفسها في onStop/onDestroy. */
    @OptIn(UnstableApi::class)
    fun createPlayer(context: Context, userAgent: String = XtreamApiService.userAgent): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)

        val renderers = DefaultRenderersFactory(context.applicationContext)
            .setEnableDecoderFallback(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 50000, 1500, 3000)
            .build()

        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setLoadControl(loadControl)
            .build()
    }

    /**
     * يشغل قناة مباشرة، وفي حال فشل رابط .ts يجرب .m3u8 مرة واحدة فقط
     * (النسخة القديمة كانت تدخل في حلقة إعادة لا نهائية عند فشل البديل).
     */
    class LiveFallback(
        private val player: ExoPlayer,
        private val onError: (String) -> Unit
    ) : Player.Listener {
        private var candidates: List<String> = emptyList()
        private var index = 0

        init {
            player.addListener(this)
        }

        fun play(url: String) {
            candidates = if (url.endsWith(".ts", ignoreCase = true)) {
                listOf(url, url.dropLast(3) + ".m3u8")
            } else listOf(url)
            index = 0
            load()
        }

        fun release() = player.removeListener(this)

        private fun load() {
            player.setMediaItem(MediaItem.fromUri(candidates[index]))
            player.prepare()
            player.playWhenReady = true
        }

        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            if (index < candidates.size - 1) {
                index++
                load()
            } else {
                onError(describe(error))
            }
        }
    }
}
