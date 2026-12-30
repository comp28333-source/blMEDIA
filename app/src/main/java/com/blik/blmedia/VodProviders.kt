package com.blik.blmedia

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import java.net.URLEncoder

object VodProviders {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val yearRe = Regex("""\b(19\d{2}|20[0-3]\d)\b""")

    val defaultServices = listOf(
        VodService("filmix", "FILMIX", "https://filmix.my", "RU", true, true, 1, "Фильмы, сериалы, 4K"),
        VodService("hdrezka", "HDREZKA", "https://hdrezka.ag", "RU/UA", true, true, 2, "Фильмы, сериалы, аниме, дорамы"),
        VodService("eneyida", "ENEYIDA(UA)", "https://eneyida.tv", "UA", true, true, 3, "Український каталог фільмів та аніме"),
        VodService("uakino", "UAKINO(UA)", "https://uakino.me", "UA", true, false, 4, "Фільми, серіали, дорами українською"),
        VodService("anilibria", "ANILIBRIA", "https://api.anilibria.tv", "RU", true, true, 5, "Аниме в озвучке AniLibria (прямой HLS)"),
        VodService("doramy", "DORAMACLUB", "https://doramy.club", "RU", true, false, 6, "Дорамы Кореи, Китая, Японии"),
        VodService("kodik", "KODIK (Аниме/Дорамы)", "https://shikimori.one", "RU", true, false, 7, "Каталог аниме и дорам"),
        VodService("seasonvar", "SEASONVAR", "http://seasonvar.ru", "RU", true, false, 8, "Русские и зарубежные сериалы"),
        VodService("kinodb", "KINODB", "https://kinogo.inc", "RU", true, false, 9, "Новинки кино и сериалов"),
        VodService("zetflix", "ZETFLIX", "https://zetflix.online", "RU", true, false, 10, "Фильмы и сериалы онлайн"),
        VodService("zona", "ZONA.MOBI", "https://w140.zona.plus", "RU", true, false, 11, "Большой архив фильмов и сериалов")
    )

    fun categoriesFor(serviceId: String): List<VodCategory> = listOf(
        VodCategory("all", "Полный список", "", 0xFF546E7A),
        VodCategory("films", "Фильмы", "films", 0xFF0D5AA7),
        VodCategory("series", "Сериалы", "series", 0xFF5E35B1),
        VodCategory("cartoons", "Мультфильмы", "cartoons", 0xFF00897B),
        VodCategory("anime", "Аниме", "anime", 0xFFD81B60),
        VodCategory("doramy", "Дорамы", "doramy", 0xFF8E24AA),
        VodCategory("4k", "Ultra HD 4K", "4k", 0xFF00695C),
        VodCategory("tv", "ТВ шоу", "tv", 0xFF6D4C41)
    )

    private fun categoryPath(service: VodService, catId: String): String {
        val b = service.baseUrl.trimEnd('/')
        return when (service.id) {
            "hdrezka" -> when (catId) {
                "films" -> "$b/films/"; "series" -> "$b/series/"; "cartoons" -> "$b/cartoons/"
                "anime" -> "$b/animation/"; "doramy" -> "$b/series/doramy/"; else -> b
            }
            "eneyida" -> when (catId) {
                "films" -> "$b/films/"; "series" -> "$b/series/"; "cartoons" -> "$b/cartoons/"
                "anime" -> "$b/anime/"; else -> b
            }
            "uakino" -> when (catId) {
                "films" -> "$b/filmy/"; "series" -> "$b/seriesss/"; "cartoons" -> "$b/cartoon/"
                "anime" -> "$b/animeukr/"; "doramy" -> "$b/seriesss/doramy/"; else -> b
            }
            "doramy" -> if (catId == "all") b else "$b/country/"
            else -> when (catId) {
                "films" -> "$b/films/"; "series" -> "$b/series/"; "cartoons" -> "$b/multfilmy/"
                "anime" -> "$b/anime/"; "doramy" -> "$b/doramy/"; else -> b
            }
        }
    }

    private fun loadAnilibria(base: String, query: String?): List<VodItem> {
        val url = if (query.isNullOrBlank()) "$base/v3/title/updates?limit=30"
        else "$base/v3/title/search?search=${URLEncoder.encode(query, "UTF-8")}&limit=30"
        val txt = NetClient.getText(url) ?: return emptyList()
        val arr = runCatching { json.parseToJsonElement(txt).jsonObject["list"]?.jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val names = o["names"]?.jsonObject
            val title = names?.get("ru")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val pPath = o["posters"]?.jsonObject?.get("medium")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
            val poster = if (pPath.startsWith("http")) pPath else "https://anilibria.tv$pPath"
            val yr = o["season"]?.jsonObject?.get("year")?.jsonPrimitive?.contentOrNull.orEmpty()
            val genres = o["genres"]?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content }.orEmpty()
            VodItem("anilibria", id, title, names["en"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                poster, yr, "Япония", genres.ifBlank { "Аниме" }, "HD", "Аниме", "$base/v3/title?id=$id")
        }
    }

    private fun loadShikimori(base: String, query: String?): List<VodItem> {
        val q = if (query.isNullOrBlank()) "$base/api/animes?limit=24&order=popularity"
        else "$base/api/animes?limit=24&search=${URLEncoder.encode(query, "UTF-8")}"
        val txt = NetClient.getText(q) ?: return emptyList()
        val arr = runCatching { json.parseToJsonElement(txt).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val ru = o["russian"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val img = o["image"]?.jsonObject?.get("original")?.jsonPrimitive?.contentOrNull.orEmpty()
            val yr = o["aired_on"]?.jsonPrimitive?.contentOrNull?.take(4).orEmpty()
            VodItem("kodik", id, ru, o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                if (img.startsWith("http")) img else "$base$img", yr, "Япония", "Аниме", "HD", "Аниме", "$base/animes/$id")
        }
    }

    private fun loadAnilibriaDetails(item: VodItem): VodDetails? {
        val txt = NetClient.getText(item.pageUrl) ?: return null
        val o = runCatching { json.parseToJsonElement(txt).jsonObject }.getOrNull() ?: return null
        val desc = o["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val player = o["player"]?.jsonObject
        val host = player?.get("host")?.jsonPrimitive?.contentOrNull?.let { if (it.startsWith("http")) it else "https://$it" } ?: "https://cache.libria.fun"
        val eps = player?.get("list")?.jsonObject?.entries?.mapNotNull { (_, v) ->
            val eo = v.jsonObject
            val num = eo["episode"]?.jsonPrimitive?.intOrNull ?: 1
            val hls = eo["hls"]?.jsonObject
            val p = hls?.get("fhd")?.jsonPrimitive?.contentOrNull ?: hls?.get("hd")?.jsonPrimitive?.contentOrNull ?: hls?.get("sd")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            VodEpisode("ep_$num", "Серия $num", 1, num, if (p.startsWith("http")) p else "$host$p")
        }?.sortedBy { it.episode } ?: emptyList()
        return VodDetails(item, desc, listOf(VodTranslation("AniLibria", eps)))
    }

    private val imgExtRe = Regex("""\.(?:jpg|jpeg|png|webp|gif)(?:\?.*)?$""", RegexOption.IGNORE_CASE)
    private val streamRe = Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""")

    private fun parseHtmlCatalog(service: VodService, url: String): List<VodItem> {
        val html = NetClient.getText(url) ?: return emptyList()
        val doc = Jsoup.parse(html, service.baseUrl)
        val cards = doc.select("div.b-content__inline_item, article.short, article.shortstory, div.movie-item, div.short-item, div.post-item")
        return cards.take(36).mapIndexedNotNull { idx, el ->
            val link = el.selectFirst("div.b-content__inline_item-link a, h2 a, h3 a, .title a, .movie-title a, a[href$=.html]")
                ?: el.select("a[href]").firstOrNull { !imgExtRe.containsMatchIn(it.absUrl("href")) } ?: return@mapIndexedNotNull null
            val href = link.absUrl("href").takeIf { it.startsWith("http") && !imgExtRe.containsMatchIn(it) } ?: return@mapIndexedNotNull null
            val title = el.selectFirst("div.b-content__inline_item-link a, h2, h3, .title, .movie-title, .short_title")?.text()?.trim()
                ?: link.attr("title").ifBlank { link.text() }.trim()
            if (title.isBlank()) return@mapIndexedNotNull null
            val imgEl = el.selectFirst("img")
            val poster = imgEl?.absUrl("data-src")?.ifBlank { imgEl.absUrl("src") }.orEmpty()
            val meta = el.selectFirst("div.b-content__inline_item-link div, .short_meta, .meta, .movie-desc, .subtitle")?.text().orEmpty()
            val parts = meta.split(",", "/").map { it.trim() }.filter { it.isNotEmpty() }
            val year = yearRe.find(meta)?.value ?: parts.firstOrNull { it.matches(yearRe) }.orEmpty()
            val country = parts.getOrNull(1)?.takeIf { !it.matches(yearRe) } ?: if (service.langTag == "UA") "Україна / США" else "США / Мир"
            val genre = parts.drop(2).joinToString(", ").ifBlank { el.select(".genre, .cat").text().ifBlank { "Кино" } }
            val qual = el.selectFirst(".quality, .label, .hd, i.entity")?.text()?.trim()?.ifBlank { "HD" } ?: "HD"
            VodItem(service.id, "${service.id}_$idx", title, "", poster, year, country, genre, qual, "Видео", href)
        }
    }

    private fun decodeRezka(s: String): List<VodEpisode> {
        if (!s.startsWith("#h")) return emptyList()
        var c = s.drop(2).replace("//_//", "")
        listOf("JCQjISFAIyQlXiYqKClfKys=", "QCMkJV4mKigpXw==", "Xl5eJSQj", "QCEjJCVe", "IyQlXiYq").forEach { c = c.replace(it, "") }
        val dec = runCatching { String(java.util.Base64.getDecoder().decode(c.replace("//_//", ""))) }.getOrNull() ?: return emptyList()
        return dec.split(",").mapIndexedNotNull { idx, part ->
            val q = part.substringAfter("[", "").substringBefore("]", "HD")
            val u = part.substringAfter("]").split(" or ").firstOrNull { it.startsWith("http") } ?: return@mapIndexedNotNull null
            VodEpisode("rz_$idx", "Поток $q", 1, idx + 1, streamUrl = u, quality = q)
        }
    }

    private fun extractRezkaStreams(item: VodItem, html: String): List<VodTranslation> {
        val base = Regex("""https?://[^/]+""").find(item.pageUrl)?.value ?: return emptyList()
        val id = Regex("""data-id="(\d+)"""").find(html)?.groupValues?.get(1)
            ?: Regex("""/(\d+)-""").find(item.pageUrl)?.groupValues?.get(1) ?: return emptyList()
        val trs = Jsoup.parse(html).select("li.b-translator__item[data-translator_id]").map {
            it.attr("data-translator_id") to it.text().trim()
        }.ifEmpty { listOf("238" to "Озвучка", "56" to "Дубляж") }
        return trs.take(4).mapNotNull { (tid, tname) ->
            val res = NetClient.postForm("$base/ajax/get_cdn_series/?t=${System.currentTimeMillis()}",
                mapOf("id" to id, "translator_id" to tid, "action" to "get_movie"),
                mapOf("Referer" to item.pageUrl, "X-Requested-With" to "XMLHttpRequest")) ?: return@mapNotNull null
            val urlStr = runCatching { json.parseToJsonElement(res).jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
            val eps = decodeRezka(urlStr)
            if (eps.isNotEmpty()) VodTranslation(tname, eps) else null
        }
    }

    private fun extractIframeStreams(iframeUrl: String, ref: String): List<VodEpisode> {
        val h = NetClient.getText(iframeUrl, mapOf("Referer" to ref)) ?: return listOf(VodEpisode("emb", "Плеер (WebView)", 1, 1, embedUrl = iframeUrl))
        val found = streamRe.findAll(h).map { it.value.replace("\\/", "/") }.distinct().take(6).toList()
        return if (found.isNotEmpty()) found.mapIndexed { i, u -> VodEpisode("st_$i", "Видео ${i + 1}", 1, i + 1, streamUrl = u) }
        else listOf(VodEpisode("emb", "Плеер (WebView)", 1, 1, embedUrl = iframeUrl))
    }

    private fun parseHtmlDetails(item: VodItem): VodDetails {
        val html = NetClient.getText(item.pageUrl) ?: return VodDetails(item, "Проверьте зеркало в Настройках.")
        val doc = Jsoup.parse(html, item.pageUrl)
        val desc = doc.selectFirst("div.b-post__description_text, div.full-text, div.description, p.desc")?.text()?.trim()
            ?: doc.select("meta[name=description]").attr("content")
        val rezka = if (item.serviceId == "hdrezka") extractRezkaStreams(item, html) else emptyList()
        if (rezka.isNotEmpty()) return VodDetails(item, desc, rezka)
        val direct = streamRe.findAll(html).map { it.value.replace("\\/", "/") }.distinct().take(6).toList()
        val iframes = doc.select("iframe[src], iframe[data-src], [data-frame]").mapNotNull {
            val s = it.absUrl("src").ifBlank { it.absUrl("data-src") }.ifBlank { it.attr("data-frame") }
            val fixed = if (s.startsWith("//")) "https:$s" else s
            if (fixed.startsWith("http") && !fixed.contains("google") && !fixed.contains("youtube.com/embed")) fixed else null
        }.distinct().take(4)
        val eps = direct.mapIndexed { i, u -> VodEpisode("d_$i", "Поток ${i + 1}", 1, i + 1, streamUrl = u) } +
            iframes.flatMap { extractIframeStreams(it, item.pageUrl) }
        val trs = if (eps.isNotEmpty()) listOf(VodTranslation(item.serviceId.uppercase(), eps))
        else listOf(VodTranslation("Источник (WebView)", listOf(VodEpisode("web", "Открыть плеер на сайте", 1, 1, embedUrl = item.pageUrl))))
        return VodDetails(item, desc, trs)
    }

    suspend fun loadCatalog(service: VodService, catId: String) = withContext(Dispatchers.IO) {
        when (service.id) {
            "anilibria" -> loadAnilibria(service.baseUrl, null)
            "kodik" -> loadShikimori(service.baseUrl, null)
            else -> parseHtmlCatalog(service, categoryPath(service, catId))
        }
    }

    suspend fun search(service: VodService, query: String) = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query, "UTF-8")
        when (service.id) {
            "anilibria" -> loadAnilibria(service.baseUrl, query)
            "kodik" -> loadShikimori(service.baseUrl, query)
            "hdrezka" -> parseHtmlCatalog(service, "${service.baseUrl.trimEnd('/')}/search/?do=search&subaction=search&q=$q")
            else -> parseHtmlCatalog(service, "${service.baseUrl.trimEnd('/')}/index.php?do=search&subaction=search&story=$q")
        }
    }

    suspend fun loadDetails(item: VodItem): VodDetails = withContext(Dispatchers.IO) {
        if (item.serviceId == "anilibria") loadAnilibriaDetails(item) ?: VodDetails(item)
        else if (item.serviceId == "kodik") {
            val found = loadAnilibria("https://api.anilibria.tv", item.title).firstOrNull()
            found?.let { loadAnilibriaDetails(it) } ?: parseHtmlDetails(item)
        } else parseHtmlDetails(item)
    }
}
