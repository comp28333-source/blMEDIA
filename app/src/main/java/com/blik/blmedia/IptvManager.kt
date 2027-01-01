package com.blik.blmedia

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.*

object NetClient {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private val tm = object : X509TrustManager {
        override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
        override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    private val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), SecureRandom()) }
    private val dohHttp = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
    private val dnsCache = java.util.concurrent.ConcurrentHashMap<String, List<java.net.InetAddress>>()
    private val smartDns = object : Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
            if (hostname == "1.1.1.1" || hostname == "8.8.8.8") return Dns.SYSTEM.lookup(hostname)
            dnsCache[hostname]?.let { return it }
            val sys = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrNull()
            if (sys != null && sys.isNotEmpty() && sys.none { it.isAnyLocalAddress || it.isLoopbackAddress }) { dnsCache[hostname] = sys; return sys }
            for (u in listOf("https://8.8.8.8/resolve?name=$hostname&type=A", "https://1.1.1.1/dns-query?name=$hostname&type=A")) {
                val txt = runCatching { dohHttp.newCall(Request.Builder().url(u).header("Accept", "application/dns-json").build()).execute().use { if (it.isSuccessful) it.body?.string() else null } }.getOrNull() ?: continue
                val ips = Regex(""""data"\s*:\s*"(\d+\.\d+\.\d+\.\d+)"""").findAll(txt).mapNotNull { runCatching { java.net.InetAddress.getByName(it.groupValues[1]) }.getOrNull() }.toList()
                if (ips.isNotEmpty()) { dnsCache[hostname] = ips; return ips }
            }
            return sys ?: throw java.net.UnknownHostException(hostname)
        }
    }
    private val jarMap = java.util.concurrent.ConcurrentHashMap<String, List<Cookie>>()
    private val memJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val m = jarMap[url.host].orEmpty().associateBy { it.name }.toMutableMap()
            cookies.forEach { m[it.name] = it }; jarMap[url.host] = m.values.toList()
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> = jarMap[url.host].orEmpty()
    }
    val http: OkHttpClient = OkHttpClient.Builder().cookieJar(memJar).dns(smartDns).connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true).retryOnConnectionFailure(true).build()
    val mediaHttp: OkHttpClient = http.newBuilder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .sslSocketFactory(ssl.socketFactory, tm).hostnameVerifier { _, _ -> true }.build()
    @Volatile var lastErr: String = ""
    fun getText(url: String, headers: Map<String, String> = emptyMap()): String? = try {
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "*/*")
        headers.forEach { (k, v) -> b.header(k, v) }
        val req = b.build()
        val resp = try { http.newCall(req).execute() } catch (_: SSLException) { mediaHttp.newCall(req).execute() }
        resp.use { r ->
            if (r.isSuccessful) { lastErr = ""; r.body?.string() }
            else { lastErr = "HTTP ${r.code}"; null }
        }
    } catch (e: Exception) { lastErr = "${e.javaClass.simpleName}: ${e.message}"; null }
    fun postForm(url: String, form: Map<String, String>, headers: Map<String, String> = emptyMap()): String? = runCatching {
        val fb = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        val b = Request.Builder().url(url).post(fb).header("User-Agent", UA)
        headers.forEach { (k, v) -> b.header(k, v) }
        mediaHttp.newCall(b.build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }.getOrNull()
}

object IptvManager {
    private val attrRe = Regex("""([\w-]+)="([^"]*)"""")
    private val builtInFeeds = listOf(
        "Украинские 🇺🇦" to "https://iptv-org.github.io/iptv/countries/ua.m3u",
        "Украинские 🇺🇦" to "https://iptv-org.github.io/iptv/languages/ukr.m3u",
        "Русские 🇷🇺" to "https://iptv-org.github.io/iptv/countries/ru.m3u",
        "Русские 🇷🇺" to "https://iptv-org.github.io/iptv/languages/rus.m3u",
        "Музыка и Релакс 🎵" to "https://iptv-org.github.io/iptv/categories/music.m3u",
        "Музыка и Релакс 🎵" to "https://iptv-org.github.io/iptv/categories/relax.m3u"
    )
    private fun smartCat(name: String, baseCat: String): String {
        if (baseCat.contains("Музыка")) return baseCat
        val n = name.lowercase()
        return when {
            Regex("мульт|дет|kids|піксель|нікелодеон|карусель|плюсплюс|малятко|disney|nick").containsMatchIn(n) -> "Мультфильмы 🧸"
            Regex("кино|фильм|фільм|cinema|tv1000|vip|комед|боевик|сериал|movie|иллюз|дом кино").containsMatchIn(n) -> "Фильмовые 🎬"
            Regex("спорт|футбол|матч|euro|бокс|хоккей|sport|setanta").containsMatchIn(n) -> "Спорт ⚽"
            Regex("наук|истор|природ|discovery|geo|планет|мега|путешест|охота|рыбал").containsMatchIn(n) -> "Познавательные 🌍"
            Regex("новост|новин|news|24|прямий|еспресо|рада|ictv|1[+]1|интер|стб|новий").containsMatchIn(n) -> baseCat
            Regex("развлек|юмор|тнт|стс|новый|тет|к1|к2|квартал|шоу|comedy|перец|пятниц").containsMatchIn(n) -> "Развлекательные ⭐"
            Regex("муз|music|mtv|ru[.]tv|муз-тв|bridge|релакс|relax|chill").containsMatchIn(n) -> "Музыка и Релакс 🎵"
            else -> baseCat
        }
    }
    fun parseM3u(text: String, playlistId: Long = 1L, forceGroup: String? = null): List<IptvChannel> {
        val res = mutableListOf<IptvChannel>()
        var name = ""; var group = forceGroup ?: "Общие"; var logo = ""; var tvg = ""; var ua = ""; var ref = ""
        for (raw in text.lines()) {
            val line = raw.trim(); if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", true)) {
                val attrs = attrRe.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                logo = attrs["tvg-logo"].orEmpty(); tvg = attrs["tvg-id"].orEmpty()
                group = forceGroup ?: attrs["group-title"]?.ifBlank { null } ?: "Общие"
                name = line.substringAfterLast(",", "").trim().ifBlank { "Канал" }
            } else if (line.startsWith("#EXTGRP:", true) && forceGroup == null) { group = line.substringAfter(":").trim().ifBlank { group } }
            else if (line.startsWith("#EXTVLCOPT:http-user-agent=", true)) { ua = line.substringAfter("=") }
            else if (line.startsWith("#EXTVLCOPT:http-referrer=", true)) { ref = line.substringAfter("=") }
            else if (!line.startsWith("#") && (line.startsWith("http", true) || line.startsWith("rtsp", true) || line.startsWith("rtmp", true))) {
                val suffix = listOfNotNull(ua.takeIf { it.isNotBlank() }?.let { "User-Agent=$it" }, ref.takeIf { it.isNotBlank() }?.let { "Referer=$it" }).joinToString("&")
                val finalUrl = if (suffix.isNotBlank() && !line.contains("|")) "$line|$suffix" else line
                res += IptvChannel(0L, playlistId, name.ifBlank { "Канал ${res.size + 1}" }, group, logo, finalUrl, tvg)
                name = ""; logo = ""; tvg = ""; ua = ""; ref = ""; group = forceGroup ?: "Общие"
            }
        }
        return res
    }
    fun exportM3u(channels: List<IptvChannel>): String = buildString {
        appendLine("#EXTM3U")
        for (c in channels) { appendLine("""#EXTINF:-1 tvg-id="${c.tvgId}" tvg-logo="${c.logoUrl}" group-title="${c.groupTitle}",${c.name}"""); appendLine(c.streamUrl) }
    }
    fun seedFallbackChannels(playlistId: Long) = listOf(
        IptvChannel(0, playlistId, "1+1 Марафон", "Украинские 🇺🇦", "", "https://live-1plus1.1plus1.video/live/1plus1.m3u8"),
        IptvChannel(0, playlistId, "ICTV", "Украинские 🇺🇦", "", "https://live.starlight.media/ictv/ictv.m3u8"),
        IptvChannel(0, playlistId, "СТБ", "Украинские 🇺🇦", "", "https://live.starlight.media/stb/stb.m3u8")
    )
    suspend fun fetchBuiltInPlaylist(playlistId: Long): List<IptvChannel> = withContext(Dispatchers.IO) {
        val seen = HashSet<String>(); val all = mutableListOf<IptvChannel>()
        for ((cat, url) in builtInFeeds) {
            val txt = NetClient.getText(url) ?: continue
            for (ch in parseM3u(txt, playlistId, forceGroup = cat).take(160)) if (!ch.name.contains("megogo", true) && !ch.streamUrl.contains("megogo", true) && seen.add(ch.streamUrl)) all += ch.copy(groupTitle = smartCat(ch.name, cat))
        }
        if (all.isEmpty()) seedFallbackChannels(playlistId) else all
    }
    suspend fun fetchFromUrl(url: String, playlistId: Long) = withContext(Dispatchers.IO) { NetClient.getText(url)?.let { parseM3u(it, playlistId) } ?: emptyList() }
    suspend fun checkStreamAlive(url: String): ChannelStatus = withContext(Dispatchers.IO) {
        val clean = url.substringBefore("|")
        runCatching {
            val req = Request.Builder().url(clean).header("User-Agent", NetClient.UA).get().build()
            NetClient.mediaHttp.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
                .newCall(req).execute().use { r ->
                    if (r.code !in 200..399) return@use ChannelStatus.OFFLINE
                    val ct = r.header("Content-Type").orEmpty()
                    if (ct.contains("text/html", true)) return@use ChannelStatus.OFFLINE
                    if (clean.contains(".m3u8", true)) {
                        val buf = ByteArray(512); val n = r.body?.byteStream()?.read(buf) ?: 0
                        val head = String(buf, 0, n.coerceAtLeast(0))
                        if (!head.contains("#EXTM3U")) return@use ChannelStatus.OFFLINE
                    }
                    ChannelStatus.ONLINE
                }
        }.getOrDefault(ChannelStatus.OFFLINE)
    }
}
