package com.blik.blmedia

import kotlinx.serialization.json.*
import java.net.URLEncoder

object Balancers {
    private val json = VodProviders.json
    private val filmixApis = listOf("http://filmixapp.cyou/api/v2")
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
        val bal = allohaPlayers(kpId, imdbId, item.title)
        VodDetails(item, desc, out + bal)
    }.getOrNull()

    fun allohaCatalog(catId: String, query: String? = null): List<VodItem> = runCatching {
        val tok = "04941a9a3ca3ac16e2b4327347bbc1"
        val url = if (!query.isNullOrBlank()) "https://api.alloha.tv/?token=$tok&name=${URLEncoder.encode(query, "UTF-8")}"
        else when (catId) {
            "series" -> "https://api.alloha.tv/?token=$tok&list=serial&order=date&page=1"
            "anime" -> "https://api.alloha.tv/?token=$tok&list=anime&order=date&page=1"
            else -> "https://api.alloha.tv/?token=$tok&list=movie&order=date&page=1"
        }
        val txt = NetClient.getText(url, mapOf("Accept" to "application/json")) ?: return@runCatching emptyList()
        val rawData = json.parseToJsonElement(txt).obj()?.get("data")
        val list = rawData.arr()?.mapNotNull { it.obj() } ?: listOfNotNull(rawData.obj())
        list.mapNotNull { o ->
            val name = o["name"].str().ifBlank { return@mapNotNull null }
            val kp = o["id_kp"].str(); val imdb = o["id_imdb"].str()
            val id = kp.ifBlank { imdb.ifBlank { name.hashCode().toString() } }
            VodItem("alloha", id, name, o["original_name"].str(), o["poster"].str(),
                o["year"].str(), o["country"].str(), o["genre"].str(), o["quality"].str().ifBlank { "HD" }, "Видео", "alloha:$kp:$imdb")
        }
    }.getOrDefault(emptyList())

    fun allohaPlayers(kpId: String, imdbId: String, title: String): List<VodTranslation> = runCatching {
        val tok = "04941a9a3ca3ac16e2b4327347bbc1"
        val qs = listOfNotNull(kpId.takeIf { it.isNotBlank() && it != "0" }?.let { "kp=$it" },
            "name=${URLEncoder.encode(title, "UTF-8")}", imdbId.takeIf { it.startsWith("tt") }?.let { "imdb=$it" })
        for (q in qs) {
            val txt = NetClient.getText("https://api.alloha.tv/?token=$tok&$q", mapOf("Accept" to "application/json")) ?: continue
            val data = json.parseToJsonElement(txt).obj()?.get("data").obj() ?: continue
            val out = mutableListOf<VodTranslation>()
            data["seasons"].obj()?.forEach { (sk, sv) ->
                val sNum = sk.filter { it.isDigit() }.toIntOrNull() ?: 1
                val eps = sv.obj()?.get("episodes").obj()?.entries?.mapNotNull { (ek, ev) ->
                    val eo = ev.obj() ?: return@mapNotNull null
                    val eNum = ek.filter { it.isDigit() }.toIntOrNull() ?: 1
                    val ifr = eo["iframe"].str().ifBlank { return@mapNotNull null }
                    VodEpisode("s${sNum}e${eNum}", "Серия $eNum", sNum, eNum, embedUrl = ifr)
                }?.sortedBy { it.episode } ?: emptyList()
                if (eps.isNotEmpty()) out += VodTranslation("Сезон $sNum (Alloha)", eps)
            }
            if (out.isEmpty()) data["translation_iframe"].obj()?.values?.mapNotNull { it.obj() }?.forEach { t ->
                val tr = t["name"].str().ifBlank { "Alloha" }
                val ifr = t["iframe"].str().ifBlank { return@forEach }
                out += VodTranslation(tr, listOf(VodEpisode("al_$tr", "Смотреть ($tr)", 1, 1, embedUrl = ifr)))
            }
            if (out.isEmpty()) data["iframe"].str().takeIf { it.startsWith("http") }?.let {
                out += VodTranslation("Alloha", listOf(VodEpisode("al_def", "Смотреть", 1, 1, embedUrl = it)))
            }
            if (out.isNotEmpty()) return@runCatching out
        }
        emptyList()
    }.getOrDefault(emptyList())
}
