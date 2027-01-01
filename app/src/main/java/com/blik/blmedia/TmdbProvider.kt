package com.blik.blmedia

import kotlinx.serialization.json.*
import java.net.URLEncoder

object TmdbProvider {
    private val json = VodProviders.json
    private val genres = mapOf(28 to "Боевик", 12 to "Приключения", 16 to "Мультфильм", 35 to "Комедия",
        80 to "Криминал", 99 to "Документальный", 18 to "Драма", 10751 to "Семейный", 14 to "Фэнтези",
        36 to "История", 27 to "Ужасы", 10402 to "Музыка", 9648 to "Детектив", 10749 to "Мелодрама",
        878 to "Фантастика", 53 to "Триллер", 10752 to "Военный", 37 to "Вестерн", 10759 to "Экшен", 10765 to "Фэнтези")

    private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray

    private fun apiGet(path: String, key: String): JsonObject? {
        if (key.isBlank()) return null
        val sep = if (path.contains("?")) "&" else "?"
        val hdrs = if (key.length > 60) mapOf("Authorization" to "Bearer $key") else emptyMap()
        val txt = listOf("https://api.themoviedb.org/3", "https://api.tmdb.org/3").firstNotNullOfOrNull { b -> NetClient.getText(if (key.length > 60) "$b$path" else "$b$path${sep}api_key=$key", hdrs) } ?: return null
        return runCatching { json.parseToJsonElement(txt).obj() }.getOrNull()
    }

    fun catalog(key: String, catId: String, query: String? = null, page: Int = 1): List<VodItem> {
        val path = if (!query.isNullOrBlank()) "/search/multi?language=ru-RU&query=${URLEncoder.encode(query, "UTF-8")}"
        else when (catId) {
            "films" -> "/movie/popular?language=ru-RU"; "series" -> "/tv/popular?language=ru-RU"
            "cartoons" -> "/discover/movie?with_genres=16&language=ru-RU"
            "anime" -> "/discover/tv?with_genres=16&with_original_language=ja&language=ru-RU"
            "doramy" -> "/discover/tv?with_original_language=ko&language=ru-RU"
            else -> "/trending/all/week?language=ru-RU"
        } + "&page=$page"
        val arr = apiGet(path, key)?.get("results").arr() ?: return emptyList()
        return arr.mapNotNull { it.obj() }.mapNotNull { o ->
            val id = o["id"].str().ifBlank { return@mapNotNull null }
            val title = o["title"].str().ifBlank { o["name"].str() }.ifBlank { return@mapNotNull null }
            val orig = o["original_title"].str().ifBlank { o["original_name"].str() }
            val mt = o["media_type"].str().ifBlank { if (catId in listOf("series", "anime", "doramy")) "tv" else "movie" }
            if (mt == "person") return@mapNotNull null
            val p = o["poster_path"].str().let { if (it.startsWith("/")) "https://image.tmdb.org/t/p/w500$it" else "" }
            val yr = o["release_date"].str().ifBlank { o["first_air_date"].str() }.take(4)
            val gs = o["genre_ids"].arr()?.mapNotNull { genres[it.str().toIntOrNull()] }?.take(3)?.joinToString(", ").orEmpty()
            val ctry = when (o["original_language"].str()) { "ko" -> "Корея"; "ja" -> "Япония"; "ru" -> "Россия"; "uk" -> "Украина"; else -> "Мир" }
            VodItem("tmdb", id, title, orig, p, yr, ctry, gs.ifBlank { if (mt == "tv") "Сериал" else "Фильм" }, "HD", mt, "tmdb:$mt:$id")
        }
    }

    suspend fun details(key: String, item: VodItem): VodDetails {
        val ps = item.pageUrl.split(":"); val mt = ps.getOrNull(1) ?: "movie"; val id = ps.getOrNull(2) ?: item.id
        val o = apiGet("/$mt/$id?language=ru-RU&append_to_response=external_ids", key)
        val desc = o?.get("overview").str()
        val imdb = o?.get("external_ids").obj()?.get("imdb_id").str()
        val ctry = o?.get("production_countries").arr()?.mapNotNull { it.obj()?.get("name").str() }?.joinToString(", ").orEmpty()
        val gen = o?.get("genres").arr()?.mapNotNull { it.obj()?.get("name").str() }?.joinToString(", ").orEmpty()
        val uk = apiGet("/$mt/$id?language=uk-UA", key)?.get("title").str().ifBlank { apiGet("/$mt/$id?language=uk-UA", key)?.get("name").str() }
        val upd = item.copy(country = ctry.ifBlank { item.country }, genre = gen.ifBlank { item.genre })
        val ukItem = if (uk.isNotBlank()) upd.copy(title = uk) else upd
        val cross = VodProviders.crossForTmdb(upd).ifEmpty { VodProviders.crossForTmdb(ukItem) }
        return VodDetails(upd, desc, cross.distinctBy { it.name })
    }
}
