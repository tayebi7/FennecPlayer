package com.tayebi7.fennecplayer.data

import com.google.gson.JsonObject

data class RemoteSession(val code: String, val deviceToken: String, val pairUrl: String)

data class RemoteStatus(val status: String, val requestId: String?, val name: String?, val type: String?)

/** عمليات الربط عن بُعد (ما يقابل create-session / receive-playlist). كلها حجب شبكي: استدعها من IO. */
object RemotePlaylistRepository {

    fun createSession(): RemoteSession {
        val r = SupabaseClient.call("create-session")
        return RemoteSession(r.get("pairingCode").asString, r.get("deviceToken").asString, r.get("pairUrl").asString)
    }

    fun status(token: String): RemoteStatus {
        val r = SupabaseClient.call("receive-playlist", """{"action":"status","deviceToken":"$token"}""")
        val p = r.get("playlist")?.takeIf { it.isJsonObject }?.asJsonObject
        return RemoteStatus(
            r.get("status")?.asString ?: "",
            r.get("requestId")?.takeIf { !it.isJsonNull }?.asString,
            p?.get("name")?.asString, p?.get("type")?.asString
        )
    }

    fun approve(token: String, requestId: String): Playlist {
        val r = SupabaseClient.call("receive-playlist", """{"action":"approve","deviceToken":"$token","requestId":"$requestId"}""")
        return toPlaylist(r.getAsJsonObject("playlist"))
    }

    fun reject(token: String, requestId: String) {
        SupabaseClient.call("receive-playlist", """{"action":"reject","deviceToken":"$token","requestId":"$requestId"}""")
    }

    private fun toPlaylist(p: JsonObject): Playlist {
        val isM3u = p.get("type")?.asString == "M3U"
        return Playlist(
            name = p.get("name")?.asString ?: "Fennec IPTV",
            type = if (isM3u) PlaylistType.M3U else PlaylistType.XTREAM,
            server = p.get("server")?.asString ?: "",
            username = p.get("username")?.asString ?: "",
            password = p.get("password")?.asString ?: "",
            m3uUrl = p.get("m3uUrl")?.asString ?: ""
        )
    }
}
