package com.tayebi7.fennecplayer

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.tayebi7.fennecplayer.data.ContentType
import androidx.lifecycle.lifecycleScope
import com.tayebi7.fennecplayer.data.PlaylistStore
import com.tayebi7.fennecplayer.data.Repo
import kotlinx.coroutines.launch
import com.tayebi7.fennecplayer.ui.applySystemBarsPadding

/** الشاشة الرئيسية: Live TV / Movies / Series / Favorites / Recently watched / Settings. */
class HomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        findViewById<View>(android.R.id.content).applySystemBarsPadding()

        bind(R.id.btnLive) { startActivity(Intent(this, LiveTvActivity::class.java)) }
        bind(R.id.btnMovies) { BrowseActivity.start(this, ContentType.MOVIE) }
        bind(R.id.btnSeries) { BrowseActivity.start(this, ContentType.SERIES) }
        bind(R.id.btnFav) { showFavoritesPicker() }
        bind(R.id.btnRecent) { startActivity(Intent(this, RecentActivity::class.java)) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        findViewById<View>(R.id.btnLive).requestFocus()
    }

    override fun onResume() {
        super.onResume()
        val p = PlaylistStore.load(this)
        if (p == null) {
            startActivity(Intent(this, ActivationActivity::class.java))
            return
        }
        findViewById<TextView>(R.id.tvActivePlaylist).text = getString(R.string.current_list, p.name)
        lifecycleScope.launch {
            listOf(ContentType.LIVE to R.id.tvCountLive, ContentType.MOVIE to R.id.tvCountMovies, ContentType.SERIES to R.id.tvCountSeries).forEach { (t, id) ->
                val n = runCatching { Repo.catalog(this@HomeActivity, t).entries.size }.getOrNull()
                findViewById<TextView>(id).text = n?.toString() ?: "–"
            }
        }
    }

    /** بدون قائمة تشغيل تُفتح شاشة الإضافة بدل صفحة فارغة. */
    private fun bind(id: Int, action: () -> Unit) {
        val v = findViewById<View>(id)
        v.setOnClickListener {
            if (PlaylistStore.load(this) == null) startActivity(Intent(this, ActivationActivity::class.java)) else action()
        }
        v.setOnFocusChangeListener { view, focused ->
            val s = if (focused) 1.06f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }
    }

    private fun showFavoritesPicker() {
        val labels = arrayOf(getString(R.string.home_live), getString(R.string.home_movies), getString(R.string.home_series))
        AlertDialog.Builder(this)
            .setTitle(R.string.fav_pick)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> startActivity(Intent(this, LiveTvActivity::class.java).putExtra(LiveTvActivity.EXTRA_FAV, true))
                    1 -> BrowseActivity.start(this, ContentType.MOVIE, fav = true)
                    else -> BrowseActivity.start(this, ContentType.SERIES, fav = true)
                }
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
