package com.tayebi7.fennecplayer

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import com.tayebi7.fennecplayer.ui.loadImage
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tayebi7.fennecplayer.ui.applySystemBarsPadding
import com.tayebi7.fennecplayer.data.Catalog
import com.tayebi7.fennecplayer.data.Category
import com.tayebi7.fennecplayer.data.ContentType
import com.tayebi7.fennecplayer.data.Entry
import com.tayebi7.fennecplayer.data.Favorites
import com.tayebi7.fennecplayer.data.PlaylistStore
import com.tayebi7.fennecplayer.data.Resume
import com.tayebi7.fennecplayer.data.Repo
import com.tayebi7.fennecplayer.player.FennecPlayerManager
import com.tayebi7.fennecplayer.ui.CategoryAdapter
import com.tayebi7.fennecplayer.ui.ChannelAdapter
import com.tayebi7.fennecplayer.ui.applySystemBarsPadding
import kotlinx.coroutines.launch

class LiveTvActivity : AppCompatActivity() {

    private lateinit var rvCategories: RecyclerView
    private lateinit var rvChannels: RecyclerView
    private var playerView: PlayerView? = null
    private lateinit var tvCategoryTitle: TextView
    private var tvCurrentChannelName: TextView? = null
    private lateinit var tvEmpty: TextView
    private lateinit var etSearch: EditText
    private lateinit var progress: ProgressBar
    private var btnFullscreen: ImageButton? = null

    private val categoryAdapter = CategoryAdapter { selectCategory(it) }
    private val hasPreview by lazy { findViewById<View?>(R.id.playerView) != null }
    private val channelAdapter by lazy {
        if (hasPreview) ChannelAdapter({ if (it.id == current?.id && !fullscreen) setFullscreen(true) else play(it) }, { toggleFavorite(it) }, R.layout.item_channel_tv)
        else ChannelAdapter({ play(it) }, { toggleFavorite(it) }, R.layout.item_channel_tile)
    }

    private var catalog: Catalog = Catalog.EMPTY
    private var currentCategory: Category? = null
    private var visibleChannels: List<Entry> = emptyList()
    private var current: Entry? = null
    private var query = ""
    private var playlistId = ""
    private var favIds: Set<String> = emptySet()

    private var player: ExoPlayer? = null
    private var live: FennecPlayerManager.LiveFallback? = null
    private var uaIdx = 0
    private var fullscreen = false

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = setFullscreen(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(if (com.tayebi7.fennecplayer.ui.isTvDevice(this) || resources.configuration.screenWidthDp >= 560) R.layout.activity_live_tv_tv else R.layout.activity_live_tv)
        if (findViewById<View?>(R.id.playerView) != null) {
            // شاشة عريضة: املأ الهاتف بالكامل (إخفاء أشرطة النظام مع إمكانية إظهارها بالسحب)
            val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            if (android.os.Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        findViewById<View>(android.R.id.content).applySystemBarsPadding()
        val pl = PlaylistStore.load(this)
        if (pl == null) {
            startActivity(Intent(this, ActivationActivity::class.java))
            finish()
            return
        }
        playlistId = pl.id
        initViews()
        onBackPressedDispatcher.addCallback(this, backCallback)
        loadData()
    }

    override fun onStart() {
        super.onStart()
        initPlayer()
        current?.let { play(it) }
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun initViews() {
        rvCategories = findViewById(R.id.rvCategories)
        rvChannels = findViewById(R.id.rvChannels)
        playerView = findViewById(R.id.playerView)
        tvCategoryTitle = findViewById(R.id.tvCategoryTitle)
        tvCurrentChannelName = findViewById(R.id.tvCurrentChannelName)
        tvEmpty = findViewById(R.id.tvEmpty)
        etSearch = findViewById(R.id.etSearch)
        progress = findViewById(R.id.progress)
        btnFullscreen = findViewById(R.id.btnFullscreen)
        findViewById<View?>(R.id.hintCategory)?.setOnClickListener { zap(1) }
        findViewById<View?>(R.id.hintOptions)?.setOnClickListener { showOptions() }
        findViewById<View?>(R.id.btnFsPrev)?.setOnClickListener { zap(-1); showFsControls() }
        findViewById<View?>(R.id.btnFsNext)?.setOnClickListener { zap(1); showFsControls() }
        findViewById<View?>(R.id.btnFsExit)?.setOnClickListener { setFullscreen(false) }
        findViewById<View?>(R.id.btnPrevCh)?.setOnClickListener { zap(-1) }
        findViewById<View?>(R.id.btnNextCh)?.setOnClickListener { zap(1) }
        com.tayebi7.fennecplayer.ui.TopNav.bind(this, com.tayebi7.fennecplayer.data.ContentType.LIVE, intent.getBooleanExtra(EXTRA_FAV, false))

        rvCategories.layoutManager = LinearLayoutManager(this)
        rvChannels.layoutManager = if (hasPreview) LinearLayoutManager(this) else {
            val dm = resources.displayMetrics
            val span = ((dm.widthPixels / dm.density - 260f) / 150f).toInt().coerceIn(2, 8)
            androidx.recyclerview.widget.GridLayoutManager(this, span)
        }
        if (hasPreview) categoryAdapter.layoutRes = R.layout.item_category_tv
        rvCategories.adapter = categoryAdapter
        rvChannels.adapter = channelAdapter

        btnFullscreen?.setOnClickListener { setFullscreen(!fullscreen) }
        val gd = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            private var acc = 0f
            private var done = false
            override fun onDown(e: android.view.MotionEvent): Boolean { acc = 0f; done = false; return true }
            override fun onSingleTapUp(e: android.view.MotionEvent): Boolean {
                if (!fullscreen) setFullscreen(true) else showFsControls()
                return true
            }
            override fun onScroll(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, dx: Float, dy: Float): Boolean {
                if (!fullscreen || done) return false
                acc += dy
                val th = 60 * resources.displayMetrics.density
                if (Math.abs(acc) > th && Math.abs(dy) >= Math.abs(dx) * 0.5f) { done = true; zap(if (acc > 0) 1 else -1); return true }
                return false
            }
        })
        playerView?.setOnTouchListener { v, ev -> val r = gd.onTouchEvent(ev); if (r && ev.action == android.view.MotionEvent.ACTION_UP) v.performClick(); r }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
        })
    }

    private fun initPlayer() {
        if (player != null) return
        val pv = playerView ?: return
        val p = FennecPlayerManager.createPlayer(this, FennecPlayerManager.USER_AGENTS[uaIdx])
        player = p
        pv.player = p
        live = FennecPlayerManager.LiveFallback(p) { code ->
            if (uaIdx < FennecPlayerManager.USER_AGENTS.size - 1) {
                uaIdx++
                val e = current
                releasePlayer()
                if (e != null) play(e)
                return@LiveFallback
            }
            Toast.makeText(this, getString(R.string.channel_error, code), Toast.LENGTH_SHORT).show()
        }
    }

    private fun releasePlayer() {
        live?.release()
        live = null
        playerView?.player = null
        player?.release()
        player = null
    }

    private fun loadData() {
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            try {
                catalog = Repo.catalog(this@LiveTvActivity, ContentType.LIVE)
            } catch (e: Exception) {
                Toast.makeText(this@LiveTvActivity, getString(R.string.load_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
            }
            progress.visibility = View.GONE
            favIds = Favorites.ids(this@LiveTvActivity, playlistId, ContentType.LIVE)
            channelAdapter.favIds = favIds

            val all = Category("*", getString(R.string.all_channels), catalog.entries.size)
            val fav = Category(FAV_ID, getString(R.string.fav_category), favIds.size)
            val cats = listOf(all, fav) + catalog.categories.filter { it.count > 0 }
            categoryAdapter.submit(cats)
            rvCategories.post { rvCategories.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }

            val startFav = intent.getBooleanExtra(EXTRA_FAV, false)
            if (startFav) {
                categoryAdapter.select(1)
                selectCategory(fav)
            } else {
                selectCategory(all)
                // نتابع من آخر قناة تم تشغيلها
                if (current == null && hasPreview) {
                    val last = Resume.lastChannel(this@LiveTvActivity, playlistId)
                    (catalog.entries.firstOrNull { it.id == last } ?: visibleChannels.firstOrNull())?.let { play(it) }
                }
            }
        }
    }

    private fun selectCategory(category: Category) {
        currentCategory = category
        tvCategoryTitle.text = category.name
        applyFilter()
    }

    private fun toggleFavorite(entry: Entry) {
        val now = Favorites.toggle(this, playlistId, ContentType.LIVE, entry.id)
        favIds = Favorites.ids(this, playlistId, ContentType.LIVE)
        channelAdapter.favIds = favIds
        Toast.makeText(this, if (now) R.string.fav_added else R.string.fav_removed, Toast.LENGTH_SHORT).show()
        if (currentCategory?.id == FAV_ID) applyFilter()
    }

    private fun applyFilter() {
        val cat = currentCategory ?: return
        val q = query
        visibleChannels = catalog.entries.filter {
            (cat.id == "*" || (cat.id == FAV_ID && it.id in favIds) || it.categoryId == cat.id) &&
                (q.isEmpty() || it.name.contains(q, ignoreCase = true))
        }
        channelAdapter.submit(visibleChannels)
        tvEmpty.visibility = if (visibleChannels.isEmpty()) View.VISIBLE else View.GONE
        tvEmpty.text = getString(
            when {
                catalog.entries.isEmpty() -> R.string.no_channels
                cat.id == FAV_ID && favIds.isEmpty() -> R.string.no_favorites
                else -> R.string.no_results
            }
        )
    }

    private fun play(entry: Entry) {
        val url = entry.url ?: return
        Resume.setLastChannel(this, playlistId, entry.id)
        com.tayebi7.fennecplayer.data.Recent.add(
            this, playlistId, com.tayebi7.fennecplayer.data.Recent.Item(entry.name, entry.logo, url, ContentType.LIVE)
        )
        if (!hasPreview) {
            // بدون نافذة معاينة (الهاتف/التابلت): نفتح المشغّل بملء الشاشة مع التنقل بين قنوات القائمة الحالية
            val list = visibleChannels.filter { it.url != null }
            PlayerActivity.start(
                this, ArrayList(list.map { it.name }), ArrayList(list.map { it.url!! }),
                list.indexOfFirst { it.id == entry.id }.coerceAtLeast(0)
            )
            return
        }
        current = entry
        channelAdapter.playingId = entry.id
        tvCurrentChannelName?.text = entry.name
        findViewById<TextView?>(R.id.tvCurrentGroup)?.text = catalog.categories.firstOrNull { it.id == entry.categoryId }?.name.orEmpty()
        findViewById<ImageView>(R.id.ivCurrentLogo)?.loadImage(entry.logo)
        findViewById<TextView>(R.id.tvCurrentQuality)?.let { q ->
            val m = Regex("\\b(4K|UHD|FHD|HD|SD)\\b", RegexOption.IGNORE_CASE).find(entry.name)?.value?.uppercase()
            q.text = m
            q.visibility = if (m == null) View.GONE else View.VISIBLE
        }
        findViewById<TextView?>(R.id.tvPosition)?.text = getString(R.string.hint_position, visibleChannels.indexOfFirst { it.id == entry.id } + 1, visibleChannels.size)
        if (fullscreen) showOverlay(entry)
        initPlayer()
        live?.play(url)
    }

    private val overlayHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private fun showOverlay(e: Entry) {
        val tv = findViewById<TextView?>(R.id.tvOverlayName) ?: return
        val idx = visibleChannels.indexOfFirst { it.id == e.id } + 1
        tv.text = "$idx  ${e.name}"
        tv.visibility = View.VISIBLE
        overlayHandler.removeCallbacksAndMessages(null)
        overlayHandler.postDelayed({ tv.visibility = View.GONE }, 2500)
    }

    private fun showFsControls() {
        val v = findViewById<View?>(R.id.fsControls) ?: return
        v.visibility = View.VISIBLE
        overlayHandler.removeCallbacks(hideFs)
        overlayHandler.postDelayed(hideFs, 4000)
    }
    private val hideFs = Runnable { findViewById<View?>(R.id.fsControls)?.visibility = View.GONE }

    private fun changeCategory(delta: Int) {
        val n = categoryAdapter.itemCount
        if (n == 0) return
        val i = (categoryAdapter.selectedIndex() + delta).mod(n)
        categoryAdapter.select(i)
        categoryAdapter.categoryAt(i)?.let { selectCategory(it) }
        rvCategories.scrollToPosition(i)
    }

    private fun showOptions() {
        val items = arrayOf(getString(R.string.opt_reload), getString(R.string.opt_settings))
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.hint_options)
            .setItems(items) { _, which ->
                if (which == 0) {
                    com.tayebi7.fennecplayer.data.Repo.invalidate()
                    recreate()
                } else startActivity(Intent(this, SettingsActivity::class.java))
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun zap(delta: Int) {
        if (visibleChannels.isEmpty()) return
        val idx = visibleChannels.indexOfFirst { it.id == current?.id }
        val next = (if (idx < 0) 0 else idx + delta).mod(visibleChannels.size)
        play(visibleChannels[next])
    }

    private fun setFullscreen(enable: Boolean) {
        if (playerView == null) return
        fullscreen = enable
        backCallback.isEnabled = enable
        val side = if (enable) View.GONE else View.VISIBLE
        findViewById<View>(R.id.topBar).visibility = side
        findViewById<View>(R.id.hintBar).visibility = side
        findViewById<View>(R.id.colCategories).visibility = side
        findViewById<View>(R.id.colChannels).visibility = side
        findViewById<View>(R.id.playerInfo).visibility = side
        findViewById<View>(R.id.body).setPadding(
            if (enable) 0 else 12.dp(), if (enable) 0 else 12.dp(),
            if (enable) 0 else 12.dp(), if (enable) 0 else 12.dp()
        )
        if (enable) { playerView?.requestFocus(); showFsControls() } else findViewById<View?>(R.id.fsControls)?.visibility = View.GONE
    }

    companion object {
        const val EXTRA_FAV = "fav"
        private const val FAV_ID = "__fav__"
    }

    private fun Int.dp() = (this * resources.displayMetrics.density).toInt()

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (fullscreen) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { zap(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { zap(1); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { current?.let { showOverlay(it) }; return true }
            }
        }
        else when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { zap(-1); return true }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT -> { zap(1); return true }
            KeyEvent.KEYCODE_PAGE_UP -> { changeCategory(-1); return true }
            KeyEvent.KEYCODE_PAGE_DOWN -> { changeCategory(1); return true }
            KeyEvent.KEYCODE_MENU -> { showOptions(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }
}
