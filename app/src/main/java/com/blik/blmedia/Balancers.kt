package com.blik.blmedia

import kotlinx.serialization.json.*
import java.net.URLEncoder

object Balancers {
    private val json = VodProviders.json
    private val filmixApis = listOf("http://filmixapp.cyou/api/v2", "https://filmixapp.vip/api/v2", "http://filmixapp.me/api/v2")
    private const val DEV = "user_dev_apk=2.0.9&user_dev_id=blmedia9921&user_dev_name=Android&user_dev_os=14&user_dev_vendor=Google"
    private var filmixToken = ""
    private val streamRe = Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""")

    private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray

    private fun getFilmixJson(path: String): JsonElement? {
        for (b in filmixApis) {
            if (filmixToken.isBlank()) {
                val tk = NetClient.getText("$b/token_request?$DEV")?.let { runCatching { json.parseToJsonElement(it).obj()?.get("code").str() }.getOrNull() }
                if (!tk.isNullOrBlank()) filmixToken = tk
            }
            val sep = if (path.contains("?")) "&" else "?"
            val tok = if (filmixToken.isNotBlank()) "&user_dev_token=$filmixToken" else ""
            val txt = NetClient.getText("$b$path$sep$DEV$tok") ?: continue
            val el = runCatching { json.parseToJsonElement(txt) }.getOrNull() ?: continue
            return el
        }
        return null
    }

    fun filmixCatalog(catId: String, query: String? = null): List<VodItem> = runCatching {
        val path = if (!query.isNullOrBlank()) "/search?story=${URLEncoder.encode(query, "UTF-8")}"
        else when (catId) {
            "films" -> "/catalog?orderby=date&orderdir=desc&filter=s0"; "series" -> "/catalog?orderby=date&orderdir=desc&filter=s7"
            "cartoons" -> "/catalog?orderby=date&orderdir=desc&filter=s14"; "anime" -> "/catalog?orderby=date&orderdir=desc&filter=s93"
            else -> "/popular"
        }
        val el = getFilmixJson(path) ?: return@runCatching emptyList()
        val arr = el.arr() ?: el.obj()?.get("items").arr() ?: return@runCatching emptyList()
        arr.mapNotNull { it.obj() }.mapNotNull { o ->
            val id = o["id"].str().ifBlank { return@mapNotNull null }
            val title = o["title"].str().ifBlank { return@mapNotNull null }
            val ctry = o["countries"].arr()?.joinToString(", ") { it.str() }.orEmpty()
            val gen = o["categories"].arr()?.joinToString(", ") { it.str() }.orEmpty()
            VodItem("filmix", id, title, o["original_name"].str(), o["poster"].str(),
                o["year"].str(), ctry, gen, o["quality"].str().ifBlank { "HD" }, "Видео", "filmix_api:$id:${o["kp_id"].str()}")
        }
    }.getOrDefault(emptyList())

    private fun expandLink(raw: String, quals: List<String>): String {
        val q = listOf("1080", "720", "480", "360").firstOrNull { quals.isEmpty() || quals.contains(it) } ?: "480"
        return raw.replace("%s", q)
    }

    fun findImdbId(q: String): String = runCatching {
        val enc = URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")
        val txt = NetClient.getText("https://v3.sg.media-imdb.com/suggestion/x/$enc.json") ?: return@runCatching ""
        json.parseToJsonElement(txt).obj()?.get("d").arr()?.firstOrNull()?.obj()?.get("id").str()
    }.getOrDefault("")

    fun filmixDetails(item: VodItem): VodDetails? = runCatching {
        val parts = item.pageUrl.split(":"); val id = parts.getOrNull(1) ?: return@runCatching null
        val o = getFilmixJson("/post/$id").obj()
        val kpId = o?.get("kp_id").str().ifBlank { parts.getOrNull(2).orEmpty() }
        val imdbId = o?.get("imdb_id").str().ifBlank { findImdbId(item.origTitle.ifBlank { item.title }) }
        val desc = o?.get("short_story").str().replace(Regex("<[^>]+>"), "").trim()
        val links = o?.get("player_links").obj()
        val out = mutableListOf<VodTranslation>()
        links?.get("movie").arr()?.mapNotNull { it.obj() }?.forEach { mo ->
            val u = expandLink(mo["link"].str(), mo["qualities"].arr()?.map { it.str() } ?: emptyList())
            if (u.startsWith("http")) out += VodTranslation(mo["translation"].str().ifBlank { "Filmix" }, listOf(VodEpisode("fx", "Смотреть", 1, 1, streamUrl = u)))
        }
        links?.get("playlist").obj()?.forEach { (sk, sv) ->
            val sNum = sk.filter { it.isDigit() }.toIntOrNull() ?: 1
            sv.obj()?.forEach { (trName, epMap) ->
                val eps = epMap.obj()?.entries?.mapNotNull { (ek, ev) ->
                    val eo = ev.obj() ?: return@mapNotNull null
                    val u = expandLink(eo["link"].str(), eo["qualities"].arr()?.map { it.str() } ?: emptyList())
                    val eNum = ek.filter { it.isDigit() }.toIntOrNull() ?: 1
                    if (u.startsWith("http")) VodEpisode("s${sNum}e${eNum}", "Сезон $sNum • Серия $eNum", sNum, eNum, streamUrl = u) else null
                }?.sortedBy { it.episode } ?: emptyList()
                if (eps.isNotEmpty()) out += VodTranslation("$trName (S$sNum)", eps)
            }
        }
        val extra = if (out.isEmpty()) kinoboxPlayers(kpId, imdbId, item.title) + kodikPlayers(kpId, imdbId, item.title) else emptyList()
        VodDetails(item, desc, out + extra)
    }.getOrNull()

    fun kinoboxPlayers(kpId: String, imdbId: String, title: String): List<VodTranslation> = runCatching {
        val qs = listOfNotNull(kpId.takeIf { it.isNotBlank() && it != "0" }?.let { "kinopoisk=$it" },
            imdbId.takeIf { it.startsWith("tt") }?.let { "imdb=$it" }, "title=${URLEncoder.encode(title, "UTF-8")}")
        val hdrs = mapOf("Referer" to "https://kinobox.tv/", "Origin" to "https://kinobox.tv")
        for (q in qs) {
            val txt = NetClient.getText("https://kinobox.tv/api/players?$q", hdrs) ?: continue
            val arr = json.parseToJsonElement(txt).arr() ?: continue
            val res = arr.mapNotNull { it.obj() }.mapNotNull { o ->
                val type = o["type"].str().ifBlank { "Балансер" }
                val iframe = o["iframeUrl"].str().ifBlank { return@mapNotNull null }
                val url = if (iframe.startsWith("//")) "https:$iframe" else iframe
                val direct = NetClient.getText(url, hdrs)?.let { streamRe.find(it)?.value?.replace("\\/", "/") }.orEmpty()
                VodTranslation(type, listOf(VodEpisode("kb_$type", "Смотреть ($type)", 1, 1, streamUrl = direct, embedUrl = if (direct.isBlank()) url else "")))
            }
            if (res.isNotEmpty()) return@runCatching res
        }
        emptyList()
    }.getOrDefault(emptyList())

    fun kodikPlayers(kpId: String, imdbId: String, title: String): List<VodTranslation> = runCatching {
        val tok = "447d179e875efe44217f20d1ee2146be"
        val q = when {
            kpId.isNotBlank() && kpId != "0" -> "kinopoisk_id=$kpId"
            imdbId.startsWith("tt") -> "imdb_id=$imdbId"
            else -> "title=${URLEncoder.encode(title, "UTF-8")}"
        }
        val txt = NetClient.getText("https://kodikapi.com/search?token=$tok&$q&with_episodes=true") ?: return@runCatching emptyList()
        val arr = json.parseToJsonElement(txt).obj()?.get("results").arr() ?: return@runCatching emptyList()
        arr.take(5).mapNotNull { it.obj() }.mapNotNull { o ->
            val tr = o["translation"].obj()?.get("title").str().ifBlank { "Kodik" }
            val link = o["link"].str().ifBlank { return@mapNotNull null }
            val url = if (link.startsWith("//")) "https:$link" else link
            VodTranslation("Kodik ($tr)", listOf(VodEpisode("kd_$tr", "Смотреть", 1, 1, embedUrl = url)))
        }
    }.getOrDefault(emptyList())
}
