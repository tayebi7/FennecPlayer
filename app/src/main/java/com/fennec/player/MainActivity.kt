package com.fennec.player

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as PlayerMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.fennec.player.data.Catalog
import com.fennec.player.data.ContentType
import com.fennec.player.data.IptvRepository
import com.fennec.player.data.MediaEntry
import com.fennec.player.data.PlaylistSettings
import com.fennec.player.data.ProviderType
import com.fennec.player.ui.BrightBlue
import com.fennec.player.ui.CyanAccent
import com.fennec.player.ui.DeepNavy
import com.fennec.player.ui.FennecTheme
import com.fennec.player.ui.MutedText
import com.fennec.player.ui.Navy
import com.fennec.player.ui.PanelBlue
import com.fennec.player.ui.SoftWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppPage { ADD_PLAYLIST, HOME, LIBRARY, PLAYER, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FennecTheme {
                Surface(Modifier.fillMaxSize(), color = Navy) {
                    FennecApp(contentResolver, getSharedPreferences("fennec_template", MODE_PRIVATE))
                }
            }
        }
    }
}

@Composable
private fun FennecApp(contentResolver: ContentResolver, prefs: android.content.SharedPreferences) {
    val repository = remember { IptvRepository() }
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(AppPage.ADD_PLAYLIST) }
    var catalog by remember { mutableStateOf(Catalog()) }
    var playlist by remember { mutableStateOf<PlaylistSettings?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var activeType by remember { mutableStateOf<ContentType?>(null) }
    var libraryTitle by remember { mutableStateOf("") }
    var libraryItems by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var playing by remember { mutableStateOf<MediaEntry?>(null) }
    var playingUrl by remember { mutableStateOf("") }
    var pendingFileName by remember { mutableStateOf("قائمة 1") }
    val favorites = remember { mutableStateListOf<MediaEntry>() }
    val recent = remember { mutableStateListOf<MediaEntry>() }

    fun finishLoad(settings: PlaylistSettings, loaded: Catalog) {
        if (settings.provider != ProviderType.M3U_FILE) {
            prefs.edit().putString("name", settings.name).putString("provider", settings.provider.name)
                .putString("server", settings.serverUrl).putString("user", settings.username).putString("pass", settings.password).apply()
        }
        playlist = settings
        catalog = loaded
        error = ""
        busy = false
        page = AppPage.HOME
    }

    fun connectXtream(name: String, server: String, user: String, password: String) {
        error = ""
        busy = true
        scope.launch {
            try {
                val settings = PlaylistSettings(name.ifBlank { "قائمة 1" }, ProviderType.XTREAM, server, user, password)
                val loaded = repository.connectXtream(settings)
                finishLoad(settings, loaded)
            } catch (e: Exception) {
                busy = false
                error = e.message ?: "تعذّر الاتصال. تحقق من البيانات والشبكة."
            }
        }
    }

    fun connectM3u(name: String, url: String) {
        error = ""
        busy = true
        scope.launch {
            try {
                val settings = PlaylistSettings(name.ifBlank { "قائمة 1" }, ProviderType.M3U_URL, url)
                val loaded = repository.loadM3uUrl(url)
                finishLoad(settings, loaded)
            } catch (e: Exception) {
                busy = false
                error = e.message ?: "تعذّر قراءة رابط M3U."
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                error = ""
                try {
                    val text = withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: error("تعذّر فتح الملف")
                    }
                    val loaded = repository.parseM3u(text)
                    finishLoad(PlaylistSettings(pendingFileName.ifBlank { "قائمة 1" }, ProviderType.M3U_FILE), loaded)
                } catch (e: Exception) {
                    busy = false
                    error = e.message ?: "تعذّر قراءة ملف القائمة."
                }
            }
        }
    }

    fun openLibrary(type: ContentType?, title: String, items: List<MediaEntry>) {
        activeType = type
        libraryTitle = title
        libraryItems = items
        error = ""
        page = AppPage.LIBRARY
    }

    fun playEntry(entry: MediaEntry) {
        val activePlaylist = playlist
        if (entry.type == ContentType.SERIES && entry.url.isBlank()) {
            if (activePlaylist == null) return
            busy = true
            scope.launch {
                try {
                    val episodes = repository.loadSeriesEpisodes(activePlaylist, entry)
                    busy = false
                    if (episodes.isEmpty()) {
                        error = "لم يتم العثور على حلقات لهذه السلسلة."
                    } else {
                        activeType = ContentType.MOVIE
                        libraryTitle = entry.name
                        libraryItems = episodes
                    }
                } catch (e: Exception) {
                    busy = false
                    error = e.message ?: "تعذّر تحميل الحلقات."
                }
            }
            return
        }
        if (activePlaylist == null) {
            error = "أضف قائمة IPTV أولاً."
            return
        }
        playing = entry
        playingUrl = repository.playbackUrl(activePlaylist, entry)
        recent.removeAll { it.id == entry.id && it.name == entry.name }
        recent.add(0, entry)
        while (recent.size > 30) recent.removeAt(recent.lastIndex)
        error = ""
        page = AppPage.PLAYER
    }

    // استعادة آخر قائمة تلقائياً عند فتح التطبيق
    LaunchedEffect(Unit) {
        val prov = prefs.getString("provider", null) ?: return@LaunchedEffect
        val saved = PlaylistSettings(
            prefs.getString("name", "قائمة 1").orEmpty(), runCatching { ProviderType.valueOf(prov) }.getOrDefault(ProviderType.XTREAM),
            prefs.getString("server", "").orEmpty(), prefs.getString("user", "").orEmpty(), prefs.getString("pass", "").orEmpty()
        )
        if (saved.provider == ProviderType.XTREAM) connectXtream(saved.name, saved.serverUrl, saved.username, saved.password)
        else if (saved.provider == ProviderType.M3U_URL) connectM3u(saved.name, saved.serverUrl)
    }
    BackHandler(enabled = page != AppPage.ADD_PLAYLIST && page != AppPage.HOME) {
        page = when (page) { AppPage.PLAYER -> AppPage.LIBRARY; else -> AppPage.HOME }
    }

    when (page) {
        AppPage.ADD_PLAYLIST -> AddPlaylistScreen(
            busy = busy,
            error = error,
            onXtream = ::connectXtream,
            onM3u = ::connectM3u,
            onPickFile = { name ->
                pendingFileName = name
                filePicker.launch(arrayOf("audio/x-mpegurl", "application/octet-stream", "text/plain", "*/*"))
            },
            onBack = { if (playlist != null) page = AppPage.HOME }
        )
        AppPage.HOME -> HomeScreen(
            listName = playlist?.name ?: "قائمة 1",
            catalog = catalog,
            onAddPlaylist = { page = AppPage.ADD_PLAYLIST },
            onSelect = { type ->
                when (type) {
                    ContentType.LIVE -> openLibrary(type, "القنوات المباشرة", catalog.live)
                    ContentType.MOVIE -> openLibrary(type, "الأفلام", catalog.movies)
                    ContentType.SERIES -> openLibrary(type, "المسلسلات", catalog.series)
                    null -> Unit
                }
            },
            onFavorites = { openLibrary(null, "المفضلة", favorites.toList()) },
            onRecent = { openLibrary(null, "شوهدت مؤخراً", recent.toList()) },
            onSettings = { page = AppPage.SETTINGS }
        )
        AppPage.LIBRARY -> LibraryScreen(
            title = libraryTitle,
            type = activeType,
            entries = libraryItems,
            favorites = favorites,
            error = error,
            busy = busy,
            onBack = { page = AppPage.HOME },
            onEntryClick = ::playEntry,
            onToggleFavorite = { item ->
                val found = favorites.indexOfFirst { it.id == item.id && it.name == item.name }
                if (found >= 0) favorites.removeAt(found) else favorites.add(item)
            }
        )
        AppPage.PLAYER -> PlayerScreen(
            entry = playing,
            url = playingUrl,
            onBack = { page = AppPage.LIBRARY }
        )
        AppPage.SETTINGS -> SettingsScreen(
            playlistName = playlist?.name ?: "لا توجد قائمة متصلة",
            onBack = { page = AppPage.HOME },
            onAddPlaylist = { page = AppPage.ADD_PLAYLIST },
            onDisconnect = {
                prefs.edit().clear().apply()
                playlist = null
                catalog = Catalog()
                page = AppPage.ADD_PLAYLIST
            }
        )
    }
}

@Composable
private fun AddPlaylistScreen(
    busy: Boolean,
    error: String,
    onXtream: (String, String, String, String) -> Unit,
    onM3u: (String, String) -> Unit,
    onPickFile: (String) -> Unit,
    onBack: () -> Unit
) {
    var mode by remember { mutableStateOf(ProviderType.XTREAM) }
    var name by remember { mutableStateOf("قائمة 1") }
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(DeepNavy, Navy, PanelBlue)))
            .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع", tint = SoftWhite) }
            Spacer(Modifier.weight(1f))
            Text("إضافة قائمة تشغيل", color = SoftWhite, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Spacer(Modifier.weight(1.4f))
        }
        Spacer(Modifier.height(10.dp))
        BrandHeader(compact = false)
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("Xtream Codes", mode == ProviderType.XTREAM, Modifier.weight(1f)) { mode = ProviderType.XTREAM }
            ModeChip("M3U URL", mode == ProviderType.M3U_URL, Modifier.weight(1f)) { mode = ProviderType.M3U_URL }
            ModeChip("ملف Playlist", mode == ProviderType.M3U_FILE, Modifier.weight(1f)) { mode = ProviderType.M3U_FILE }
        }
        Spacer(Modifier.height(18.dp))
        FormField("اسم القائمة", name, { name = it }, leading = { Icon(Icons.Filled.PlaylistAdd, null) })
        when (mode) {
            ProviderType.XTREAM -> {
                FormField("Server URL", server, { server = it }, leading = { Icon(Icons.Filled.Link, null) }, keyboardType = KeyboardType.Uri)
                FormField("Username", username, { username = it }, leading = { Icon(Icons.Filled.Person, null) })
                FormField("Password", password, { password = it }, leading = { Icon(Icons.Filled.Lock, null) }, secret = true)
            }
            ProviderType.M3U_URL -> FormField(
                "رابط M3U URL", m3uUrl, { m3uUrl = it },
                leading = { Icon(Icons.Filled.Link, null) }, keyboardType = KeyboardType.Uri
            )
            ProviderType.M3U_FILE -> {
                Text("اختر ملف قائمة بصيغة M3U أو M3U8", color = MutedText, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Button(
                    onClick = { onPickFile(name) },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PanelBlue),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("اختيار ملف القائمة")
                }
            }
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                when (mode) {
                    ProviderType.XTREAM -> onXtream(name, server, username, password)
                    ProviderType.M3U_URL -> onM3u(name, m3uUrl)
                    ProviderType.M3U_FILE -> onPickFile(name)
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrightBlue),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (mode == ProviderType.XTREAM) "اتصال ببيانات Xtream" else "تحميل القائمة", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("استخدم فقط روابط وبيانات تملك حق الوصول إليها.", color = MutedText, fontSize = 12.sp)
    }
}

@Composable
private fun BrandHeader(compact: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(if (compact) 42.dp else 66.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(BrightBlue, CyanAccent))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(if (compact) 30.dp else 46.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("FENNEC", color = SoftWhite, fontWeight = FontWeight.Black, fontSize = if (compact) 19.sp else 28.sp, letterSpacing = 1.sp)
            Text("PLAYER", color = CyanAccent, fontWeight = FontWeight.Black, fontSize = if (compact) 18.sp else 27.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.height(54.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) BrightBlue else PanelBlue,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) CyanAccent else Color(0xFF263B5C))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    leading: @Composable (() -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    secret: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = leading,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = SoftWhite,
            unfocusedTextColor = SoftWhite,
            focusedBorderColor = CyanAccent,
            unfocusedBorderColor = Color(0xFF30496C),
            focusedLabelColor = CyanAccent,
            unfocusedLabelColor = MutedText,
            cursorColor = CyanAccent,
            focusedLeadingIconColor = SoftWhite,
            unfocusedLeadingIconColor = SoftWhite
        )
    )
}

@Composable
private fun HomeScreen(
    listName: String,
    catalog: Catalog,
    onAddPlaylist: () -> Unit,
    onSelect: (ContentType?) -> Unit,
    onFavorites: () -> Unit,
    onRecent: () -> Unit,
    onSettings: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(DeepNavy, Navy))).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BrandHeader(compact = true)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onAddPlaylist) { Icon(Icons.Filled.PlaylistAdd, "إضافة قائمة", tint = CyanAccent) }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "الإعدادات", tint = SoftWhite) }
        }
        Spacer(Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = PanelBlue)
        ) {
            Box(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(PanelBlue, Color(0xFF0B3D76)))).padding(20.dp)) {
                Column {
                    Text("مشاهدة ممتعة مع Fennec Player", color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text("القائمة الحالية: $listName", color = MutedText, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        CountLabel("قنوات", catalog.live.size)
                        CountLabel("أفلام", catalog.movies.size)
                        CountLabel("مسلسلات", catalog.series.size)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("القائمة الرئيسية", color = SoftWhite, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(10.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 145.dp),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { HomeTile("LIVE TV", "قنوات مباشرة", Icons.Filled.LiveTv, catalog.live.size, true) { onSelect(ContentType.LIVE) } }
            item { HomeTile("MOVIES", "أفلام", Icons.Filled.Movie, catalog.movies.size) { onSelect(ContentType.MOVIE) } }
            item { HomeTile("SERIES", "مسلسلات", Icons.Filled.Tv, catalog.series.size) { onSelect(ContentType.SERIES) } }
            item { HomeTile("FAVORITES", "المفضلة", Icons.Filled.Star, null) { onFavorites() } }
            item { HomeTile("RECENTLY WATCHED", "شوهدت مؤخراً", Icons.Filled.History, null) { onRecent() } }
            item { HomeTile("SETTINGS", "الإعدادات", Icons.Filled.Settings, null) { onSettings() } }
        }
    }
}

@Composable
private fun CountLabel(label: String, count: Int) {
    Column {
        Text(count.toString(), color = CyanAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(label, color = MutedText, fontSize = 12.sp)
    }
}

@Composable
private fun HomeTile(label: String, arabic: String, icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int?, selected: Boolean = false, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().height(142.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFF087EE1) else PanelBlue),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) CyanAccent else Color(0xFF20395D))
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, contentDescription = null, tint = if (selected) Color.White else CyanAccent, modifier = Modifier.size(34.dp))
            Column {
                Text(label, color = SoftWhite, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(arabic + (count?.let { "  ·  $it" } ?: ""), color = if (selected) Color.White else MutedText, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun LibraryScreen(
    title: String,
    type: ContentType?,
    entries: List<MediaEntry>,
    favorites: List<MediaEntry>,
    error: String,
    busy: Boolean,
    onBack: () -> Unit,
    onEntryClick: (MediaEntry) -> Unit,
    onToggleFavorite: (MediaEntry) -> Unit
) {
    var query by remember(title) { mutableStateOf("") }
    var selectedGroup by remember(title) { mutableStateOf("الكل") }
    val filtered = entries.filter { it.name.contains(query, true) && (selectedGroup == "الكل" || it.group == selectedGroup) }
    val groups = listOf("الكل") + entries.map { it.group }.distinct().sorted()
    Column(Modifier.fillMaxSize().background(DeepNavy)) {
        Row(
            Modifier.fillMaxWidth().background(Navy).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "رجوع", tint = SoftWhite) }
            Column(Modifier.weight(1f)) {
                Text(title, color = SoftWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entries.size} عنصر", color = MutedText, fontSize = 12.sp)
            }
            Icon(Icons.Filled.Search, contentDescription = "بحث", tint = CyanAccent, modifier = Modifier.padding(end = 8.dp))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            placeholder = { Text("بحث في القائمة", color = MutedText) },
            singleLine = true,
            shape = RoundedCornerShape(13.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = SoftWhite, unfocusedTextColor = SoftWhite,
                focusedBorderColor = CyanAccent, unfocusedBorderColor = Color(0xFF30496C), cursorColor = CyanAccent
            )
        )
        if (groups.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { group ->
                    FilterChip(selected = selectedGroup == group, onClick = { selectedGroup = group }, label = { Text(group) })
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(14.dp))
        if (busy) LinearBusy()
        if (filtered.isEmpty() && !busy) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("لا توجد عناصر هنا بعد. أضف قائمة IPTV صالحة للتحميل.", color = MutedText)
            }
        } else if (type == ContentType.LIVE || (type == null && filtered.all { it.type == ContentType.LIVE })) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(filtered, key = { "${it.id}-${it.name}" }) { item ->
                    ChannelRow(item, favorites.any { it.id == item.id && it.name == item.name }, onEntryClick, onToggleFavorite)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 138.dp),
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { "${it.id}-${it.name}" }) { item ->
                    PosterCard(item, favorites.any { it.id == item.id && it.name == item.name }, onEntryClick, onToggleFavorite)
                }
            }
        }
    }
}

@Composable
private fun LinearBusy() {
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = CyanAccent, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text("جارٍ تحميل البيانات…", color = MutedText)
    }
}

@Composable
private fun ChannelRow(item: MediaEntry, isFavorite: Boolean, onClick: (MediaEntry) -> Unit, onFavorite: (MediaEntry) -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable { onClick(item) },
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(containerColor = PanelBlue)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF123968)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.LiveTv, null, tint = CyanAccent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, color = SoftWhite, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.group, color = MutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("HD", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
            IconButton(onClick = { onFavorite(item) }) {
                Icon(Icons.Filled.Favorite, "تبديل المفضلة", tint = if (isFavorite) Color(0xFFFFC857) else MutedText)
            }
        }
    }
}

@Composable
private fun PosterCard(item: MediaEntry, isFavorite: Boolean, onClick: (MediaEntry) -> Unit, onFavorite: (MediaEntry) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PanelBlue).clickable { onClick(item) }
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.72f)
                .background(Brush.verticalGradient(listOf(Color(0xFF145A9C), Color(0xFF091A34)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (item.type == ContentType.SERIES) Icons.Filled.Tv else Icons.Filled.Movie, null, tint = CyanAccent, modifier = Modifier.size(42.dp))
            IconButton(onClick = { onFavorite(item) }, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Filled.Favorite, "تبديل المفضلة", tint = if (isFavorite) Color(0xFFFFC857) else Color.White)
            }
            Text(item.group, color = Color.White, fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        Text(
            item.name,
            color = SoftWhite,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun PlayerScreen(entry: MediaEntry?, url: String, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var message by remember(url) { mutableStateOf("") }
    val player = remember(url) {
        val http = androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setUserAgent("VLC/3.0.20 LibVLC/3.0.20")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000).setReadTimeoutMs(20000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(http))
            .build().apply {
                var triedHls = false
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        if (!triedHls && url.endsWith(".ts", true)) {
                            triedHls = true
                            setMediaItem(PlayerMediaItem.fromUri(url.dropLast(3) + ".m3u8"))
                            prepare(); playWhenReady = true
                        } else message = "تعذّر تشغيل القناة (" + error.errorCodeName + ")"
                    }
                })
                setMediaItem(PlayerMediaItem.fromUri(url))
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().background(Navy).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "رجوع", tint = Color.White) }
            Text(entry?.name ?: "المشغل", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = player
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
        )
        Text(entry?.group ?: "", color = MutedText, modifier = Modifier.padding(16.dp))
        if (message.isNotEmpty()) Text(message, color = Color(0xFFFF6B75), modifier = Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun SettingsScreen(playlistName: String, onBack: () -> Unit, onAddPlaylist: () -> Unit, onDisconnect: () -> Unit) {
    Column(Modifier.fillMaxSize().background(DeepNavy).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "رجوع", tint = SoftWhite) }
            Text("الإعدادات", color = SoftWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Card(colors = CardDefaults.cardColors(containerColor = PanelBlue), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("القائمة المتصلة", color = MutedText)
                Spacer(Modifier.height(6.dp))
                Text(playlistName, color = SoftWhite, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = onAddPlaylist, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrightBlue)) {
            Icon(Icons.Filled.PlaylistAdd, null)
            Spacer(Modifier.width(8.dp))
            Text("إضافة / تغيير القائمة")
        }
        TextButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) { Text("قطع الاتصال بالقائمة", color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(18.dp))
        Text("Fennec Player · مشغل قوائم IPTV", color = MutedText)
        Spacer(Modifier.height(6.dp))
        Text("التطبيق لا يوفّر قنوات أو اشتراكات. أضف روابط وبيانات تملك حق استخدامها.", color = MutedText, fontSize = 12.sp)
    }
}
