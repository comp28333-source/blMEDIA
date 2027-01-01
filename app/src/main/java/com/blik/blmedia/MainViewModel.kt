package com.blik.blmedia

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val db = BlMediaDb(app)
    private val json = VodProviders.json

    val services = MutableStateFlow(VodProviders.defaultServices)
    val playlists = MutableStateFlow<List<IptvPlaylist>>(emptyList())
    val selectedPlaylistId = MutableStateFlow(0L)
    val channels = MutableStateFlow<List<IptvChannel>>(emptyList())
    val vodFavorites = MutableStateFlow<List<VodItem>>(emptyList())
    val history = MutableStateFlow<List<WatchHistoryItem>>(emptyList())
    val defaultOrientation = MutableStateFlow(OrientationMode.LANDSCAPE)
    val appOrientation = MutableStateFlow(OrientationMode.AUTO)
    val defaultQuality = MutableStateFlow("480p")
    val tmdbEnabled = MutableStateFlow(true)
    val tmdbKey = MutableStateFlow("6929bf92b3a82a595007cff227dd8d7e")
    val filmixCode = MutableStateFlow("")
    val loadingMore = MutableStateFlow(false)
    private var pgNum = 1; private var pgSrv: VodService? = null; private var pgCat = "all"
    val serverUrl = MutableStateFlow("")
    val iptvGridMode = MutableStateFlow(true)
    val iptvCardSize = MutableStateFlow(0)
    val iptvByCategory = MutableStateFlow(true)
    val iptvTab = MutableStateFlow(2)
    val iptvSelectedCat = MutableStateFlow("")
    val lastChannelId = MutableStateFlow(0L)
    val activePlayer = MutableStateFlow<PlayerPlayRequest?>(null)
    val toastMsg = MutableStateFlow<String?>(null)
    val checkingChannels = MutableStateFlow(false)
    val checkProgress = MutableStateFlow("")
    private var checkJob: Job? = null
    fun stopCheck() { checkJob?.cancel(); checkingChannels.value = false; checkProgress.value = "" }
    val myPlaylistUrls = MutableStateFlow<Set<String>>(emptySet())
    val catalogRows = MutableStateFlow<Map<String, List<VodItem>>>(emptyMap())
    val catalogList = MutableStateFlow<List<VodItem>>(emptyList())
    val catalogLoading = MutableStateFlow(false)
    val detailsState = MutableStateFlow<VodDetails?>(null)
    val detailsLoading = MutableStateFlow(false)
    val searchResults = MutableStateFlow<List<VodItem>>(emptyList())

    init {
        VodProviders.init(app)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val saved = db.getSetting("vod_services")
                if (saved.isNotBlank() && db.getSetting("services_ver") == "5") {
                    val oldMap = json.decodeFromString<List<VodService>>(saved).associateBy { it.id }
                    services.value = VodProviders.defaultServices.map { def ->
                        oldMap[def.id]?.let { o -> def.copy(enabled = o.enabled, pinnedOnHome = o.pinnedOnHome) } ?: def
                    }
                } else {
                    db.setSetting("services_ver", "5")
                    db.setSetting("vod_services", json.encodeToString(VodProviders.defaultServices))
                }
            }
            val orient = db.getSetting("orientation", "LANDSCAPE")
            defaultQuality.value = db.getSetting("default_quality", "480p")
            tmdbEnabled.value = db.getSetting("tmdb_enabled", "1") == "1"
            tmdbKey.value = db.getSetting("tmdb_key", "6929bf92b3a82a595007cff227dd8d7e")
            VodProviders.tmdbEnabled = tmdbEnabled.value; VodProviders.tmdbKey = tmdbKey.value
            Balancers.filmixToken = db.getSetting("filmix_token", "")
            appOrientation.value = runCatching { OrientationMode.valueOf(db.getSetting("app_orientation", "AUTO")) }.getOrDefault(OrientationMode.AUTO)
            defaultOrientation.value = runCatching { OrientationMode.valueOf(orient) }.getOrDefault(OrientationMode.LANDSCAPE)
            serverUrl.value = db.getSetting("server_url", "https://blik.lol/iptv.m3u")
            iptvGridMode.value = db.getSetting("iptv_grid", "1") == "1"
            iptvCardSize.value = db.getSetting("iptv_card_size", "0").toIntOrNull() ?: 0
            iptvByCategory.value = db.getSetting("iptv_cat", "1") == "1"
            iptvTab.value = db.getSetting("iptv_tab", "2").toIntOrNull() ?: 2
            iptvSelectedCat.value = db.getSetting("iptv_sel_cat", "")
            lastChannelId.value = db.getSetting("last_channel_id", "0").toLongOrNull() ?: 0L
            vodFavorites.value = db.getVodFavorites()
            history.value = db.getHistory()
            initPlaylists()
        }
    }
    private suspend fun initPlaylists() {
        var pls = db.getPlaylists()
        if (pls.isEmpty()) {
            val id = db.upsertPlaylist(IptvPlaylist(0, "Встроенный blMEDIA ТВ", "builtin", isBuiltIn = true, autoUpdate = true))
            db.replacePlaylistChannels(id, IptvManager.seedFallbackChannels(id))
            pls = db.getPlaylists()
            playlists.value = pls
            selectedPlaylistId.value = id
            channels.value = db.getChannels(id)
            syncBuiltIn(id)
        } else {
            playlists.value = pls
            val savedPl = db.getSetting("last_playlist_id", "0").toLongOrNull() ?: 0L
            val first = pls.firstOrNull { it.id == savedPl }?.id ?: pls.first().id
            selectedPlaylistId.value = first
            channels.value = db.getChannels(first); refreshMyUrls()
                        pls.filter { it.url == "builtin_2" }.forEach { db.deletePlaylist(it.id) }; pls = db.getPlaylists(); playlists.value = pls
            pls.firstOrNull { it.isBuiltIn && it.autoUpdate }?.let {
                if (db.getSetting("builtin_ver") != "4" || System.currentTimeMillis() - it.lastUpdated > 6 * 3600_000L) { db.setSetting("builtin_ver", "4"); syncBuiltIn(it.id) }
            }
        }
    }

    
    fun syncServerPlaylist(customUrl: String? = null) {
        val u = (customUrl ?: serverUrl.value).trim().ifBlank { "https://blik.lol/iptv.m3u" }
        importM3uUrl("Серверный плейлист", u, isServer = true)
    }

    fun syncBuiltIn(playlistId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val fresh = IptvManager.fetchBuiltInPlaylist(playlistId)
            db.replacePlaylistChannels(playlistId, fresh)
            playlists.value.firstOrNull { it.id == playlistId }?.let {
                db.upsertPlaylist(it.copy(lastUpdated = System.currentTimeMillis()))
            }
            playlists.value = db.getPlaylists()
            if (selectedPlaylistId.value == playlistId) channels.value = db.getChannels(playlistId)
            toastMsg.value = "ТВ-плейлист обновлён (${fresh.size} кан.)"
        }
    }
    fun openServiceHome(service: VodService) {
        catalogLoading.value = true; catalogRows.value = emptyMap()
        viewModelScope.launch {
            val cats = VodProviders.categoriesFor(service.id).map { it.id }
            val res = if (service.id == "hdrezka") {
                val first = cats.firstOrNull()?.let { it to VodProviders.loadCatalog(service, it).take(14) }
                val rest = coroutineScope { cats.drop(1).map { cid -> async { cid to VodProviders.loadCatalog(service, cid).take(14) } }.awaitAll() }
                (listOfNotNull(first) + rest).filter { it.second.isNotEmpty() }.toMap()
            } else if (service.id == "alloha") {
                cats.associateWith { cid -> delay(250L); VodProviders.loadCatalog(service, cid).take(14) }.filterValues { it.isNotEmpty() }
            } else coroutineScope {
                cats.map { cid -> async { cid to VodProviders.loadCatalog(service, cid).take(14) } }.awaitAll()
                    .filter { it.second.isNotEmpty() }.toMap()
            }
            catalogRows.value = res; catalogLoading.value = false
        }
    }

    fun openCategoryGrid(service: VodService, catId: String) {
        pgNum = 1; pgSrv = service; pgCat = catId; catalogLoading.value = true; catalogList.value = emptyList()
        viewModelScope.launch { catalogList.value = VodProviders.loadCatalog(service, catId, 1); catalogLoading.value = false }
    }
    fun loadMoreGrid() {
        val srv = pgSrv ?: return; if (loadingMore.value || catalogLoading.value) return
        loadingMore.value = true; pgNum++
        viewModelScope.launch {
            val more = VodProviders.loadCatalog(srv, pgCat, pgNum)
            if (more.isNotEmpty()) catalogList.value = (catalogList.value + more).distinctBy { it.serviceId + it.id + it.title }
            loadingMore.value = false
        }
    }
    fun pairFilmix() = viewModelScope.launch(Dispatchers.IO) {
        Balancers.requestFilmixPair()?.let { (c, t) -> filmixCode.value = c; db.setSetting("filmix_token", t) }
    }

    fun searchVod(query: String, targetService: VodService? = null) {
        if (query.isBlank()) return
        catalogLoading.value = true; searchResults.value = emptyList()
        viewModelScope.launch {
            val targets = targetService?.let { listOf(it) } ?: services.value.filter { it.enabled }.take(6)
            searchResults.value = coroutineScope {
                targets.map { s -> async { VodProviders.search(s, query) } }.awaitAll().flatten()
            }
            catalogLoading.value = false
        }
    }
    fun openDetails(item: VodItem) {
        detailsLoading.value = true; detailsState.value = VodDetails(item)
        viewModelScope.launch {
            detailsState.value = VodProviders.loadDetails(item)
            detailsLoading.value = false
        }
    }

    fun toggleVodFav(item: VodItem) {
        viewModelScope.launch(Dispatchers.IO) {
            db.toggleVodFavorite(item)
            vodFavorites.value = db.getVodFavorites()
        }
    }

    private fun saveServices(list: List<VodService>) {
        services.value = list
        viewModelScope.launch(Dispatchers.IO) { db.setSetting("vod_services", json.encodeToString(list)) }
    }

    fun toggleServiceEnabled(id: String) = saveServices(services.value.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
    
    fun moveHomeService(id: String, delta: Int) {
        val list = services.value.toMutableList()
        val pinned = list.filter { it.enabled && it.pinnedOnHome }
        val pIdx = pinned.indexOfFirst { it.id == id }
        val target = pinned.getOrNull(pIdx + delta) ?: return
        val i1 = list.indexOfFirst { it.id == id }; val i2 = list.indexOfFirst { it.id == target.id }
        if (i1 >= 0 && i2 >= 0) { val tmp = list[i1]; list[i1] = list[i2]; list[i2] = tmp; saveServices(list) }
    }

    fun toggleServicePinned(id: String) = saveServices(services.value.map { if (it.id == id) it.copy(pinnedOnHome = !it.pinnedOnHome) else it })
    fun updateServiceUrl(id: String, url: String) = saveServices(services.value.map { if (it.id == id) it.copy(baseUrl = url.trim()) else it })
    fun resetServices() = saveServices(VodProviders.defaultServices)
        fun setTmdb(enabled: Boolean, key: String) {
        tmdbEnabled.value = enabled; tmdbKey.value = key.trim()
        VodProviders.tmdbEnabled = enabled; VodProviders.tmdbKey = key.trim()
        viewModelScope.launch(Dispatchers.IO) { db.setSetting("tmdb_enabled", if (enabled) "1" else "0"); db.setSetting("tmdb_key", key.trim()) }
        saveServices(services.value.map { if (it.id == "tmdb") it.copy(enabled = enabled) else it })
    }
    fun setDefaultQuality(q: String) { defaultQuality.value = q; viewModelScope.launch(Dispatchers.IO) { db.setSetting("default_quality", q) } }
    fun setAppOrientation(m: OrientationMode) { appOrientation.value = m; viewModelScope.launch(Dispatchers.IO) { db.setSetting("app_orientation", m.name) } }
    fun setOrientation(mode: OrientationMode) {
        defaultOrientation.value = mode
        viewModelScope.launch(Dispatchers.IO) { db.setSetting("orientation", mode.name) }
    }
    
        fun enableBuiltInPlaylist() {
        viewModelScope.launch(Dispatchers.IO) {
            var b = db.getPlaylists().firstOrNull { it.isBuiltIn }
            if (b == null) {
                val id = db.upsertPlaylist(IptvPlaylist(0, "Встроенный blMEDIA ТВ", "builtin", isBuiltIn = true, autoUpdate = true))
                db.replacePlaylistChannels(id, IptvManager.seedFallbackChannels(id))
                b = db.getPlaylists().first { it.id == id }
                syncBuiltIn(id)
            }
            playlists.value = db.getPlaylists()
            selectedPlaylistId.value = b.id
            channels.value = db.getChannels(b.id)
        }
    }

    
    private fun getOrCreateMyPl(): Long {
        db.getPlaylists().firstOrNull { it.url == "my_playlist" }?.let { return it.id }
        val id = db.upsertPlaylist(IptvPlaylist(0, "★ МОЙ ПЛЕЙЛИСТ", "my_playlist", false, false, 0L, false))
        playlists.value = db.getPlaylists(); return id
    }
    fun refreshMyUrls() { myPlaylistUrls.value = db.getChannels(getOrCreateMyPl()).map { it.streamUrl }.toSet() }
    fun openMyPlaylist() = viewModelScope.launch(Dispatchers.IO) { selectPlaylist(getOrCreateMyPl()) }
    fun toggleInMyPlaylist(ch: IptvChannel) = viewModelScope.launch(Dispatchers.IO) {
        val id = getOrCreateMyPl(); val cur = db.getChannels(id)
        val ex = cur.firstOrNull { it.streamUrl == ch.streamUrl }
        if (ex != null) { db.deleteChannel(ex.id); toastMsg.value = "Удалено из Моего плейлиста" }
        else { db.upsertChannel(ch.copy(id = 0L, playlistId = id, isFavorite = false)); toastMsg.value = "Добавлено в ★ МОЙ ПЛЕЙЛИСТ" }
        refreshMyUrls(); if (selectedPlaylistId.value == id) channels.value = db.getChannels(id)
    }

    fun selectPlaylist(id: Long) {
        selectedPlaylistId.value = id
        viewModelScope.launch(Dispatchers.IO) { db.setSetting("last_playlist_id", id.toString()); channels.value = db.getChannels(id) }
    }

    fun cycleIptvCardSize() { val n = (iptvCardSize.value + 1) % 3; iptvCardSize.value = n; viewModelScope.launch(Dispatchers.IO) { db.setSetting("iptv_card_size", n.toString()) }; toastMsg.value = listOf("Мелкие", "Средние", "Крупные")[n] }
    fun toggleIptvGrid() { iptvGridMode.value = !iptvGridMode.value; viewModelScope.launch(Dispatchers.IO) { db.setSetting("iptv_grid", if (iptvGridMode.value) "1" else "0") } }
    fun setIptvTab(t: Int) { iptvTab.value = t; viewModelScope.launch(Dispatchers.IO) { db.setSetting("iptv_tab", t.toString()) } }
    fun setIptvSelectedCat(c: String) { iptvSelectedCat.value = c; viewModelScope.launch(Dispatchers.IO) { db.setSetting("iptv_sel_cat", c) } }
    fun toggleIptvCat() { iptvByCategory.value = !iptvByCategory.value; viewModelScope.launch(Dispatchers.IO) { db.setSetting("iptv_cat", if (iptvByCategory.value) "1" else "0") } }

    fun importM3uText(name: String, text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val id = db.upsertPlaylist(IptvPlaylist(0, name.ifBlank { "Мой M3U" }, "local", lastUpdated = System.currentTimeMillis()))
            val chs = IptvManager.parseM3u(text, id)
            db.replacePlaylistChannels(id, chs)
            playlists.value = db.getPlaylists(); selectedPlaylistId.value = id; channels.value = db.getChannels(id)
            toastMsg.value = "Импортировано ${chs.size} каналов"
        }
    }

    fun importM3uUrl(name: String, url: String, isServer: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (isServer) { db.setSetting("server_url", url); serverUrl.value = url }
            val id = db.upsertPlaylist(IptvPlaylist(0, name.ifBlank { "URL Плейлист" }, url, isServerSource = isServer, lastUpdated = System.currentTimeMillis()))
            val chs = IptvManager.fetchFromUrl(url, id)
            if (chs.isEmpty()) { toastMsg.value = "Не удалось загрузить M3U"; return@launch }
            db.replacePlaylistChannels(id, chs)
            playlists.value = db.getPlaylists(); selectedPlaylistId.value = id; channels.value = db.getChannels(id)
            toastMsg.value = "Загружено ${chs.size} каналов"
        }
    }
    fun saveChannel(ch: IptvChannel) = viewModelScope.launch(Dispatchers.IO) { db.upsertChannel(ch); channels.value = db.getChannels(selectedPlaylistId.value) }
    fun deleteChannel(id: Long) = viewModelScope.launch(Dispatchers.IO) { db.deleteChannel(id); channels.value = db.getChannels(selectedPlaylistId.value) }
    fun toggleChannelFav(ch: IptvChannel) = viewModelScope.launch(Dispatchers.IO) { db.toggleChannelFavorite(ch.id, !ch.isFavorite); channels.value = db.getChannels(selectedPlaylistId.value) }
    
    fun updatePlaylistMeta(p: IptvPlaylist) = viewModelScope.launch(Dispatchers.IO) {
        db.upsertPlaylist(p); playlists.value = db.getPlaylists()
    }
    fun syncPlaylist(p: IptvPlaylist) {
        if (p.isBuiltIn) syncBuiltIn(p.id)
        else if (p.url.startsWith("http", true)) {
            viewModelScope.launch(Dispatchers.IO) {
                val chs = IptvManager.fetchFromUrl(p.url, p.id)
                if (chs.isNotEmpty()) {
                    db.replacePlaylistChannels(p.id, chs)
                    db.upsertPlaylist(p.copy(lastUpdated = System.currentTimeMillis()))
                    playlists.value = db.getPlaylists()
                    if (selectedPlaylistId.value == p.id) channels.value = db.getChannels(p.id)
                    toastMsg.value = "Обновлено: ${chs.size} кан."
                } else toastMsg.value = "Ошибка обновления URL"
            }
        }
    }

    fun deletePlaylist(id: Long) = viewModelScope.launch(Dispatchers.IO) {
        db.deletePlaylist(id); val pls = db.getPlaylists(); playlists.value = pls
        val next = pls.firstOrNull()?.id ?: 0L; selectedPlaylistId.value = next; channels.value = db.getChannels(next)
    }

    fun checkChannelsAvailability() {
        if (checkingChannels.value) { stopCheck(); return }
        checkingChannels.value = true
        val list = channels.value; val done = java.util.concurrent.atomic.AtomicInteger(0); val rm = java.util.concurrent.atomic.AtomicInteger(0)
        checkProgress.value = "0 / ${list.size}"
        checkJob = viewModelScope.launch(Dispatchers.IO) {
            val sem = kotlinx.coroutines.sync.Semaphore(20)
            coroutineScope {
                list.map { ch -> async {
                    sem.acquire()
                    try {
                        val st = IptvManager.checkStreamAlive(ch.streamUrl)
                        if (st == ChannelStatus.OFFLINE) { db.deleteChannel(ch.id); rm.incrementAndGet() } else db.updateChannelStatus(ch.id, st)
                        val d = done.incrementAndGet()
                        if (d % 10 == 0 || d == list.size) { checkProgress.value = "$d / ${list.size} (удалено: ${rm.get()})"; channels.value = db.getChannels(selectedPlaylistId.value) }
                    } finally { sem.release() }
                } }.awaitAll()
            }
            channels.value = db.getChannels(selectedPlaylistId.value); checkingChannels.value = false; checkProgress.value = ""
            toastMsg.value = "Проверка завершена: удалено ${rm.get()} нерабочих"
        }
    }

    fun playVod(item: VodItem, trans: VodTranslation, epIdx: Int) {
        val dq = defaultQuality.value
        val q = trans.episodes.map {
            val u = it.qualities[dq] ?: it.qualities["480p"] ?: it.qualities.values.firstOrNull() ?: it.streamUrl
            PlayQueueItem("${item.serviceId}:${item.id}:${trans.name}:s${it.season}e${it.episode}",
                "${item.title} — ${it.title}", trans.name, u, it.embedUrl, it.season, it.episode, it.qualities)
        }
        val cur = q.getOrNull(epIdx) ?: return
        activePlayer.value = PlayerPlayRequest(cur.mediaKey, item.title, "${trans.name} • ${cur.title}",
            cur.streamUrl, cur.embedUrl, item.posterUrl, emptyMap(), q, epIdx, item.serviceId, item.id, trans.name, cur.qualities)
    }

    fun playChannel(ch: IptvChannel, list: List<IptvChannel>) {
        lastChannelId.value = ch.id
        viewModelScope.launch(Dispatchers.IO) { db.setSetting("last_channel_id", ch.id.toString()) }
        val q = list.map { PlayQueueItem("iptv:${it.streamUrl}", it.name, it.groupTitle, it.streamUrl) }
        val idx = list.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
        activePlayer.value = PlayerPlayRequest("iptv:${ch.streamUrl}", ch.name, ch.groupTitle, ch.streamUrl, "", ch.logoUrl, emptyMap(), q, idx)
    }

    fun playExternal(url: String, title: String = "Внешнее видео") {
        activePlayer.value = PlayerPlayRequest("ext:$url", title, "Системный поток", url)
    }

    fun closePlayer() { activePlayer.value = null; viewModelScope.launch(Dispatchers.IO) { history.value = db.getHistory() } }
    suspend fun getSavedPos(key: String): Long = withContext(Dispatchers.IO) { db.getPositionMs(key) }
    fun saveProgress(req: PlayerPlayRequest, posMs: Long, durMs: Long) {
        if (posMs < 1000L) return
        val cur = req.queue.getOrNull(req.currentIndex)
        viewModelScope.launch(Dispatchers.IO) {
            db.saveProgress(WatchHistoryItem(req.mediaKey, req.title, req.subtitle, req.serviceId, req.itemId,
                req.streamUrl, req.posterUrl, posMs, durMs, cur?.season ?: 1, cur?.episode ?: 1, req.translation))
        }
    }
    fun clearHistory() = viewModelScope.launch(Dispatchers.IO) { db.clearHistory(); history.value = emptyList() }
}
