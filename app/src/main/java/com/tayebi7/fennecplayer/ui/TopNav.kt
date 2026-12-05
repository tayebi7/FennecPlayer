package com.tayebi7.fennecplayer.ui

import android.app.Activity
import android.content.Intent
import android.view.View
import com.tayebi7.fennecplayer.BrowseActivity
import com.tayebi7.fennecplayer.LiveTvActivity
import com.tayebi7.fennecplayer.R
import com.tayebi7.fennecplayer.SettingsActivity
import com.tayebi7.fennecplayer.data.ContentType

/** شريط التبويبات العلوي المشترك بين شاشات القنوات والأفلام والمسلسلات. */
object TopNav {
    fun bind(a: Activity, type: ContentType, fav: Boolean) {
        val selected = if (fav) R.id.navFav else when (type) {
            ContentType.LIVE -> R.id.navLive
            ContentType.MOVIE -> R.id.navMovies
            ContentType.SERIES -> R.id.navSeries
        }
        listOf(R.id.navLive, R.id.navMovies, R.id.navSeries, R.id.navFav).forEach { id ->
            val v = a.findViewById<View>(id) ?: return@forEach
            v.isActivated = id == selected
            v.setOnClickListener { if (id != selected) go(a, id, type) }
        }
        a.findViewById<View>(R.id.btnSettingsTop)?.setOnClickListener {
            a.startActivity(Intent(a, SettingsActivity::class.java))
        }
    }

    private fun go(a: Activity, id: Int, current: ContentType) {
        when (id) {
            R.id.navLive -> a.startActivity(Intent(a, LiveTvActivity::class.java))
            R.id.navMovies -> BrowseActivity.start(a, ContentType.MOVIE)
            R.id.navSeries -> BrowseActivity.start(a, ContentType.SERIES)
            else -> when (current) {
                ContentType.LIVE -> a.startActivity(
                    Intent(a, LiveTvActivity::class.java).putExtra(LiveTvActivity.EXTRA_FAV, true)
                )
                else -> BrowseActivity.start(a, current, fav = true)
            }
        }
        a.finish()
    }
}
