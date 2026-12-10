package com.fennec.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

enum class ContentType { LIVE, MOVIE, SERIES }
enum class ProviderType { XTREAM, M3U_URL, M3U_FILE }

data class PlaylistSettings(
    val name: String,
    val provider: ProviderType,
    val serverUrl: String = "",
    val username: String = "",
    val password: String = ""
)

data class MediaEntry(
    val id: String,
    val name: String,
    val group: String,
    val type: ContentType,
    val url: String = "",
    val logoUrl: String = "",
    val extension: String = "ts"
)

data class Catalog(
    val live: List<MediaEntry> = emptyList(),
    val movies: List<MediaEntry> = emptyList(),
    val series: List<MediaEntry> = emptyList()
) {
    fun all(): List<MediaEntry> = live + movies + series
    fun byType(type: ContentType): List<MediaEntry> = when (type) {
        ContentType.LIVE -> live
        ContentType.MOVIE -> movies
        ContentType.SERIES -> series
    }
}

/** Network and playlist parsing layer. Credentials are kept in memory by the app. */
class IptvRepository {
    suspend fun connectXtream(settings: PlaylistSettings): Catalog = withContext(Dispatchers.IO) {
        require(settings.serverUrl.isNotBlank()) { "أدخل Server URL" }
        require(settings.username.isNotBlank()) { "أدخل Username" }
        require(settings.password.isNotBlank()) { "أدخل Password" }
        val base = normalizeBase(settings.serverUrl)
        val auth = "username=${query(settings.username)}&password=${query(settings.password)}"

        val liveCats = categoryMap(fetchArray("$base/player_api.php?$auth&action=get_live_categories"))
        val movieCats = categoryMap(fetchArray("$base/player_api.php?$auth&action=get_vod_categories"))
        val seriesCats = categoryMap(fetchArray("$base/player_api.php?$auth&action=get_series_categories"))

        val live = mediaArray(fetchArray("$base/player_api.php?$auth&action=get_live_streams"), ContentType.LIVE, liveCats)
        val movies = mediaArray(fetchArray("$base/player_api.php?$auth&action=get_vod_streams"), ContentType.MOVIE, movieCats)
        val series = mediaArray(fetchArray("$base/player_api.php?$auth&action=get_series"), ContentType.SERIES, seriesCats)
        Catalog(live = live, movies = movies, series = series)
    }

    suspend fun loadM3uUrl(url: String): Catalog = withContext(Dispatchers.IO) {
        require(url.startsWith("http://", true) || url.startsWith("https://", true)) {
            "أدخل رابط M3U يبدأ بـ http:// أو https://"
        }
        parseM3u(fetchText(url))
    }

    fun parseM3u(text: String): Catalog {
        val live = mutableListOf<MediaEntry>()
        val movies = mutableListOf<MediaEntry>()
        val series = mutableListOf<MediaEntry>()
        var title = ""
        var group = "عام"
        var logo = ""
        var index = 0

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                title = line.substringAfterLast(',').trim().ifBlank { "قناة بلا اسم" }
                group = attribute(line, "group-title").ifBlank { "عام" }
                logo = attribute(line, "tvg-logo")
            } else if (line.isNotEmpty() && !line.startsWith("#") && title.isNotBlank()) {
                index++
                val type = classify(group, title, line)
                val entry = MediaEntry(
                    id = "m3u-$index",
                    name = title,
                    group = group,
                    type = type,
                    url = line,
                    logoUrl = logo,
                    extension = line.substringBefore('?').substringAfterLast('.', "m3u8")
                )
                when (type) {
                    ContentType.LIVE -> live += entry
                    ContentType.MOVIE -> movies += entry
                    ContentType.SERIES -> series += entry
                }
                title = ""
                logo = ""
            }
        }
        return Catalog(live = live, movies = movies, series = series)
    }

    suspend fun loadSeriesEpisodes(settings: PlaylistSettings, series: MediaEntry): List<MediaEntry> = withContext(Dispatchers.IO) {
        if (settings.provider != ProviderType.XTREAM) return@withContext emptyList()
        val base = normalizeBase(settings.serverUrl)
        val auth = "username=${query(settings.username)}&password=${query(settings.password)}"
        val url = "$base/player_api.php?$auth&action=get_series_info&series_id=${query(series.id)}"
        val info = fetchObject(url)
        val episodeRoot = info.optJSONObject("episodes") ?: return@withContext emptyList()
        val output = mutableListOf<MediaEntry>()
        val seasons = episodeRoot.keys().asSequence().toList().sorted()
        seasons.forEach { seasonKey ->
            val seasonEpisodes = episodeRoot.optJSONArray(seasonKey) ?: JSONArray()
            for (i in 0 until seasonEpisodes.length()) {
                val episode = seasonEpisodes.optJSONObject(i) ?: continue
                val streamId = episode.optString("id")
                if (streamId.isBlank()) continue
                val ext = episode.optString("container_extension").ifBlank { "mp4" }
                val episodeName = episode.optString("title").ifBlank { "حلقة ${i + 1}" }
                val displayTitle = "${episode.optString("episode_num", (i + 1).toString())}. $episodeName"
                val playUrl = "${base.trimEnd('/')}/series/${pathPart(settings.username)}/${pathPart(settings.password)}/$streamId.$ext"
                output += MediaEntry(
                    id = streamId,
                    name = displayTitle,
                    group = "الموسم $seasonKey",
                    type = ContentType.MOVIE,
                    url = playUrl,
                    logoUrl = series.logoUrl,
                    extension = ext
                )
            }
        }
        output
    }

    fun playbackUrl(settings: PlaylistSettings, entry: MediaEntry): String {
        if (entry.url.isNotBlank()) return entry.url
        val base = normalizeBase(settings.serverUrl)
        val family = when (entry.type) {
            ContentType.LIVE -> "live"
            ContentType.MOVIE -> "movie"
            ContentType.SERIES -> "series"
        }
        val ext = entry.extension.ifBlank { if (entry.type == ContentType.LIVE) "ts" else "mp4" }
        return "$base/$family/${pathPart(settings.username)}/${pathPart(settings.password)}/${entry.id}.$ext"
    }

    private fun mediaArray(array: JSONArray, type: ContentType, categories: Map<String, String>): List<MediaEntry> {
        val result = ArrayList<MediaEntry>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = when (type) {
                ContentType.SERIES -> obj.optString("series_id")
                else -> obj.optString("stream_id")
            }
            if (id.isBlank()) continue
            val catId = obj.optString("category_id")
            val extension = obj.optString("container_extension").ifBlank { if (type == ContentType.LIVE) "ts" else "mp4" }
            result += MediaEntry(
                id = id,
                name = obj.optString("name").ifBlank { "بدون اسم" },
                group = categories[catId] ?: "عام",
                type = type,
                logoUrl = obj.optString("stream_icon").ifBlank { obj.optString("cover") },
                extension = extension
            )
        }
        return result
    }

    private fun categoryMap(array: JSONArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("category_id").ifBlank { obj.optString("id") }
            val name = obj.optString("category_name").ifBlank { obj.optString("name") }
            if (id.isNotBlank() && name.isNotBlank()) result[id] = name
        }
        return result
    }

    private fun fetchArray(url: String): JSONArray = JSONArray(fetchText(url))
    private fun fetchObject(url: String): JSONObject = JSONObject(fetchText(url))

    private fun fetchText(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 25_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
        connection.setRequestProperty("Accept", "application/json, application/x-mpegURL, */*")
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("تعذّر الاتصال بالخادم ($code)")
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun classify(group: String, name: String, url: String): ContentType {
        val all = "$group $name $url".lowercase(Locale.ROOT)
        return when {
            listOf("series", "episode", "مسلسل", "مسلسلات", "حلقة").any { it in all } -> ContentType.SERIES
            listOf("movie", "movies", "film", "vod", "أفلام", "فيلم").any { it in all } -> ContentType.MOVIE
            else -> ContentType.LIVE
        }
    }

    private fun attribute(line: String, key: String): String {
        val pattern = Regex("(?:^|\\s)$key=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        return pattern.find(line)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun normalizeBase(input: String): String = input.trim().trimEnd('/').removeSuffix("/player_api.php")
    private fun query(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun pathPart(value: String): String = query(value).replace("+", "%20")
}
