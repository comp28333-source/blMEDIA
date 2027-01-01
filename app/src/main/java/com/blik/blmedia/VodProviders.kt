package com.blik.blmedia

import kotlinx.coroutines.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import java.net.URLEncoder

object VodProviders {
    private var appCtx: android.content.Context? = null
    var tmdbEnabled = true
    var tmdbKey = "6929bf92b3a82a595007cff227dd8d7e"
    fun init(ctx: android.content.Context) { appCtx = ctx.applicationContext }
    private suspend fun fetchSmart(url: String): String? {
        val ck = WebExtractor.getCookie(url); val h = NetClient.getText(url, if (ck.isNotBlank()) mapOf("Cookie" to ck) else emptyMap())
        if (!h.isNullOrBlank() && h.length > 1500 && !h.contains("Just a moment", true) && !h.contains("within.website") && !h.contains("не бот")) return h
        return appCtx?.let { WebExtractor.fetchHtml(it, url) } ?: h
    }
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val yearRe = Regex("""\b(19\d{2}|20[0-3]\d)\b""")

    val defaultServices = listOf(
        VodService("tmdb", "TMDB", "https://api.themoviedb.org/3", "RU/UA", true, true, 0, "Каталог themoviedb.org (API Key)"),
        VodService("filmix", "FILMIX", "https://filmix.my", "RU", true, true, 2, "Каталог Filmix + Alloha"),
        VodService("eneyida", "ENEYIDA(UA)", "https://eneyida.tv", "UA", true, true, 3, "Фільми, серіали, мультфільми, аніме"),
        VodService("uakino", "UAKINO(UA)", "https://uakino.me", "UA", true, true, 4, "Фільми українською"),
        VodService("anilibria", "ANILIBRIA", "https://aniliberty.top", "RU", true, true, 5, "Аниме (AniLiberty)"),
        VodService("animelib", "ANIMELIB", "https://api.cdnlibs.org", "RU", true, true, 6, "Аниме каталог с русской озвучкой"),
        VodService("animaunt", "ANIMAUNT", "https://animaunt.org", "RU", true, true, 7, "Аниме и дорамы на русском"),
        VodService("kodik", "KODIK (Аниме/Дорамы)", "https://shikimori.one", "RU", true, false, 6, "Аниме и онгоинги"),
        VodService("hdrezka", "HDREZKA", "https://hdrezka.ag", "RU/UA", true, true, 7, "Фильмы, сериалы, аниме, дорамы"),
        VodService("seasonvar", "SEASONVAR", "http://seasonvar.ru", "RU", true, true, 8, "Сериалы онлайн")
    )

    fun categoriesFor(serviceId: String): List<VodCategory> = when (serviceId) {
        "anilibria", "seasonvar", "animelib", "animaunt" -> listOf(VodCategory("all", "Полный список", "", 0xFF546E7A))
        "uakino" -> listOf(VodCategory("films", "Фильмы", "films", 0xFF0D5AA7))
        "kodik" -> listOf(
            VodCategory("all", "Популярное", "", 0xFF546E7A),
            VodCategory("films", "Фильмы", "movie", 0xFF0D5AA7),
            VodCategory("series", "Сериалы (TV)", "tv", 0xFF5E35B1),
            VodCategory("anime", "Онгоинги", "ongoing", 0xFFD81B60)
        )
        "tmdb" -> listOf(VodCategory("all", "Популярное", "", 0xFF546E7A), VodCategory("films", "Фильмы", "films", 0xFF0D5AA7), VodCategory("series", "Сериалы", "series", 0xFF5E35B1), VodCategory("cartoons", "Мультфильмы", "cartoons", 0xFF00897B), VodCategory("anime", "Аниме", "anime", 0xFFD81B60), VodCategory("doramy", "Дорамы", "doramy", 0xFF8E24AA))
        "alloha" -> listOf(
            VodCategory("films", "Фильмы", "movie", 0xFF0D5AA7),
            VodCategory("series", "Сериалы", "serial", 0xFF5E35B1),
            VodCategory("anime", "Аниме", "anime", 0xFFD81B60)
        )
        else -> listOf(
            VodCategory("all", "Полный список", "", 0xFF546E7A),
            VodCategory("films", "Фильмы", "films", 0xFF0D5AA7),
            VodCategory("series", "Сериалы", "series", 0xFF5E35B1),
            VodCategory("cartoons", "Мультфильмы", "cartoons", 0xFF00897B),
            VodCategory("anime", "Аниме", "anime", 0xFFD81B60)
        )
    }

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
            "filmix" -> when (catId) { "films" -> "$b/films/"; "series" -> "$b/seria/"; "cartoons" -> "$b/mults/"; "anime" -> "$b/anime/"; "4k" -> "$b/4k/"; else -> b }
            "doramy" -> if (catId == "all") b else "$b/country/"
            else -> when (catId) {
                "films" -> "$b/films/"; "series" -> "$b/series/"; "cartoons" -> "$b/multfilmy/"
                "anime" -> "$b/anime/"; "doramy" -> "$b/doramy/"; else -> b
            }
        }
    }



    private fun loadAnimelib(query: String?, page: Int = 1): List<VodItem> = runCatching {
        val hdr = mapOf("Referer" to "https://animelib.org/", "Origin" to "https://animelib.org", "Site-Id" to "5")
        val q = if (query.isNullOrBlank()) "https://api.cdnlibs.org/api/anime?site_id[]=5&page=$page"
        else "https://api.cdnlibs.org/api/anime?site_id[]=5&q=${URLEncoder.encode(query, "UTF-8")}&page=$page"
        val txt = NetClient.getText(q, hdr) ?: return@runCatching emptyList()
        val arr = (json.parseToJsonElement(txt) as? JsonObject)?.get("data") as? JsonArray ?: return@runCatching emptyList()
        arr.mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val t = o["rus_name"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val en = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val p = (o["cover"] as? JsonObject)?.get("default")?.jsonPrimitive?.contentOrNull.orEmpty()
            val yr = o["releaseDate"]?.jsonPrimitive?.contentOrNull?.take(4).orEmpty()
            val slug = o["slug_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            VodItem("animelib", id, t, en, p, yr, "Япония", "Аниме", "HD", "Аниме", "animelib:$id:$slug")
        }
    }.getOrDefault(emptyList())

    private suspend fun loadAnimaunt(base: String, query: String?, page: Int = 1): List<VodItem> {
        val u = if (!query.isNullOrBlank()) "$base/index.php?do=search&subaction=search&story=${URLEncoder.encode(query, "UTF-8")}"
        else if (page > 1) "$base/anime/page/$page/" else "$base/anime/"
        val html = fetchSmart(u) ?: return emptyList()
        val doc = Jsoup.parse(html, base)
        return doc.select("a[href]").filter { Regex("""/\d+-[^/]+\.html$""").containsMatchIn(it.attr("href")) }
            .distinctBy { it.attr("href") }.take(30).mapIndexedNotNull { idx, a ->
                val href = a.absUrl("href")
                val box = a.parent()?.parent() ?: a.parent() ?: a
                val img = a.selectFirst("img") ?: box.selectFirst("img")
                val poster = img?.absUrl("data-src")?.ifBlank { img.absUrl("src") }.orEmpty()
                if (poster.isBlank()) return@mapIndexedNotNull null
                val rawT = img?.attr("alt")?.ifBlank { null } ?: a.attr("title").ifBlank { null } ?: box.selectFirst(".th-title,.film-title,.short-title,h2,h3,a[title]")?.text() ?: a.text()
                val title = rawT.replace(Regex("""^Смотреть онлайн\s+""", RegexOption.IGNORE_CASE), "").trim()
                if (title.length < 2 || title in listOf("Подробнее", "Читать") || title.contains("просмотр", true)) return@mapIndexedNotNull null
                VodItem("animaunt", "am_${page}_$idx", title, "", poster, "", "Япония / Корея", "Аниме / Дорама", "HD", "Аниме", href)
            }
    }

    private fun loadSeasonvar(base: String, query: String?, page: Int = 1): List<VodItem> = runCatching {
        if (!query.isNullOrBlank()) {
            val txt = NetClient.getText("$base/autocomplete.php?query=${URLEncoder.encode(query, "UTF-8")}") ?: return@runCatching emptyList()
            val obj = json.parseToJsonElement(txt) as? JsonObject ?: return@runCatching emptyList()
            val sugs = obj["suggestions"] as? JsonArray ?: return@runCatching emptyList()
            val datas = obj["data"] as? JsonArray ?: return@runCatching emptyList()
            return@runCatching sugs.indices.mapNotNull { i ->
                val t = (sugs[i] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val d = (datas.getOrNull(i) as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val sid = Regex("""serial-(\d+)""").find(d)?.groupValues?.get(1).orEmpty()
                VodItem("seasonvar", sid.ifBlank { "sv_$i" }, t, "", "https://cdn.svstat.net/oblojka/$sid.jpg", "", "Мир", "Сериал", "HD", "Сериал", "$base/${d.trimStart('/')}")
            }
        }
        val html = NetClient.getText(if (page > 1) "$base/?page=$page" else "$base/") ?: return@runCatching emptyList()
        val doc = Jsoup.parse(html, base)
        doc.select("a[href^=/serial-]").distinctBy { it.attr("href") }.take(32).mapIndexedNotNull { idx, a ->
            val href = a.absUrl("href"); val sid = Regex("""serial-(\d+)""").find(href)?.groupValues?.get(1) ?: return@mapIndexedNotNull null
            val t = (a.selectFirst(".news-w, .pgs-sinfo-t, .film-name")?.text()?.trim()?.ifBlank { null } ?: a.parent()?.selectFirst(".news-w, .pgs-sinfo-t, a")?.text()?.trim()?.ifBlank { null } ?: a.ownText().trim().ifBlank { a.text().trim() }).trimStart('/', ' ')
            if (t.length < 2 || Regex("""^\d+\s*(серия|сезон).*""", RegexOption.IGNORE_CASE).matches(t)) return@mapIndexedNotNull null
            VodItem("seasonvar", sid, t, "", "https://cdn.svstat.net/oblojka/$sid.jpg", "", "Мир", "Сериал", "HD", "Сериал", href)
        }
    }.getOrDefault(emptyList())

    private fun loadAnilibria(base: String, query: String?, page: Int = 1): List<VodItem> = runCatching {
        val url = if (query.isNullOrBlank()) "$base/api/v1/anime/catalog/releases?limit=28&page=$page"
        else "$base/api/v1/app/search/releases?query=${URLEncoder.encode(query, "UTF-8")}"
        val txt = NetClient.getText(url) ?: return@runCatching emptyList()
        val arr = json.parseToJsonElement(txt).let { (it as? JsonArray) ?: (it as? JsonObject)?.get("data")?.jsonArray } ?: return@runCatching emptyList()
        arr.mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val nObj = o["name"] as? JsonObject
            val title = nObj?.get("main")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val en = nObj["english"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val pSrc = (o["poster"] as? JsonObject)?.get("src")?.jsonPrimitive?.contentOrNull.orEmpty()
            val poster = if (pSrc.startsWith("http")) pSrc else "$base$pSrc"
            val yr = o["year"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val gen = (o["genres"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull }?.joinToString(", ").orEmpty()
            VodItem("anilibria", id, title, en, poster, yr, "Япония", gen.ifBlank { "Аниме" }, "HD", "Аниме", "$base/api/v1/anime/releases/$id")
        }
    }.getOrDefault(emptyList())

    private fun loadShikimori(base: String, query: String?, catId: String = "all", page: Int = 1): List<VodItem> {
        val flt = when (catId) { "films" -> "&kind=movie"; "series" -> "&kind=tv"; "anime" -> "&status=ongoing"; else -> "" }
        val q = if (query.isNullOrBlank()) "$base/api/animes?limit=30&page=$page&order=popularity$flt"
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

    private fun loadAnilibriaDetails(item: VodItem): VodDetails? = runCatching {
        val txt = NetClient.getText(item.pageUrl) ?: return@runCatching null
        val o = json.parseToJsonElement(txt) as? JsonObject ?: return@runCatching null
        val desc = o["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val eps = (o["episodes"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { eo ->
            val num = eo["ordinal"]?.jsonPrimitive?.intOrNull ?: 1
            val qMap = linkedMapOf<String, String>()
            eo["hls_480"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }?.let { qMap["480p"] = it }
            eo["hls_720"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }?.let { qMap["720p"] = it }
            eo["hls_1080"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }?.let { qMap["1080p"] = it }
            val defU = qMap["480p"] ?: qMap.values.firstOrNull() ?: return@mapNotNull null
            VodEpisode("ep_$num", "Серия $num", 1, num, streamUrl = defU, qualities = qMap)
        }?.sortedBy { it.episode } ?: emptyList()
        VodDetails(item, desc, listOf(VodTranslation("AniLiberty", eps)))
    }.getOrNull()

    private val imgExtRe = Regex("""\.(?:jpg|jpeg|png|webp|gif)(?:\?.*)?$""", RegexOption.IGNORE_CASE)
    private val streamRe = Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""")

    private suspend fun parseHtmlCatalog(service: VodService, url: String): List<VodItem> {
        val html = fetchSmart(url) ?: return emptyList()
        val doc = Jsoup.parse(html, service.baseUrl)
        val cards = doc.select("div.b-content__inline_item, article.short, article.shortstory, div.movie-item, div.short-item, div.post-item")
        return cards.take(36).mapIndexedNotNull { idx, el ->
            val link = el.selectFirst("div.b-content__inline_item-link a, div.name a, .name a, h2 a, h3 a, .title a, .movie-title a, a[href$=.html]")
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

    private fun rezkaMirrors(base: String) = listOf(base, "https://hdrezka.ag", "https://hdrezka.me", "https://rezka.ag", "https://hdrezka.tv").distinct()
    private fun filmixMirrors(base: String) = listOf(base, "https://filmix.my", "https://filmix.ac", "https://filmix.fm").distinct()

    private suspend fun fetchWithMirrors(url: String, mirrors: List<String>): Pair<String, String>? {
        val path = Regex("""^https?://[^/]+""").replace(url, "")
        for (m in mirrors) {
            val u = m.trimEnd('/') + path
            val h = fetchSmart(u)
            if (!h.isNullOrBlank() && h.length > 1500 && !h.contains("Just a moment", true)) return u to h
        }
        return null
    }

    private suspend fun extractFilmixStreams(item: VodItem): List<VodTranslation> {
        val id = Regex("""/(\d+)-""").find(item.pageUrl)?.groupValues?.get(1) ?: return emptyList()
        for (m in filmixMirrors(Regex("""https?://[^/]+""").find(item.pageUrl)?.value ?: "https://filmix.my")) {
            val res = NetClient.postForm("${m.trimEnd('/')}/api/movies/player_data",
                mapOf("post_id" to id, "showfull" to "true"),
                mapOf("Referer" to item.pageUrl, "X-Requested-With" to "XMLHttpRequest")) ?: continue
            val urls = streamRe.findAll(res).map { it.value.replace("\\/", "/") }.distinct().take(6).toList()
            if (urls.isNotEmpty()) return listOf(VodTranslation("Filmix HD", urls.mapIndexed { i, u -> VodEpisode("fx_$i", "Поток ${i + 1}", 1, i + 1, streamUrl = u) }))
        }
        val sniffed = appCtx?.let { WebExtractor.sniffStream(it, item.pageUrl) }
        if (!sniffed.isNullOrBlank()) return listOf(VodTranslation("Filmix", listOf(VodEpisode("fx_wv", "Видео", 1, 1, streamUrl = sniffed))))
        return emptyList()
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

    private suspend fun extractRezkaStreams(item: VodItem, html: String, pageUrl: String): List<VodTranslation> = coroutineScope {
        val base = Regex("""https?://[^/]+""").find(pageUrl)?.value ?: return@coroutineScope emptyList()
        val doc = Jsoup.parse(html)
        val id = Regex("""data-id="(\d+)"""").find(html)?.groupValues?.get(1) ?: Regex("""/(\d+)-""").find(pageUrl)?.groupValues?.get(1) ?: return@coroutineScope emptyList()
        val trs = doc.select("li.b-translator__item[data-translator_id]").map { it.attr("data-translator_id") to it.text().trim() }.ifEmpty { listOf("238" to "Озвучка") }
        val epEls = doc.select("li.b-simple_episode__item[data-season_id][data-episode_id]")
        trs.take(3).mapNotNull { (tid, tname) ->
            if (epEls.isNotEmpty()) {
                val eps = epEls.take(12).map { el ->
                    val sNum = el.attr("data-season_id").toIntOrNull() ?: 1
                    val eNum = el.attr("data-episode_id").toIntOrNull() ?: 1
                    async {
                        val body = "id=$id&translator_id=$tid&season=$sNum&episode=$eNum&action=get_stream"
                        val uAj = "$base/ajax/get_cdn_series/?t=${System.currentTimeMillis()}"
                        val r = NetClient.postForm(uAj, mapOf("id" to id, "translator_id" to tid, "season" to "$sNum", "episode" to "$eNum", "action" to "get_stream"), buildMap { put("Referer", pageUrl); put("X-Requested-With", "XMLHttpRequest"); val ck = WebExtractor.getCookie(pageUrl); if (ck.isNotBlank()) put("Cookie", ck) })?.takeIf { it.contains("url") } ?: appCtx?.let { WebExtractor.postInWebView(it, pageUrl, uAj, body) }
                        val u = r?.let { runCatching { json.parseToJsonElement(it).jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull() }.orEmpty()
                        decodeRezka(u).let { qs -> qs.lastOrNull()?.copy(id = "s${sNum}e${eNum}", title = "Сезон $sNum • Серия $eNum", season = sNum, episode = eNum, qualities = qs.associate { it.quality to it.streamUrl }) }
                    }
                }.awaitAll().filterNotNull()
                if (eps.isNotEmpty()) VodTranslation(tname, eps) else null
            } else {
                val body = "id=$id&translator_id=$tid&action=get_movie"
                val uAj = "$base/ajax/get_cdn_series/?t=${System.currentTimeMillis()}"
                val r = NetClient.postForm(uAj, mapOf("id" to id, "translator_id" to tid, "action" to "get_movie"), buildMap { put("Referer", pageUrl); put("X-Requested-With", "XMLHttpRequest"); val ck = WebExtractor.getCookie(pageUrl); if (ck.isNotBlank()) put("Cookie", ck) })?.takeIf { it.contains("url") } ?: appCtx?.let { WebExtractor.postInWebView(it, pageUrl, uAj, body) } ?: return@mapNotNull null
                val u = runCatching { json.parseToJsonElement(r).jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
                val eps = decodeRezka(u); if (eps.isNotEmpty()) VodTranslation(tname, eps) else null
            }
        }
    }

    fun parseHlsPublic(u: String) = parseHlsQualities(u)
    private fun parseHlsQualities(masterUrl: String): Map<String, String> {
        if (!masterUrl.contains(".m3u8", true)) return emptyMap()
        val txt = NetClient.getText(masterUrl) ?: return emptyMap()
        if (!txt.contains("#EXT-X-STREAM-INF")) return emptyMap()
        val res = linkedMapOf<String, String>()
        val lines = txt.lines()
        for (i in lines.indices) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
                val h = Regex("""RESOLUTION=\d+x(\d+)""").find(lines[i])?.groupValues?.get(1) ?: continue
                val sub = lines.getOrNull(i + 1)?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("#") } ?: continue
                val u = runCatching { java.net.URI(masterUrl).resolve(sub).toString() }.getOrNull() ?: continue
                res["${h}p"] = u
            }
        }
        return res
    }

    private suspend fun extractIframeStreams(iframeUrl: String, ref: String): List<VodEpisode> {
        val h = NetClient.getText(iframeUrl, mapOf("Referer" to ref)) ?: return listOf(VodEpisode("emb", "Плеер (WebView)", 1, 1, embedUrl = iframeUrl))
        val found = streamRe.findAll(h).map { it.value.replace("\\/", "/") }.distinct().take(6).toList()
        return if (found.isNotEmpty()) found.mapIndexed { i, u -> val qm = parseHlsQualities(u); VodEpisode("st_$i", "Видео ${i + 1}", 1, i + 1, streamUrl = qm["480p"] ?: u, qualities = qm) }
        else { val sn = appCtx?.let { WebExtractor.sniffStream(it, iframeUrl) }; if (!sn.isNullOrBlank()) listOf(VodEpisode("sn", "Видео (ExoPlayer)", 1, 1, streamUrl = sn)) else listOf(VodEpisode("emb", "Плеер (WebView)", 1, 1, embedUrl = iframeUrl)) }
    }


    private fun decodeSvFile(f: String): String {
        val clean = f.replace("\\/", "/")
        if (!clean.startsWith("#2")) return if (clean.startsWith("//")) "https:$clean" else clean
        val b64 = clean.drop(2).replace(Regex("""//b2xvbG8=[^A-Za-z0-9+/=]*|//b2xvbG8=[A-Za-z0-9]{0,3}"""), "")
        val dec = runCatching { String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT)) }.getOrNull() ?: return ""
        return if (dec.startsWith("//")) "https:$dec" else dec
    }

    private fun extractSeasonvar(item: VodItem, html: String): VodDetails? = runCatching {
        val plPath = Regex("""/playls2/[^'"]+""").find(html)?.value ?: return@runCatching null
        val txt = NetClient.getText("http://seasonvar.ru$plPath", mapOf("Referer" to item.pageUrl)) ?: return@runCatching null
        val arr = json.parseToJsonElement(txt) as? JsonArray ?: return@runCatching null
        val flat = arr.flatMap { el ->
            val o = el as? JsonObject ?: return@flatMap emptyList()
            val sub = o["playlist"] as? JsonArray
            if (sub != null) sub.mapNotNull { it as? JsonObject } else listOf(o)
        }
        val eps = flat.mapIndexedNotNull { idx, o ->
            val raw = o["file"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
            val url = decodeSvFile(raw).takeIf { it.startsWith("http") } ?: return@mapIndexedNotNull null
            val t = o["title"]?.jsonPrimitive?.contentOrNull?.replace(Regex("<[^>]+>"), "")?.trim()?.ifBlank { null } ?: "Серия ${idx + 1}"
            VodEpisode("sv_$idx", t, 1, idx + 1, streamUrl = url)
        }
        if (eps.isEmpty()) null else VodDetails(item, "", listOf(VodTranslation("Seasonvar", eps)))
    }.getOrNull()
    private suspend fun parseHtmlDetails(item: VodItem, allowCross: Boolean = true): VodDetails {
        if (item.serviceId == "filmix") {
            val fx = extractFilmixStreams(item)
            if (fx.isNotEmpty()) return VodDetails(item, "", fx)
        }
        val fetched = if (item.serviceId == "hdrezka") fetchWithMirrors(item.pageUrl, rezkaMirrors(item.baseUrlOrDef())) else fetchSmart(item.pageUrl)?.let { item.pageUrl to it }
        if (fetched != null) {
            val (pUrl, html) = fetched; val doc = Jsoup.parse(html, pUrl)
            val desc = doc.selectFirst("div.b-post__description_text, div.full-text, div.description, p.desc")?.text()?.trim().orEmpty()
            if (item.serviceId == "seasonvar") { val sv = extractSeasonvar(item, html); if (sv != null) return sv
                appCtx?.let { WebExtractor.sniffStream(it, pUrl) }?.let { return VodDetails(item, desc, listOf(VodTranslation("Seasonvar", listOf(VodEpisode("svw", "Смотреть", 1, 1, streamUrl = it))))) } }
            if (item.serviceId == "seasonvar") { val sv = extractSeasonvar(item, html); if (sv != null) return sv
                appCtx?.let { WebExtractor.sniffStream(it, pUrl) }?.let { return VodDetails(item, desc, listOf(VodTranslation("Seasonvar", listOf(VodEpisode("svw", "Смотреть", 1, 1, streamUrl = it))))) } }
            val rz = if (item.serviceId == "hdrezka") extractRezkaStreams(item, html, pUrl) else emptyList()
            if (rz.isNotEmpty()) return VodDetails(item, desc, rz)
                        if (item.serviceId == "uakino") {
                val nid = Regex("""data-news_id="(\d+)"""").find(html)?.groupValues?.get(1) ?: Regex("""/(\d+)-""").find(pUrl)?.groupValues?.get(1)
                val base = Regex("""^https?://[^/]+""").find(pUrl)?.value ?: "https://uakino.me"
                val ajax = nid?.let { fetchSmart("$base/engine/ajax/playlists.php?news_id=$it&xfield=playlist") }.orEmpty()
                val plUrls = Regex("""data-file="([^"]+)"""").findAll(ajax).map { it.groupValues[1].let { u -> if (u.startsWith("//")) "https:$u" else u } }.distinct().take(6).toList()
                val uaEps = plUrls.flatMap { extractIframeStreams(it, pUrl) }.ifEmpty { appCtx?.let { WebExtractor.sniffStream(it, pUrl) }?.let { listOf(VodEpisode("ua_sn", "Смотреть (UA)", 1, 1, streamUrl = it)) } ?: emptyList() }
                if (uaEps.isNotEmpty()) return VodDetails(item, desc, listOf(VodTranslation("UAKino (UA)", uaEps)))
            }
            val direct = streamRe.findAll(html).map { it.value.replace("\\/", "/") }.distinct().take(6).toList()
            val iframes = doc.select("iframe[src], iframe[data-src], [data-frame]").mapNotNull {
                val s = it.absUrl("src").ifBlank { it.absUrl("data-src") }.ifBlank { it.attr("data-frame") }
                val f = if (s.startsWith("//")) "https:$s" else s
                if (f.startsWith("http") && !f.contains("google") && !f.contains("youtube.com/embed")) f else null
            }.distinct().take(4)
            val eps = direct.mapIndexed { i, u -> val qm = parseHlsQualities(u); VodEpisode("d_$i", "Поток ${i + 1}", 1, i + 1, streamUrl = qm["480p"] ?: u, qualities = qm) } + iframes.flatMap { extractIframeStreams(it, pUrl) }
            if (eps.isNotEmpty()) return VodDetails(item, desc, listOf(VodTranslation(item.serviceId.uppercase(), eps)))
        }
        if (allowCross && item.mediaType != "Аниме" && item.serviceId !in listOf("kodik", "animelib", "anilibria", "animaunt")) {
            for (srv in defaultServices.filter { it.id in listOf("eneyida", "uakino", "seasonvar") && it.id != item.serviceId }) {
                val nrm = item.title.lowercase().trim()
                val hit = search(srv, item.title).firstOrNull { it.title.lowercase().contains(nrm) || nrm.contains(it.title.lowercase()) } ?: continue
                val d = if (srv.id == "anilibria") loadAnilibriaDetails(hit) else parseHtmlDetails(hit, allowCross = false)
                if (d != null && d.translations.any { it.episodes.any { e -> e.streamUrl.isNotBlank() } }) return d.copy(item = item)
            }
        }
        val kb = if (allowCross) Balancers.allohaPlayers("", Balancers.findImdbId(item.origTitle.ifBlank { item.title }), item.title) else emptyList()
        return VodDetails(item, if (kb.isEmpty()) "Источник недоступен." else "", kb)
    }

    private fun VodItem.baseUrlOrDef() = Regex("""^https?://[^/]+""").find(pageUrl)?.value ?: "https://hdrezka.ag"

    suspend fun loadCatalog(service: VodService, catId: String, page: Int = 1) = withContext(Dispatchers.IO) {
        when (service.id) {
            "tmdb" -> if (tmdbEnabled) TmdbProvider.catalog(tmdbKey, catId, page = page) else emptyList()
            "animelib" -> loadAnimelib(null, page)
            "animaunt" -> loadAnimaunt(service.baseUrl, null, page)
            "alloha" -> Balancers.allohaCatalog(catId)
            "seasonvar" -> loadSeasonvar(service.baseUrl, null, page)
            "filmix" -> Balancers.filmixCatalog(catId).ifEmpty { parseHtmlCatalog(service, categoryPath(service, catId)) }
            "anilibria" -> loadAnilibria(service.baseUrl, null, page)
            "kodik" -> loadShikimori(service.baseUrl, null, catId, page)
            "hdrezka" -> {
                val path = categoryPath(service, catId)
                fetchWithMirrors(path, rezkaMirrors(service.baseUrl))?.let { parseHtmlCatalog(service.copy(baseUrl = it.first), path) } ?: parseHtmlCatalog(service, path)
            }
            else -> parseHtmlCatalog(service, categoryPath(service, catId).let { if (page > 1) "${it.trimEnd('/')}/page/$page/" else it })
        }
    }

    suspend fun search(service: VodService, query: String) = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query, "UTF-8")
        when (service.id) {
            "tmdb" -> if (tmdbEnabled) TmdbProvider.catalog(tmdbKey, "all", query) else emptyList()
            "alloha" -> Balancers.allohaCatalog("all", query)
            "seasonvar" -> loadSeasonvar(service.baseUrl, query)
            "filmix" -> Balancers.filmixCatalog("all", query).ifEmpty { parseHtmlCatalog(service, "${service.baseUrl.trimEnd('/')}/search/$q") }
            "animelib" -> loadAnimelib(query)
            "animaunt" -> loadAnimaunt(service.baseUrl, query)
            "anilibria" -> loadAnilibria(service.baseUrl, query)
            "kodik" -> loadShikimori(service.baseUrl, query)
            "filmix" -> parseHtmlCatalog(service, "${service.baseUrl.trimEnd('/')}/search/$q")
            "hdrezka" -> parseHtmlCatalog(service, "${service.baseUrl.trimEnd('/')}/search/?do=search&subaction=search&q=$q")
            else -> parseHtmlCatalog(service, "${service.baseUrl.trimEnd('/')}/index.php?do=search&subaction=search&story=$q")
        }
    }

    suspend fun crossForTmdb(item: VodItem): List<VodTranslation> = parseHtmlDetails(item, allowCross = true).translations
    suspend fun loadDetails(item: VodItem): VodDetails = withContext(Dispatchers.IO) {
        when {
            item.pageUrl.startsWith("tmdb:") -> TmdbProvider.details(tmdbKey, item)
            item.pageUrl.startsWith("alloha:") -> {
                val ps = item.pageUrl.split(":")
                VodDetails(item, "", Balancers.allohaPlayers(ps.getOrNull(1).orEmpty(), ps.getOrNull(2).orEmpty(), item.title))
            }
            item.pageUrl.startsWith("filmix_api:") -> {
                val d = Balancers.filmixDetails(item)
                val cross = parseHtmlDetails(item, allowCross = true)
                val merged = (d?.translations.orEmpty() + cross.translations).distinctBy { it.name }
                if (merged.isNotEmpty()) VodDetails(item, d?.description.orEmpty().ifBlank { cross.description }, merged)
                else {
                    val alt = item.pageUrl.split(":").getOrNull(3).orEmpty()
                    val u = "https://filmix.my/films/${item.id}-$alt.html"
                    val sn = if (alt.isNotBlank()) appCtx?.let { WebExtractor.sniffStream(it, u) } else null
                    if (!sn.isNullOrBlank()) VodDetails(item, d?.description.orEmpty(), listOf(VodTranslation("Filmix", listOf(VodEpisode("fxw", "Смотреть", 1, 1, streamUrl = sn)))))
                    else VodDetails(item, d?.description.orEmpty(), Balancers.allohaPlayers("", Balancers.findImdbId(item.origTitle.ifBlank { item.title }), item.title))
                }
            }
            item.pageUrl.startsWith("animelib:") -> loadAnilibria("https://aniliberty.top", item.title).firstOrNull()?.let { loadAnilibriaDetails(it) } ?: appCtx?.let { WebExtractor.sniffStream(it, "https://animelib.org/ru/anime/${item.pageUrl.split(":").getOrNull(2).orEmpty()}/watch") }?.let { VodDetails(item, "", listOf(VodTranslation("Animelib", listOf(VodEpisode("alw", "Смотреть", 1, 1, streamUrl = it))))) } ?: VodDetails(item, "Видео недоступно", emptyList())
            item.serviceId == "animaunt" -> { val sn = appCtx?.let { WebExtractor.sniffStream(it, item.pageUrl) }; if (!sn.isNullOrBlank()) VodDetails(item, "", listOf(VodTranslation("Animaunt", listOf(VodEpisode("am0", "Смотреть", 1, 1, streamUrl = sn))))) else { val sn = appCtx?.let { WebExtractor.sniffStream(it, item.pageUrl) }; if (!sn.isNullOrBlank()) VodDetails(item, "", listOf(VodTranslation("Animaunt", listOf(VodEpisode("am0", "Смотреть", 1, 1, streamUrl = sn))))) else VodDetails(item, "", listOf(VodTranslation("Animaunt (плеер)", listOf(VodEpisode("amw", "Открыть плеер", 1, 1, embedUrl = item.pageUrl))))) } }
            item.serviceId == "anilibria" -> loadAnilibriaDetails(item) ?: VodDetails(item)
            item.serviceId == "kodik" -> { val nrm = item.title.lowercase(); val hit = loadAnilibria("https://aniliberty.top", item.title).firstOrNull { it.title.lowercase().contains(nrm) || nrm.contains(it.title.lowercase()) }; hit?.let { loadAnilibriaDetails(it) } ?: VodDetails(item, "Аниме не найдено на AniLiberty. Попробуйте поиск в Animelib.", emptyList()) }
            else -> parseHtmlDetails(item)
        }
    }
}
