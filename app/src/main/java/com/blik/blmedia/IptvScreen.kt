package com.blik.blmedia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import android.graphics.BlurMaskFilter
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage

private val TvBg = Color(0xFF1D222B)
private val TvCard = Color(0xFF323539)
private val TvCatSel = Color(0xFF4993B3)
fun Modifier.neo3d(selected: Boolean = false, radius: Dp = 14.dp): Modifier = this.drawWithCache {
    val rad = radius.toPx()
    val pLight = Paint().apply { asFrameworkPaint().apply { isAntiAlias = true; color = Color(0x283E4C63).toArgb(); maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL) } }
    val pDark = Paint().apply { asFrameworkPaint().apply { isAntiAlias = true; color = Color(0xC807090D).toArgb(); maskFilter = BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL) } }
    val fill = Brush.linearGradient(if (selected) listOf(Color(0xFF1E5278), Color(0xFF123047)) else listOf(Color(0xFF272E3B), Color(0xFF1B2029)))
    val rim = Brush.linearGradient(if (selected) listOf(Color(0x8800E5FF), Color(0x2200E5FF)) else listOf(Color(0x36FFFFFF), Color(0x18000000)))
    onDrawBehind {
        drawIntoCanvas { c ->
            c.drawRoundRect(-4f, -4f, size.width - 2f, size.height - 2f, rad, rad, pLight)
            c.drawRoundRect(5f, 5f, size.width + 5f, size.height + 5f, rad, rad, pDark)
        }
        drawRoundRect(fill, cornerRadius = CornerRadius(rad, rad))
        drawRoundRect(rim, cornerRadius = CornerRadius(rad, rad), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
    }
}


@Composable
fun IptvScreen(vm: MainViewModel, onBackHome: () -> Unit) {
    val playlists by vm.playlists.collectAsState()
    val selPlId by vm.selectedPlaylistId.collectAsState()
    val channels by vm.channels.collectAsState()
    val gridMode by vm.iptvGridMode.collectAsState()
    val cardSize by vm.iptvCardSize.collectAsState()
    val myUrls by vm.myPlaylistUrls.collectAsState()
    val byCat by vm.iptvByCategory.collectAsState()
    val tab by vm.iptvTab.collectAsState()
    val savedCat by vm.iptvSelectedCat.collectAsState()
    val lastChId by vm.lastChannelId.collectAsState()
    val checking by vm.checkingChannels.collectAsState()
    val checkProg by vm.checkProgress.collectAsState()
    var showMore by remember { mutableStateOf(false) }
    val srvUrl by vm.serverUrl.collectAsState()
    var search by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var showPlMenu by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var editCh by remember { mutableStateOf<IptvChannel?>(null) }
    var showExport by remember { mutableStateOf(false) }
    var showManagePls by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
        val saveM3u = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri: Uri? ->
        uri?.let {
            runCatching { ctx.contentResolver.openOutputStream(it)?.bufferedWriter()?.use { w -> w.write(IptvManager.exportM3u(channels)) } }
            vm.toastMsg.value = "Плейлист сохранён на устройство"
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        uris.forEach { uri ->
            val body = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
            val fname = uri.lastPathSegment?.substringAfterLast('/') ?: "Файл M3U"
            if (!body.isNullOrBlank()) vm.importM3uText(fname, body)
        }
    }
    val curPl = playlists.firstOrNull { it.id == selPlId }

    Column(Modifier.fillMaxSize().background(TvBg)) {
        Row(Modifier.fillMaxWidth().background(BlBlue).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBackHome) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            Box(Modifier.weight(1f).clickable { showPlMenu = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(curPl?.name ?: "IPTV", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false)); Icon(Icons.Default.ArrowDropDown, null, tint = Color(0xFF00E5FF)) }
                DropdownMenu(expanded = showPlMenu, onDismissRequest = { showPlMenu = false }) {
                    playlists.forEach { p ->
                        DropdownMenuItem(text = { Text(p.name) }, onClick = { vm.selectPlaylist(p.id); showPlMenu = false },
                            trailingIcon = { if (!p.isBuiltIn && p.url != "my_playlist") IconButton(onClick = { vm.deletePlaylist(p.id) }) { Icon(Icons.Default.Delete, null) } })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("🌐 Загрузить с сервера blik.lol") }, onClick = { vm.syncServerPlaylist(); showPlMenu = false })
                    DropdownMenuItem(text = { Text("★ МОЙ ПЛЕЙЛИСТ") }, onClick = { vm.openMyPlaylist(); showPlMenu = false })
                    DropdownMenuItem(text = { Text("💾 Сохранить M3U в файл...") }, onClick = { showPlMenu = false; saveM3u.launch("${curPl?.name ?: "playlist"}.m3u") })
                    DropdownMenuItem(text = { Text("★ Включить встроенный blMEDIA ТВ") }, onClick = { vm.enableBuiltInPlaylist(); showPlMenu = false })
                    DropdownMenuItem(text = { Text("📂 Загрузить M3U с устройства") }, onClick = { showPlMenu = false; filePicker.launch(arrayOf("*/*")) })
                    DropdownMenuItem(text = { Text("⚙ Управление плейлистами") }, onClick = { showPlMenu = false; showManagePls = true })
                    DropdownMenuItem(text = { Text("Добавить / Вставить M3U") }, onClick = { showPlMenu = false; showImport = true })
                    DropdownMenuItem(text = { Text("Экспорт текущего M3U") }, onClick = { showPlMenu = false; showExport = true })
                }
            }
            IconButton(onClick = { showSearch = !showSearch }) { Icon(Icons.Default.Search, null, tint = Color.White) }
            IconButton(onClick = { vm.checkChannelsAvailability() }) {
                if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = Color(0xFF00E5FF), strokeWidth = 2.dp)
                else Icon(Icons.Default.FactCheck, null, tint = Color(0xFF00E5FF))
            }
            Box {
                IconButton(onClick = { showMore = true }) { Icon(Icons.Default.MoreVert, null, tint = Color.White) }
                DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                    DropdownMenuItem(text = { Text("Проверить и удалить мёртвые") }, onClick = { showMore = false; vm.checkChannelsAvailability() })
                    DropdownMenuItem(text = { Text("Размер карточек") }, onClick = { showMore = false; vm.cycleIptvCardSize() })
                    DropdownMenuItem(text = { Text(if (gridMode) "Вид: Список" else "Вид: Сетка") }, onClick = { showMore = false; vm.toggleIptvGrid() })
                    DropdownMenuItem(text = { Text(if (byCat) "Отключить категории" else "По категориям") }, onClick = { showMore = false; vm.toggleIptvCat() })
                    DropdownMenuItem(text = { Text("🌐 Загрузить с сервера blik.lol") }, onClick = { showMore = false; vm.syncServerPlaylist() })
                    DropdownMenuItem(text = { Text("Обновить плейлист") }, onClick = { showMore = false; curPl?.let { if (it.isBuiltIn) vm.syncBuiltIn(it.id) else vm.syncPlaylist(it) } })
                    DropdownMenuItem(text = { Text("Управление плейлистами") }, onClick = { showMore = false; showManagePls = true })
                    DropdownMenuItem(text = { Text("+ Добавить канал") }, onClick = { showMore = false; editCh = IptvChannel(0, selPlId, "", "Общие", "", "") })
                }
            }
        }
        if (checkProg.isNotBlank()) Row(Modifier.fillMaxWidth().background(Color(0xFF0F3B5F)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Проверка: $checkProg", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.stopCheck() }) { Text("Стоп", color = Color(0xFFFF8A80)) }
        }
                if (showSearch) OutlinedTextField(search, { search = it }, placeholder = { Text("Поиск канала...") },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(8.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        channels.firstOrNull { it.id == lastChId }?.let { lastCh ->
            Row(Modifier.fillMaxWidth().background(Color(0xFF1A3A52)).clickable { vm.playChannel(lastCh, channels) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Последний канал: ${lastCh.name}", color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TabRow(selectedTabIndex = tab, containerColor = BlBlue, contentColor = Color.White) {
            listOf("ИЗБРАННОЕ", "ВСЕ КАНАЛЫ", "КАТЕГОРИИ").forEachIndexed { idx, t ->
                Tab(selected = tab == idx, onClick = { vm.setIptvTab(idx) }, text = { Text(t, style = MaterialTheme.typography.labelMedium) })
            }
        }
        val filtered = remember(channels, search, tab) {
            channels.filter { (tab != 0 || it.isFavorite) && (search.isBlank() || it.name.contains(search, true)) }
        }
        val groups = remember(filtered) { filtered.groupBy { it.groupTitle } }
        val selCat = if (groups.containsKey(savedCat)) savedCat else groups.keys.firstOrNull().orEmpty()
        val shown = if (tab == 2 && byCat) groups[selCat].orEmpty() else filtered
        Row(Modifier.fillMaxSize()) {
            if (tab == 2 && byCat) LazyColumn(Modifier.width(142.dp).fillMaxHeight().background(Color(0xFF181C24)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(groups.keys.toList()) { g ->
                    val cnt = groups[g]?.size ?: 0
                    Column(Modifier.fillMaxWidth().neo3d(selected = (g == selCat), radius = 12.dp).clip(RoundedCornerShape(12.dp))
                        .clickable { vm.setIptvSelectedCat(g) }.padding(10.dp)) {
                        Text(g, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("$cnt кан.", color = Color(0xFFD0D7DE), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (gridMode) LazyVerticalGrid(columns = GridCells.Adaptive(when (cardSize) { 1 -> 165.dp; 2 -> 215.dp; else -> 130.dp }), contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                items(shown, key = { it.id }) { ch ->
                    ChannelTile(ch, cardSize, myUrls.contains(ch.streamUrl), { vm.playChannel(ch, shown) }, { vm.toggleChannelFav(ch) }, { vm.toggleInMyPlaylist(ch) }, { editCh = ch })
                }
            } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown, key = { it.id }) { ch ->
                    ChannelRow(ch, cardSize, myUrls.contains(ch.streamUrl), { vm.playChannel(ch, shown) }, { vm.toggleChannelFav(ch) }, { vm.toggleInMyPlaylist(ch) }, { editCh = ch })
                }
            }
        }
    }
    if (showImport) ImportM3uDialog(srvUrl, { showImport = false }, { n, t -> vm.importM3uText(n, t); showImport = false },
        { n, u, srv -> vm.importM3uUrl(n, u, srv); showImport = false })
    editCh?.let { ch -> EditChannelDialog(ch, { editCh = null }, { vm.saveChannel(it); editCh = null }, { vm.deleteChannel(ch.id); editCh = null }) }
    if (showExport) ExportM3uDialog(channels, { showExport = false; saveM3u.launch("${curPl?.name ?: "playlist"}.m3u") }) { showExport = false }
    if (showManagePls) ManagePlaylistsDialog(playlists, selPlId, vm, { filePicker.launch(arrayOf("*/*")) }, { showImport = true }, { showManagePls = false })
}

@Composable
fun ChannelTile(ch: IptvChannel, sz: Int, inMy: Boolean, onPlay: () -> Unit, onFav: () -> Unit, onMy: () -> Unit, onEdit: () -> Unit) {
    val ico = when (sz) { 1 -> 54.dp; 2 -> 72.dp; else -> 40.dp }; val fnt = when (sz) { 1 -> 14.sp; 2 -> 16.sp; else -> 12.sp }
    val dot = when (ch.status) { ChannelStatus.ONLINE -> Color(0xFF00E676); ChannelStatus.OFFLINE -> Color(0xFFFF5252); else -> Color.Gray }
    Column(Modifier.neo3d(radius = 14.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onPlay).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (ch.logoUrl.isNotBlank()) AsyncImage(ch.logoUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.size(ico))
            else Box(Modifier.size(ico), contentAlignment = Alignment.Center) { Text(ch.name.take(1).uppercase(), color = Color(0xFF81D4FA), fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            IconButton(onClick = onFav, modifier = Modifier.size(26.dp)) { Icon(if (ch.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, null, tint = Color(0xFFFFD54F), modifier = Modifier.size(18.dp)) }
            IconButton(onClick = onMy, modifier = Modifier.size(26.dp)) { Icon(if (inMy) Icons.Default.PlaylistAddCheck else Icons.Default.PlaylistAdd, null, tint = if (inMy) Color(0xFF00E5FF) else Color.LightGray, modifier = Modifier.size(18.dp)) }
            IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.Edit, null, tint = Color.LightGray, modifier = Modifier.size(16.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(ch.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = fnt, lineHeight = (fnt.value + 4).sp)
    }
}

@Composable
fun ChannelRow(ch: IptvChannel, sz: Int, inMy: Boolean, onPlay: () -> Unit, onFav: () -> Unit, onMy: () -> Unit, onEdit: () -> Unit) {
    val pad = when (sz) { 1 -> 14.dp; 2 -> 18.dp; else -> 10.dp }; val ico = when (sz) { 1 -> 40.dp; 2 -> 56.dp; else -> 28.dp }; val fnt = when (sz) { 1 -> 16.sp; 2 -> 18.sp; else -> 14.sp }
    val dot = when (ch.status) { ChannelStatus.ONLINE -> Color(0xFF00E676); ChannelStatus.OFFLINE -> Color(0xFFFF5252); else -> Color.Gray }
    Row(Modifier.fillMaxWidth().neo3d(radius = 14.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onPlay).padding(pad), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).background(dot, CircleShape)); Spacer(Modifier.width(8.dp))
        if (ch.logoUrl.isNotBlank()) { AsyncImage(ch.logoUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.size(ico)); Spacer(Modifier.width(8.dp)) }
        Text(ch.name, color = Color.White, fontSize = fnt, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(ch.groupTitle, color = Color.Gray, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 8.dp))
        IconButton(onClick = onFav, modifier = Modifier.size(28.dp)) { Icon(if (ch.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, null, tint = Color(0xFFFFD54F)) }
        IconButton(onClick = onMy, modifier = Modifier.size(28.dp)) { Icon(if (inMy) Icons.Default.PlaylistAddCheck else Icons.Default.PlaylistAdd, null, tint = if (inMy) Color(0xFF00E5FF) else Color.LightGray) }
        IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Edit, null, tint = Color.LightGray) }
    }
}

@Composable
fun ImportM3uDialog(defSrv: String, onDismiss: () -> Unit, onText: (String, String) -> Unit, onUrl: (String, String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("Мой плейлист") }
    var url by remember { mutableStateOf(defSrv.ifBlank { "https://blik.lol/iptv.m3u" }) }
    var raw by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Загрузить / Вставить M3U") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true)
            OutlinedTextField(url, { url = it }, label = { Text("URL плейлиста (сервер)") }, singleLine = true)
            Button(onClick = { onUrl(name, url, true) }, modifier = Modifier.fillMaxWidth()) { Text("Загрузить по URL (автосервер)") }
            OutlinedTextField(raw, { raw = it }, label = { Text("Или вставьте текст #EXTM3U") }, maxLines = 4)
        }
    }, confirmButton = { Button(onClick = { if (raw.isNotBlank()) onText(name, raw) }) { Text("Импорт текста") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } })
}

@Composable
fun EditChannelDialog(ch: IptvChannel, onDismiss: () -> Unit, onSave: (IptvChannel) -> Unit, onDelete: () -> Unit) {
    var n by remember { mutableStateOf(ch.name) }
    var g by remember { mutableStateOf(ch.groupTitle) }
    var u by remember { mutableStateOf(ch.streamUrl) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (ch.id == 0L) "Новый канал" else "Редактировать канал") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(n, { n = it }, label = { Text("Название") }, singleLine = true)
            OutlinedTextField(g, { g = it }, label = { Text("Категория") }, singleLine = true)
            OutlinedTextField(u, { u = it }, label = { Text("URL потока") }, singleLine = true)
        }
    }, confirmButton = { Button(onClick = { if (n.isNotBlank() && u.isNotBlank()) onSave(ch.copy(name = n, groupTitle = g, streamUrl = u)) }) { Text("Сохранить") } },
        dismissButton = {
            Row {
                if (ch.id > 0) TextButton(onClick = onDelete) { Text("Удалить", color = Color.Red) }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        })
}

@Composable
fun ExportM3uDialog(channels: List<IptvChannel>, onSaveFile: () -> Unit, onDismiss: () -> Unit) {
    val clip = LocalClipboardManager.current
    val txt = remember(channels) { IptvManager.exportM3u(channels) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Экспорт M3U") }, text = {
        OutlinedTextField(txt, {}, readOnly = true, maxLines = 8)
    }, confirmButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onSaveFile) { Text("💾 В файл") }
            Button(onClick = { clip.setText(AnnotatedString(txt)); onDismiss() }) { Text("Копировать") }
        }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } })
}

@Composable
fun ManagePlaylistsDialog(pls: List<IptvPlaylist>, selId: Long, vm: MainViewModel, onPickFile: () -> Unit, onAddUrl: () -> Unit, onDismiss: () -> Unit) {
    var editPl by remember { mutableStateOf<IptvPlaylist?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Управление плейлистами") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { onDismiss(); onPickFile() }, modifier = Modifier.weight(1f)) { Text("📂 С файла") }
                Button(onClick = { onDismiss(); onAddUrl() }, modifier = Modifier.weight(1f)) { Text("🌐 URL/Текст") }
            }
            OutlinedButton(onClick = { vm.enableBuiltInPlaylist() }, modifier = Modifier.fillMaxWidth()) { Text("★ Включить встроенный blMEDIA ТВ") }
            OutlinedButton(onClick = { vm.syncServerPlaylist(); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("🌐 Загрузить с сервера blik.lol") }
            HorizontalDivider()
            pls.forEach { p ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (p.id == selId) Color(0xFF1A3A52) else Color(0xFF1E2430))
                    .clickable { vm.selectPlaylist(p.id); onDismiss() }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (p.isBuiltIn) "Встроенный" else p.url, color = Color.Gray, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                    if (p.isBuiltIn || p.url.startsWith("http", true)) IconButton(onClick = { vm.syncPlaylist(p) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Refresh, null, tint = Color(0xFF00E5FF)) }
                    IconButton(onClick = { editPl = p }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Edit, null, tint = Color.LightGray) }
                    if (!p.isBuiltIn && p.url != "my_playlist") IconButton(onClick = { vm.deletePlaylist(p.id) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF5252)) }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } })
    editPl?.let { p ->
        var n by remember { mutableStateOf(p.name) }; var u by remember { mutableStateOf(p.url) }; var au by remember { mutableStateOf(p.autoUpdate) }
        AlertDialog(onDismissRequest = { editPl = null }, title = { Text("Плейлист") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(n, { n = it }, label = { Text("Название") }, singleLine = true)
                if (!p.isBuiltIn) OutlinedTextField(u, { u = it }, label = { Text("URL") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(au, { au = it }); Text("Автообновление") }
            }
        }, confirmButton = { Button(onClick = { vm.updatePlaylistMeta(p.copy(name = n, url = u, autoUpdate = au)); editPl = null }) { Text("Сохранить") } })
    }
}
