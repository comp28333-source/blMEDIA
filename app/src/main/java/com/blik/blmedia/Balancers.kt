package com.blik.blmedia

import kotlinx.serialization.json.*
import java.net.URLEncoder

object Balancers {
    private val json = VodProviders.json
    private val filmixApis = listOf("http://filmixapp.cyou/api/v2", "https://filmixapp.vip/api/v2", "http://filmixapp.me/api/v2")
    private const val DEV = "user_dev_apk=2.0.9&user_dev_id=blmedia9921&user_dev_name=Android&user_dev_os=14&user_dev_vendor=Google"

    private fun getFilmixJson(path: String): JsonElement? {
        for (b in filmixApis) {
            val sep = if (path.contains("?")) "&" else "?"
            val txt = NetClient.getText("$b$path$sep$DEV") ?: continue
            val el = runCatching { json.parseToJsonElement(txt) }.getOrNull() ?: continue
            return el
        }
        return null
    }

    fun filmixCatalog(catId: String, query: String? = null): List<VodItem> {
        val path = if (!query.isNullOrBlank()) "/search?story=${URLEncoder.encode(query, "UTF-8")}"
        else when (catId) {
            "films" -> "/catalog?orderby=date&orderdir=desc&filter=s0"
            "series" -> "/catalog?orderby=date&orderdir=desc&filter=s7"
            "cartoons" -> "/catalog?orderby=date&orderdir=desc&filter=s14"
            "anime" -> "/catalog?orderby=date&orderdir=desc&filter=s93"
            else -> "/popular"
        }
        val el = getFilmixJson(path) ?: return emptyList()
        val arr = (el as? JsonArray) ?: (el as? JsonObject)?.get("items")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = o["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val orig = o["original_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val poster = o["poster"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val year = o["year"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val country = o["countries"]?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content }.orEmpty()
            val genre = o["categories"]?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content }.orEmpty()
            val qual = o["quality"]?.jsonPrimitive?.contentOrNull ?: "HD"
            val kp = o["kp_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            VodItem("filmix", id, title, orig, poster, year, country, genre, qual, "Видео", "filmix_api:$id:$kp")
        }
    }

    private fun expandLink(raw: String, quals: List<String>): String {
        val q = listOf("1080", "720", "480", "360").firstOrNull { quals.isEmpty() || quals.contains(it) } ?: "480"
        return raw.replace("%s", q)
    }

    fun filmixDetails(item: VodItem): VodDetails? {
        val parts = item.pageUrl.split(":")
        val id = parts.getOrNull(1) ?: return null
        val kpId = parts.getOrNull(2).orEmpty()
        val o = getFilmixJson("/post/$id") as? JsonObject ?: return null
        val desc = o["short_story"]?.jsonPrimitive?.contentOrNull?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty()
        val links = o["player_links"]?.jsonObject
        val out = mutableListOf<VodTranslation>()
        links?.get("movie")?.jsonArray?.forEach { m ->
            val mo = m.jsonObject
            val tr = mo["translation"]?.jsonPrimitive?.contentOrNull ?: "Filmix"
            val raw = mo["link"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val qs = mo["qualities"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            val u = expandLink(raw, qs)
            if (u.startsWith("http")) out += VodTranslation(tr, listOf(VodEpisode("fx", "Смотреть", 1, 1, streamUrl = u)))
        }
        links?.get("playlist")?.jsonObject?.forEach { (seasonKey, sVal) ->
            val sNum = seasonKey.filter { it.isDigit() }.toIntOrNull() ?: 1
            (sVal as? JsonObject)?.forEach { (trName, epMap) ->
                val eps = (epMap as? JsonObject)?.entries?.mapNotNull { (epKey, epVal) ->
                    val eo = epVal as? JsonObject ?: return@mapNotNull null
                    val raw = eo["link"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val qs = eo["qualities"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
                    val eNum = epKey.filter { it.isDigit() }.toIntOrNull() ?: 1
                    VodEpisode("s${sNum}e${eNum}", "Сезон $sNum • Серия $eNum", sNum, eNum, streamUrl = expandLink(raw, qs))
                }?.sortedBy { it.episode } ?: emptyList()
                if (eps.isNotEmpty()) out += VodTranslation("$trName (S$sNum)", eps)
            }
        }
        val bal = if (out.isEmpty()) kinoboxPlayers(kpId, item.title) else emptyList()
        return VodDetails(item, desc, out + bal)
    }

    fun kinoboxPlayers(kpId: String, title: String): List<VodTranslation> {
        val q = if (kpId.isNotBlank() && kpId != "0") "kinopoisk=$kpId" else "title=${URLEncoder.encode(title, "UTF-8")}"
        val txt = NetClient.getText("https://kinobox.tv/api/players?$q")
            ?: NetClient.getText("https://api.kinobox.tv/api/players?$q") ?: return emptyList()
        val arr = runCatching { json.parseToJsonElement(txt).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val type = o["type"]?.jsonPrimitive?.contentOrNull ?: "Балансер"
            val iframe = o["iframeUrl"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = if (iframe.startsWith("//")) "https:$iframe" else iframe
            VodTranslation(type, listOf(VodEpisode("kb_$type", "Смотреть ($type)", 1, 1, embedUrl = url)))
        }
    }
}
