package com.blik.blmedia

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object NetClient {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getText(url: String, headers: Map<String, String> = emptyMap()): String? = runCatching {
        val b = Request.Builder().url(url).header("User-Agent", UA)
        headers.forEach { (k, v) -> b.header(k, v) }
        http.newCall(b.build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }.getOrNull()
}

object IptvManager {
    private val attrRe = Regex("""([\w-]+)="([^"]*)"""")

    fun parseM3u(text: String, playlistId: Long = 1L, forceGroup: String? = null): List<IptvChannel> {
        val res = mutableListOf<IptvChannel>()
        var name = ""; var group = forceGroup ?: "Общие"; var logo = ""; var tvg = ""
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", true)) {
                val attrs = attrRe.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                logo = attrs["tvg-logo"].orEmpty()
                tvg = attrs["tvg-id"].orEmpty()
                group = forceGroup ?: attrs["group-title"]?.ifBlank { null } ?: "Общие"
                name = line.substringAfterLast(",", "").trim().ifBlank { "Канал" }
            } else if (line.startsWith("#EXTGRP:", true)) {
                if (forceGroup == null) group = line.substringAfter(":").trim().ifBlank { group }
            } else if (!line.startsWith("#") && (line.startsWith("http", true) || line.startsWith("rtsp", true) || line.startsWith("rtmp", true))) {
                res += IptvChannel(0L, playlistId, name.ifBlank { "Канал ${res.size + 1}" }, group, logo, line, tvg)
                name = ""; logo = ""; tvg = ""; group = forceGroup ?: "Общие"
            }
        }
        return res
    }

    fun exportM3u(channels: List<IptvChannel>): String = buildString {
        appendLine("#EXTM3U")
        for (c in channels) {
            appendLine("""#EXTINF:-1 tvg-id="${c.tvgId}" tvg-logo="${c.logoUrl}" group-title="${c.groupTitle}",${c.name}""")
            appendLine(c.streamUrl)
        }
    }

    private val builtInFeeds = listOf(
        "Украина 🇺🇦" to "https://iptv-org.github.io/iptv/countries/ua.m3u",
        "Русские" to "https://iptv-org.github.io/iptv/countries/ru.m3u",
        "Фильмовые 🎬" to "https://iptv-org.github.io/iptv/categories/movies.m3u",
        "Мультфильмы 🧸" to "https://iptv-org.github.io/iptv/categories/animation.m3u",
        "Развлекательные ⭐" to "https://iptv-org.github.io/iptv/categories/entertainment.m3u"
    )

    fun seedFallbackChannels(playlistId: Long): List<IptvChannel> = listOf(
        IptvChannel(0, playlistId, "1+1 Марафон", "Украина 🇺🇦", "", "https://live-1plus1.1plus1.video/live/1plus1.m3u8"),
        IptvChannel(0, playlistId, "ICTV", "Украина 🇺🇦", "", "https://live.starlight.media/ictv/ictv.m3u8"),
        IptvChannel(0, playlistId, "СТБ", "Украина 🇺🇦", "", "https://live.starlight.media/stb/stb.m3u8"),
        IptvChannel(0, playlistId, "Новый Канал", "Развлекательные ⭐", "", "https://live.starlight.media/novy/novy.m3u8"),
        IptvChannel(0, playlistId, "ПлюсПлюс", "Мультфильмы 🧸", "", "https://live-1plus1.1plus1.video/live/plusplus.m3u8")
    )

    suspend fun fetchBuiltInPlaylist(playlistId: Long): List<IptvChannel> = withContext(Dispatchers.IO) {
        val seen = HashSet<String>()
        val all = mutableListOf<IptvChannel>()
        for ((cat, url) in builtInFeeds) {
            val txt = NetClient.getText(url) ?: continue
            val parsed = parseM3u(txt, playlistId, forceGroup = cat).take(120)
            for (ch in parsed) if (seen.add(ch.streamUrl)) all += ch
        }
        if (all.isEmpty()) seedFallbackChannels(playlistId) else all
    }

    suspend fun fetchFromUrl(url: String, playlistId: Long): List<IptvChannel> = withContext(Dispatchers.IO) {
        val txt = NetClient.getText(url) ?: return@withContext emptyList()
        parseM3u(txt, playlistId)
    }

    suspend fun checkStreamAlive(url: String): ChannelStatus = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", NetClient.UA).get().build()
            val client = NetClient.http.newBuilder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code in 200..399) ChannelStatus.ONLINE else ChannelStatus.OFFLINE
            }
        }.getOrDefault(ChannelStatus.OFFLINE)
    }
}
