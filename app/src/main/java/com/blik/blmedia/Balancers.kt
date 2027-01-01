package com.blik.blmedia

import kotlinx.serialization.json.*
import java.net.URLEncoder

object Balancers {
    private val json = VodProviders.json
    private val filmixApis = listOf("http://filmixapp.cyou/api/v2")
    private const val DEV = "user_dev_apk=2.0.9&user_dev_id=blmedia9921&user_dev_name=Android&user_dev_os=14&user_dev_vendor=Google"
    var filmixToken = ""
    var filmixCode = ""
    private val streamRe = Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""")

    private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray

    fun requestFilmixPair(): Pair<String, String>? = runCatching {
        val txt = NetClient.getText("${filmixApis[0]}/token_request?$DEV") ?: return@runCatching null
        val o = json.parseToJsonElement(txt).obj() ?: return@runCatching null
        val code = o["code"].str(); val tok = o["user_dev_token"].str()
        if (code.isNotBlank() && tok.isNotBlank()) { filmixCode = code; filmixToken = tok; code to tok } else null
    }.getOrNull()

    private fun getFilmixJson(path: String): JsonElement? {
        for (b in filmixApis) {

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
            VodItem("filmix", id, title, o["original_title"].str().ifBlank { o["original_name"].str() }, o["poster"].str(),
                o["year"].str(), ctry, gen, o["quality"].str().ifBlank { "HD" }, "Видео", "filmix_api:$id:${o["kp_id"].str()}:${o["alt_name"].str()}")
        }
    }.getOrDefault(emptyList())

    private fun extractQualities(raw: String, quals: List<String>): Map<String, String> {
        if (raw.isBlank() || raw.contains("abuse_", true)) return emptyMap()
        val m = linkedMapOf<String, String>()
        val list = if (quals.isNotEmpty()) quals else listOf("360", "480", "720", "1080")
        for (q in list) {
            val u = when {
                raw.contains("%s") -> raw.replace("%s", q)
                Regex("""\[[^\]]+\]""").containsMatchIn(raw) -> raw.replace(Regex("""\[[^\]]+\]"""), q)
                else -> raw
            }
            if (u.startsWith("http")) m["${q}p"] = u
        }
        return m
    }

    fun findImdbId(q: String): String = runCatching {
        val enc = URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")
        val txt = NetClient.getText("https://v3.sg.media-imdb.com/suggestion/x/$enc.json") ?: return@runCatching ""
        json.parseToJsonElement(txt).obj()?.get("d").arr()?.firstOrNull()?.obj()?.get("id").str()
    }.getOrDefault("")

    private fun filmixWebPlayers(id: String): List<VodTranslation> = runCatching {
        val base = "https://filmix.gg"
        val playUrl = "$base/play/$id"
        NetClient.getText(playUrl)
        val body = NetClient.postForm("$base/api/movies/player-data?t=${System.currentTimeMillis()}",
            mapOf("post_id" to id, "showfull" to "true"),
            mapOf("X-Requested-With" to "XMLHttpRequest", "Referer" to playUrl)) ?: return@runCatching emptyList()
        val msg = json.parseToJsonElement(body).obj()?.get("message").obj() ?: return@runCatching emptyList()
        val linksObj = msg["hash"].obj()?.get("links").obj() ?: msg["translations"].obj()?.get("video").obj()
        val names = linksObj?.keys?.toList().orEmpty().ifEmpty { listOf("Filmix Плеер") }
        names.map { tr -> VodTranslation(tr, listOf(VodEpisode("fxp_$tr", "Смотреть ($tr)", 1, 1, embedUrl = playUrl))) }
    }.getOrDefault(emptyList())

    fun filmixDetails(item: VodItem): VodDetails? = runCatching {
        val parts = item.pageUrl.split(":"); val id = parts.getOrNull(1) ?: return@runCatching null
        val o = getFilmixJson("/post/$id").obj()
        val kpId = o?.get("kp_id").str().ifBlank { parts.getOrNull(2).orEmpty() }
        val imdbId = o?.get("imdb_id").str().ifBlank { findImdbId(item.origTitle.ifBlank { item.title }) }
        val desc = o?.get("short_story").str().replace(Regex("<[^>]+>"), "").trim()
        val links = o?.get("player_links").obj()
        val out = mutableListOf<VodTranslation>()
        links?.get("movie").arr()?.mapNotNull { it.obj() }?.forEach { mo ->
            val tr = mo["translation"].str().ifBlank { "Filmix" }
            if (tr.contains("Заблокировано", true)) return@forEach
            val qMap = extractQualities(mo["link"].str(), mo["qualities"].arr()?.map { it.str() } ?: emptyList())
            val defU = qMap["480p"] ?: qMap.values.firstOrNull().orEmpty()
            if (defU.isNotBlank()) out += VodTranslation(tr, listOf(VodEpisode("fx", "Смотреть", 1, 1, streamUrl = defU, qualities = qMap)))
        }
        links?.get("playlist").obj()?.forEach { (sk, sv) ->
            val sNum = sk.filter { it.isDigit() }.toIntOrNull() ?: 1
            sv.obj()?.forEach { (trName, epMap) ->
                val eps = epMap.obj()?.entries?.mapNotNull { (ek, ev) ->
                    val eo = ev.obj() ?: return@mapNotNull null
                    val qMap = extractQualities(eo["link"].str(), eo["qualities"].arr()?.map { it.str() } ?: emptyList())
                    val defU = qMap["480p"] ?: qMap.values.firstOrNull() ?: return@mapNotNull null
                    val eNum = ek.filter { it.isDigit() }.toIntOrNull() ?: 1
                    VodEpisode("s${sNum}e${eNum}", "Сезон $sNum • Серия $eNum", sNum, eNum, streamUrl = defU, qualities = qMap)
                }?.sortedBy { it.episode } ?: emptyList()
                if (eps.isNotEmpty()) out += VodTranslation("$trName (S$sNum)", eps)
            }
        }
        val bal = if (out.isEmpty()) filmixWebPlayers(id) else emptyList()
        VodDetails(item, desc, out + bal)
    }.getOrNull()

    fun allohaCatalog(catId: String, query: String? = null): List<VodItem> = emptyList()
    fun allohaPlayers(kpId: String, imdbId: String, title: String): List<VodTranslation> = emptyList()
}
