package com.tayebi7.fennecplayer

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tayebi7.fennecplayer.data.Entry
import com.tayebi7.fennecplayer.data.PlaylistStore
import com.tayebi7.fennecplayer.data.Recent
import com.tayebi7.fennecplayer.ui.ChannelAdapter
import com.tayebi7.fennecplayer.ui.applySystemBarsPadding

/** آخر ما تمت مشاهدته. */
class RecentActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recent)
        findViewById<View>(android.R.id.content).applySystemBarsPadding()
        findViewById<View>(R.id.btnHome).setOnClickListener { finish() }

        val items = Recent.list(this, PlaylistStore.load(this)?.id.orEmpty())
        val entries = items.map { Entry(it.url, it.name, it.logo, "", it.type, it.url) }
        val rv = findViewById<RecyclerView>(R.id.rvRecent)
        val dm = resources.displayMetrics
        rv.layoutManager = GridLayoutManager(this, ((dm.widthPixels / dm.density) / 150f).toInt().coerceIn(2, 8))
        val adapter = ChannelAdapter(
            { e -> PlayerActivity.start(this, arrayListOf(e.name), arrayListOf(e.url!!), 0) },
            { },
            R.layout.item_channel_tile
        )
        rv.adapter = adapter
        adapter.submit(entries)
        findViewById<TextView>(R.id.tvEmpty).visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
    }
}
