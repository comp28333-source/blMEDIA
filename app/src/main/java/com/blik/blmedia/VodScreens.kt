package com.blik.blmedia

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage

val BlBlue = Color(0xFF0E2A47)
val BlTile = Color(0xFF1A2639)
val BlCardBlue = Color(0xFF172133)

@Composable
fun VodPosterCard(item: VodItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(modifier = modifier.width(136.dp).clickable(onClick = onClick), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = BlCardBlue)) {
        Box(Modifier.fillMaxWidth().height(185.dp).background(Color(0xFF263238))) {
            val imgReq = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current).data(item.posterUrl).apply { if (item.serviceId == "animelib" || item.posterUrl.contains("imglib")) addHeader("Referer", "https://animelib.org/") }.build()
            AsyncImage(model = imgReq, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(item.quality, color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(4.dp).background(Color(0xAA000000), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        }
        Column(Modifier.padding(6.dp)) {
            Text(item.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            val meta = listOf(item.year, item.country, item.genre).filter { it.isNotBlank() }.joinToString(" • ")
            Text(meta.ifBlank { item.serviceId.uppercase() }, color = Color(0xFFD6EAF8), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, lineHeight = 13.sp)
        }
    }
}

@Composable
fun HomeTile(icon: ImageVector, title: String, subtitle: String = "", bg: Color = BlTile, imgRes: Int? = null, onClick: () -> Unit) {
    Box(Modifier.aspectRatio(1.08f).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(bg, Color(0xFF0F3B5F)))).border(1.dp, Color(0x3300E5FF), RoundedCornerShape(16.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (imgRes != null) {
            Image(painterResource(imgRes), contentDescription = title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
            if (subtitle.isNotBlank()) Text(subtitle, color = Color(0xFFD6EAF8), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomCenter).background(Color(0x9909131F), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.fillMaxSize().padding(10.dp)) {
            Icon(icon, null, tint = Color(0xFFE1F5FE), modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(6.dp))
            Text(title, color = Color(0xFFE1F5FE), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, color = Color(0xFFB3E5FC), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
fun HomeGridScreen(services: List<VodService>, onMoveService: (String, Int) -> Unit, onUnpinService: (String) -> Unit, onAddClick: () -> Unit,
                   onOpenService: (VodService) -> Unit, onOpenIptv: () -> Unit, onOpenFav: () -> Unit, onOpenHist: () -> Unit, onOpenSettings: () -> Unit) {
    val pinned = services.filter { it.enabled && it.pinnedOnHome }
    var editMode by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Color(0xFF0D1118))) {
        if (editMode) Row(Modifier.fillMaxWidth().background(Color(0xFF1A2639)).padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Правка плиток: двигайте или удаляйте", color = Color(0xFF00E5FF), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onAddClick) { Text("+ Добавить") }
            TextButton(onClick = { editMode = false }) { Text("Готово") }
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            item { HomeTile(Icons.Default.Settings, "НАСТРОЙКИ", "", BlTile, null, onOpenSettings) }
            item { HomeTile(Icons.Default.History, "ИСТОРИЯ", "", BlTile, null, onOpenHist) }
            item { HomeTile(Icons.Default.Bookmarks, "ИЗБРАННОЕ", "", BlTile, null, onOpenFav) }
            item { HomeTile(Icons.Default.LiveTv, "IPTV ТВ", "Каналы и M3U", Color(0xFF1565C0), R.drawable.tile_iptv, onOpenIptv) }
            items(pinned, key = { it.id }) { s ->
                val res = when (s.id) { "filmix" -> R.drawable.tile_filmix; "hdrezka" -> R.drawable.tile_hdrezka; "anilibria" -> R.drawable.tile_anilibria; "eneyida" -> R.drawable.tile_eneyda; "seasonvar" -> R.drawable.tile_seasonvar; "uakino" -> R.drawable.tile_uakino; "animaunt" -> R.drawable.tile_animaunt; "animelib" -> R.drawable.tile_anilib; "kodik" -> R.drawable.tile_kodik; else -> null }
                var dx by remember { mutableFloatStateOf(0f) }
                Box(Modifier.pointerInput(s.id, pinned.size) {
                    detectDragGesturesAfterLongPress(onDragStart = { editMode = true; dx = 0f }, onDragEnd = { dx = 0f }) { ch, drag ->
                        ch.consume(); dx += drag.x
                        if (dx > 130f) { onMoveService(s.id, 1); dx = 0f } else if (dx < -130f) { onMoveService(s.id, -1); dx = 0f }
                    }
                }) {
                    HomeTile(Icons.Default.ViewModule, s.name, "Обзор (${s.langTag})", BlTile, res) { if (!editMode) onOpenService(s) }
                    if (editMode) Row(Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color(0xBB000000), RoundedCornerShape(8.dp)), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onMoveService(s.id, -1) }, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.ArrowBack, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        IconButton(onClick = { onMoveService(s.id, 1) }, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.ArrowForward, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        IconButton(onClick = { onUnpinService(s.id) }, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.Close, null, tint = Color(0xFFFF5252), modifier = Modifier.size(16.dp)) }
                    }
                }
            }
            item { HomeTile(Icons.Default.AddCircleOutline, "ДОБАВИТЬ", "Сервис на экран", Color(0xFF132238), null, onAddClick) }
        }
    }
}

@Composable
fun CatalogServiceScreen(service: VodService, vm: MainViewModel, onOpenItem: (VodItem) -> Unit) {
    val rows by vm.catalogRows.collectAsState()
    val list by vm.catalogList.collectAsState()
    val loading by vm.catalogLoading.collectAsState()
    var selectedCat by remember(service.id) { mutableStateOf<VodCategory?>(null) }
    val cats = remember(service.id) { VodProviders.categoriesFor(service.id) }

    val singleCat = cats.size == 1
    LaunchedEffect(service.id) { if (singleCat) { selectedCat = cats.first(); vm.openCategoryGrid(service, cats.first().id) } else { selectedCat = null; vm.openServiceHome(service) } }

    Column(Modifier.fillMaxSize().background(Color(0xFF0D1118))) {
        if (!singleCat) Text("Категории • ${service.name}", style = MaterialTheme.typography.labelLarge, color = Color(0xFF7FD8FF), modifier = Modifier.padding(10.dp))
        if (!singleCat) LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cats, key = { it.id }) { c ->
                Box(Modifier.size(104.dp, 92.dp).clip(RoundedCornerShape(4.dp)).background(Color(c.colorHex))
                    .clickable { selectedCat = c; vm.openCategoryGrid(service, c.id) }.padding(8.dp), contentAlignment = Alignment.BottomCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Movie, null, tint = Color.White, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(c.title, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BlBlue) }
        else if (selectedCat != null) {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${service.name} / ${selectedCat!!.title}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!singleCat) TextButton(onClick = { selectedCat = null }) { Text("Назад к обзору") }
            }
            LazyVerticalGrid(columns = GridCells.Adaptive(130.dp), contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list.isEmpty()) item { Text(NetClient.lastErr.ifBlank { "Каталог пуст или заблокирован провайдером" }, color = Color.Gray, modifier = Modifier.padding(16.dp)) }
                items(list) { item -> VodPosterCard(item, Modifier.fillMaxWidth()) { onOpenItem(item) } }
                if (list.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { LaunchedEffect(list.size) { vm.loadMoreGrid() }; Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { TextButton(onClick = { vm.loadMoreGrid() }) { Text("Загрузить ещё...") } } }
            }
        } else LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            if (rows.isEmpty()) item { Text(NetClient.lastErr.ifBlank { "Нет данных от источника" }, color = Color.Gray, modifier = Modifier.padding(16.dp)) }
            rows.forEach { (catId, items) ->
                val catTitle = cats.firstOrNull { it.id == catId }?.title ?: catId
                item(key = catId) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${service.name} / $catTitle", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Button(onClick = { selectedCat = cats.firstOrNull { it.id == catId }; vm.openCategoryGrid(service, catId) },
                            colors = ButtonDefaults.buttonColors(containerColor = BlBlue), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                            Text("ОТКРЫТЬ", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (!singleCat) LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(items) { it -> VodPosterCard(it) { onOpenItem(it) } }
                    }
                }
            }
        }
    }
}

@Composable
fun DetailsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val details by vm.detailsState.collectAsState()
    val loading by vm.detailsLoading.collectAsState()
    val favs by vm.vodFavorites.collectAsState()
    val d = details ?: return
    val isFav = favs.any { it.serviceId == d.item.serviceId && it.id == d.item.id }
    var tab by remember { mutableIntStateOf(1) }
    var selectedTrans by remember(d.item.id) { mutableStateOf<VodTranslation?>(null) }
    var dlEp by remember { mutableStateOf<VodEpisode?>(null) }
    var playPick by remember { mutableStateOf<Triple<VodTranslation, Int, VodEpisode>?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val defQual by vm.defaultQuality.collectAsState()
    val tmdbOn by vm.tmdbEnabled.collectAsState()
    val tmdbK by vm.tmdbKey.collectAsState()
    var tmdbInput by remember(tmdbK) { mutableStateOf(tmdbK) }
    val fxCode by vm.filmixCode.collectAsState()

    Column(Modifier.fillMaxSize().background(Color(0xFF0D1118))) {
        Row(Modifier.fillMaxWidth().background(BlBlue).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(d.item.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(d.item.serviceId.uppercase(), color = Color(0xFFB3E5FC), style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = { vm.toggleVodFav(d.item) }) {
                Icon(if (isFav) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, null, tint = Color.White)
            }
        }
        TabRow(selectedTabIndex = tab, containerColor = BlBlue, contentColor = Color.White) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("ОПИСАНИЕ") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("ВИДЕО") })
        }
        if (loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BlBlue) }
        else if (tab == 0) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row {
                AsyncImage(model = d.item.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(120.dp, 175.dp).clip(RoundedCornerShape(6.dp)).background(Color.Gray))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(d.item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (d.item.year.isNotBlank()) Text("Год: ${d.item.year}", color = Color(0xFFA8B8CE))
                    if (d.item.country.isNotBlank()) Text("Страна: ${d.item.country}", color = Color(0xFFA8B8CE))
                    if (d.item.genre.isNotBlank()) Text("Жанр: ${d.item.genre}", color = Color(0xFFA8B8CE))
                }
            }
            Spacer(Modifier.height(12.dp)); Text(d.description.ifBlank { "Описание отсутствует." })
        } else if (selectedTrans == null) {
            if (d.translations.isEmpty()) Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Видео не найдено (${NetClient.lastErr.ifBlank { "источник пуст" }})", color = Color(0xFFA8B8CE))
                Spacer(Modifier.height(10.dp))
                Text(d.description.ifBlank { "Попробуйте поиск по названию в другом каталоге (Eneyida / UAKino / AniLibria)" }, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            } else LazyColumn(Modifier.fillMaxSize()) {
            items(d.translations) { tr ->
                ListItem(leadingContent = { Icon(Icons.Default.Folder, null, tint = Color(0xFF4F829D), modifier = Modifier.size(34.dp)) },
                    headlineContent = { Text(d.item.title, fontWeight = FontWeight.Medium) },
                    supportingContent = { Text("${tr.name} (${tr.episodes.size})") }, trailingContent = { val ep0 = tr.episodes.firstOrNull(); if (tr.episodes.size == 1 && ep0 != null) Row { if (ep0.qualities.isNotEmpty()) TextButton(onClick = { playPick = Triple(tr, 0, ep0) }) { Text(defQual, color = Color(0xFF00E5FF)) }; if (ep0.streamUrl.isNotBlank()) IconButton(onClick = { dlEp = ep0 }) { Icon(Icons.Default.Download, null, tint = Color(0xFF00B8FF)) } } },
                    modifier = Modifier.clickable { if (tr.episodes.size == 1) vm.playVod(d.item, tr, 0) else selectedTrans = tr })
                HorizontalDivider()
            }
            }
        } else Column(Modifier.fillMaxSize()) {
            TextButton(onClick = { selectedTrans = null }) { Text("⬅ К озвучкам (${selectedTrans!!.name})") }
            LazyColumn {
                itemsIndexed(selectedTrans!!.episodes) { idx, ep ->
                    ListItem(leadingContent = { Icon(Icons.Default.PlayCircleOutline, null, tint = BlBlue) },
                        headlineContent = { Text(ep.title) }, trailingContent = { Row { if (ep.qualities.isNotEmpty()) TextButton(onClick = { playPick = Triple(selectedTrans!!, idx, ep) }) { Text(defQual, color = Color(0xFF00E5FF)) }; if (ep.streamUrl.isNotBlank()) IconButton(onClick = { dlEp = ep }) { Icon(Icons.Default.Download, null, tint = Color(0xFF00B8FF)) } } }, modifier = Modifier.clickable { vm.playVod(d.item, selectedTrans!!, idx) })
                    HorizontalDivider()
                }
            }
        }
    }
    playPick?.let { (tr, idx, ep) ->
        AlertDialog(onDismissRequest = { playPick = null }, title = { Text("Смотреть в качестве:") }, text = {
            Column { ep.qualities.forEach { (q, _) -> TextButton(onClick = { vm.setDefaultQuality(q); vm.playVod(d.item, tr, idx); playPick = null }, modifier = Modifier.fillMaxWidth()) { Text("▶ $q") } } }
        }, confirmButton = { TextButton(onClick = { playPick = null }) { Text("Закрыть") } })
    }
    dlEp?.let { ep ->
        val qMap = ep.qualities.ifEmpty { mapOf(defQual to ep.streamUrl) }
        AlertDialog(onDismissRequest = { dlEp = null }, title = { Text("Скачать: ${ep.title}") }, text = {
            Column { qMap.forEach { (q, u) -> TextButton(onClick = { VideoDownloader.download(ctx, "${d.item.title} ${ep.title}", q, u); dlEp = null }, modifier = Modifier.fillMaxWidth()) { Text("⬇ Скачать $q") } } }
        }, confirmButton = { TextButton(onClick = { dlEp = null }) { Text("Закрыть") } })
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val services by vm.services.collectAsState()
    val orient by vm.defaultOrientation.collectAsState()
    val appOrient by vm.appOrientation.collectAsState()
    val defQual by vm.defaultQuality.collectAsState()
    val tmdbOn by vm.tmdbEnabled.collectAsState()
    val tmdbK by vm.tmdbKey.collectAsState()
    var tmdbInput by remember(tmdbK) { mutableStateOf(tmdbK) }
    val fxCode by vm.filmixCode.collectAsState()
    val srvUrl by vm.serverUrl.collectAsState()
    var editService by remember { mutableStateOf<VodService?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var cacheMb by remember { mutableStateOf((ctx.cacheDir.walkTopDown().sumOf { it.length() } / 1048576.0)) }
    var serverText by remember(srvUrl) { mutableStateOf(srvUrl.ifBlank { "https://blik.lol/iptv.m3u" }) }

    LazyColumn(Modifier.fillMaxSize().background(Color(0xFF0D1118))) {
                item {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("КЭШ ПРИЛОЖЕНИЯ", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Text("%.1f МБ".format(cacheMb), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = {
                    ctx.cacheDir.deleteRecursively(); ctx.codeCacheDir.deleteRecursively()
                    runCatching { android.webkit.WebView(ctx).clearCache(true) }
                    WebExtractor.clearCookies(); cacheMb = 0.0
                    android.widget.Toast.makeText(ctx, "Кэш очищен", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Очистить кэш") }
            }
            HorizontalDivider()
        }
                item {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TMDB (THEMOVIEDB.ORG)", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Switch(checked = tmdbOn, onCheckedChange = { vm.setTmdb(it, tmdbInput) })
                }
                if (tmdbOn) {
                    OutlinedTextField(tmdbInput, { tmdbInput = it }, label = { Text("TMDB API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { vm.setTmdb(true, tmdbInput); android.widget.Toast.makeText(ctx, "TMDB ключ сохранён", android.widget.Toast.LENGTH_SHORT).show() }) { Text("Сохранить API Key") }
                }
            }
            HorizontalDivider()
        }
                item {
            Column(Modifier.padding(14.dp)) {
                Text("АККАУНТ FILMIX (TV-КОД)", color = Color.White, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Text(if (fxCode.isNotBlank()) "Введите код: $fxCode на сайте filmix.my/consoles" else if (Balancers.filmixToken.isNotBlank()) "Устройство привязано" else "Для открытия всех озвучек Filmix получите код и введите на filmix.my/consoles", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Button(onClick = { vm.pairFilmix() }) { Text("Получить код Filmix") }
            }
            HorizontalDivider()
        }
        item { Text("КАЧЕСТВО ПО УМОЛЧАНИЮ", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(14.dp)) }
        item { Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("360p", "480p", "720p", "1080p").forEach { q -> FilterChip(selected = defQual == q, onClick = { vm.setDefaultQuality(q) }, label = { Text(q) }) } } }
        item { Text("ОРИЕНТАЦИЯ ПРИЛОЖЕНИЯ ПО УМОЛЧАНИЮ", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(14.dp)) }
        item { Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OrientationMode.entries.forEach { m -> FilterChip(selected = appOrient == m, onClick = { vm.setAppOrientation(m) }, label = { Text(if (m == OrientationMode.AUTO) "Авто" else m.label, maxLines = 1, softWrap = false) }) } } }
        item { Text("ОРИЕНТАЦИЯ ПЛЕЕРА ПО УМОЛЧАНИЮ", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(14.dp)) }
        item {
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrientationMode.entries.forEach { m ->
                    FilterChip(selected = orient == m, onClick = { vm.setOrientation(m) }, label = { Text(if (m == OrientationMode.AUTO) "Авто" else m.label, maxLines = 1, softWrap = false) })
                }
            }
        }
        item {
            Column(Modifier.padding(14.dp)) {
                Text("ПЛЕЙЛИСТ С СЕРВЕРА (M3U)", color = Color.White, style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = serverText, onValueChange = { serverText = it }, label = { Text("URL сервера") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Button(onClick = { vm.importM3uUrl("Сервер blik.lol", serverText, isServer = true) }) { Text("Загрузить и обновить с сервера") }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("НАСТРОЙКА СЕРВИСОВ", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.resetServices() }) { Text("Сброс") }
            }
        }
        items(services, key = { it.id }) { s ->
            ListItem(leadingContent = {
                IconButton(onClick = { vm.toggleServiceEnabled(s.id) }) {
                    Icon(if (s.enabled) Icons.Default.CheckCircle else Icons.Default.Cancel, null, tint = if (s.enabled) BlBlue else Color.Gray)
                }
            }, headlineContent = { Text(s.name) }, supportingContent = { Text("${s.baseUrl} • ${s.langTag}") },
                trailingContent = {
                    IconButton(onClick = { vm.toggleServicePinned(s.id) }) {
                        Icon(if (s.pinnedOnHome) Icons.Default.PushPin else Icons.Default.OutlinedFlag, null, tint = if (s.pinnedOnHome) BlBlue else Color.Gray)
                    }
                }, modifier = Modifier.clickable { editService = s })
            HorizontalDivider()
        }
    }
    editService?.let { s ->
        var mirror by remember { mutableStateOf(s.baseUrl) }
        AlertDialog(onDismissRequest = { editService = null }, title = { Text("Зеркало ${s.name}") },
            text = { OutlinedTextField(mirror, { mirror = it }, label = { Text("Base URL") }) },
            confirmButton = { Button(onClick = { vm.updateServiceUrl(s.id, mirror); editService = null }) { Text("Сохранить") } })
    }
}
