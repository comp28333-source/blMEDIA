package com.blik.blmedia

import android.content.Intent
import android.net.Uri
import android.os.*
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

enum class AppScreen { HOME, CATALOG, DETAILS, IPTV, FAVORITES, HISTORY, SEARCH, SETTINGS }

class MainActivity : AppCompatActivity() {
    private val vm: MainViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Looper.myQueue().addIdleHandler { runCatching { WebView(applicationContext).destroy() }; false }
        handleIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF00B8FF), secondary = Color(0xFF1E88E5), background = Color(0xFF0D1118), surface = Color(0xFF151C28), onBackground = Color.White, onSurface = Color.White)) {
                BlMediaAppRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = intent.data ?: intent.getParcelableExtra(Intent.EXTRA_STREAM)
        val txt = intent.getStringExtra(Intent.EXTRA_TEXT)
        val raw = uri?.toString() ?: txt?.trim()?.takeIf { it.startsWith("http") } ?: return
        if (raw.endsWith(".m3u", true)) {
            val body = runCatching { contentResolver.openInputStream(Uri.parse(raw))?.bufferedReader()?.readText() }.getOrNull()
            if (!body.isNullOrBlank()) vm.importM3uText("Внешний M3U", body) else vm.importM3uUrl("Внешний M3U", raw)
        } else {
            vm.playExternal(raw, uri?.lastPathSegment ?: "Видеопоток")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlMediaAppRoot(vm: MainViewModel) {
    val services by vm.services.collectAsState()
    val playerReq by vm.activePlayer.collectAsState()
    val appOrient by vm.appOrientation.collectAsState()
    val toastMsg by vm.toastMsg.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var screen by remember { mutableStateOf(AppScreen.HOME) }
    var activeService by remember { mutableStateOf(services.first()) }
    var prevScreen by remember { mutableStateOf(AppScreen.HOME) }
    var showAddDlg by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(appOrient, playerReq) {
        if (playerReq == null) (ctx as? android.app.Activity)?.requestedOrientation = when (appOrient) {
            OrientationMode.LANDSCAPE -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationMode.AUTO -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }
    LaunchedEffect(toastMsg) {
        toastMsg?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.toastMsg.value = null }
    }
    BackHandler(enabled = playerReq != null || screen != AppScreen.HOME) {
        if (playerReq != null) vm.closePlayer()
        else if (screen == AppScreen.DETAILS) screen = prevScreen
        else screen = AppScreen.HOME
    }
    Box(Modifier.fillMaxSize()) {
    ModalNavigationDrawer(drawerState = drawerState, drawerContent = {
        ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
            Column(Modifier.fillMaxWidth().background(BlBlue).padding(18.dp)) {
                Text("blMEDIA", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("VOD + IPTV Плеер", color = Color(0xFFB3E5FC), style = MaterialTheme.typography.bodySmall)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NavigationDrawerItem(label = { Text("ОБЗОР") }, selected = screen == AppScreen.HOME,
                    icon = { Icon(Icons.Default.GridView, null) }, onClick = { screen = AppScreen.HOME; scope.launch { drawerState.close() } })
                NavigationDrawerItem(label = { Text("ИЗБРАННОЕ") }, selected = screen == AppScreen.FAVORITES,
                    icon = { Icon(Icons.Default.Bookmarks, null) }, onClick = { screen = AppScreen.FAVORITES; scope.launch { drawerState.close() } })
                NavigationDrawerItem(label = { Text("ИСТОРИЯ") }, selected = screen == AppScreen.HISTORY,
                    icon = { Icon(Icons.Default.History, null) }, onClick = { screen = AppScreen.HISTORY; scope.launch { drawerState.close() } })
                NavigationDrawerItem(label = { Text("IPTV ТВ") }, selected = screen == AppScreen.IPTV,
                    icon = { Icon(Icons.Default.LiveTv, null) }, onClick = { screen = AppScreen.IPTV; scope.launch { drawerState.close() } })
                HorizontalDivider()
                Text("ВИДЕОСЕРВИСЫ", style = MaterialTheme.typography.labelSmall, color = Color.Gray, modifier = Modifier.padding(14.dp, 8.dp))
                services.filter { it.enabled }.forEach { s ->
                    NavigationDrawerItem(label = { Text("${s.name} (${s.langTag})") }, selected = screen == AppScreen.CATALOG && activeService.id == s.id,
                        icon = { Icon(Icons.Default.Movie, null) }, onClick = { activeService = s; screen = AppScreen.CATALOG; scope.launch { drawerState.close() } })
                }
                HorizontalDivider()
                NavigationDrawerItem(label = { Text("НАСТРОЙКИ") }, selected = screen == AppScreen.SETTINGS,
                    icon = { Icon(Icons.Default.Settings, null) }, onClick = { screen = AppScreen.SETTINGS; scope.launch { drawerState.close() } })
            }
        }
    }) {
        Scaffold(topBar = {
            if (screen != AppScreen.DETAILS && screen != AppScreen.IPTV) TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BlBlue, titleContentColor = Color.White, navigationIconContentColor = Color.White, actionIconContentColor = Color.White),
                navigationIcon = {
                    IconButton(onClick = { if (screen == AppScreen.HOME) scope.launch { drawerState.open() } else screen = AppScreen.HOME }) {
                        Icon(if (screen == AppScreen.HOME) Icons.Default.Menu else Icons.Default.ArrowBack, null)
                    }
                },
                title = {
                    val t = when (screen) {
                        AppScreen.CATALOG -> activeService.name; AppScreen.FAVORITES -> "Избранное"
                        AppScreen.HISTORY -> "История"; AppScreen.SEARCH -> "Поиск"
                        AppScreen.SETTINGS -> "Настройки"; else -> "blMEDIA"
                    }
                    Text(t, fontWeight = FontWeight.SemiBold)
                },
                actions = {
                    IconButton(onClick = { screen = AppScreen.SEARCH }) { Icon(Icons.Default.Search, null) }
                    IconButton(onClick = { showAddDlg = true }) { Icon(Icons.Default.AddCircleOutline, null) }
                    Box {
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null) }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(text = { Text("IPTV ТВ") }, onClick = { showMenu = false; screen = AppScreen.IPTV })
                            DropdownMenuItem(text = { Text("Обновить blik.lol/iptv.m3u") }, onClick = { showMenu = false; vm.syncServerPlaylist(); screen = AppScreen.IPTV })
                            DropdownMenuItem(text = { Text("Настройки") }, onClick = { showMenu = false; screen = AppScreen.SETTINGS })
                        }
                    }
                }
            )
        }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                when (screen) {
                    AppScreen.HOME -> HomeGridScreen(services, { id, d -> vm.moveHomeService(id, d) }, { vm.toggleServicePinned(it) }, { showAddDlg = true }, { activeService = it; screen = AppScreen.CATALOG }, { screen = AppScreen.IPTV },
                        { screen = AppScreen.FAVORITES }, { screen = AppScreen.HISTORY }, { screen = AppScreen.SETTINGS })
                    AppScreen.CATALOG -> CatalogServiceScreen(activeService, vm) { prevScreen = AppScreen.CATALOG; vm.openDetails(it); screen = AppScreen.DETAILS }
                    AppScreen.DETAILS -> DetailsScreen(vm) { screen = prevScreen }
                    AppScreen.IPTV -> IptvScreen(vm) { screen = AppScreen.HOME }
                    AppScreen.SETTINGS -> SettingsScreen(vm)
                    AppScreen.FAVORITES -> {
                        val favs by vm.vodFavorites.collectAsState()
                        LazyVerticalGrid(GridCells.Adaptive(130.dp), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(favs) { VodPosterCard(it, Modifier.fillMaxWidth()) { prevScreen = AppScreen.FAVORITES; vm.openDetails(it); screen = AppScreen.DETAILS } }
                        }
                    }
                    AppScreen.HISTORY -> {
                        val hist by vm.history.collectAsState()
                        LazyColumn(Modifier.fillMaxSize()) {
                            item { TextButton(onClick = { vm.clearHistory() }) { Text("Очистить историю") } }
                            items(hist) { h ->
                                ListItem(headlineContent = { Text(h.title) },
                                    supportingContent = { Text("${h.subtitle} • Позиция: ${fmtTime(h.positionMs)}") },
                                    modifier = Modifier.clickable { if (h.streamUrl.isNotBlank()) vm.playExternal(h.streamUrl, h.title) })
                                HorizontalDivider()
                            }
                        }
                    }
                    AppScreen.SEARCH -> {
                        var q by remember { mutableStateOf("") }; val res by vm.searchResults.collectAsState(); val ld by vm.catalogLoading.collectAsState()
                        Column(Modifier.fillMaxSize().padding(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(q, { q = it }, label = { Text("Поиск по каталогам...") }, singleLine = true, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(6.dp)); Button(onClick = { vm.searchVod(q) }) { Text("Найти") }
                            }
                            if (ld) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                            LazyVerticalGrid(GridCells.Adaptive(130.dp), contentPadding = PaddingValues(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(res) { VodPosterCard(it, Modifier.fillMaxWidth()) { prevScreen = AppScreen.SEARCH; vm.openDetails(it); screen = AppScreen.DETAILS } }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAddDlg) AlertDialog(onDismissRequest = { showAddDlg = false }, title = { Text("Добавить обзор сервиса") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            services.filter { it.enabled && !it.pinnedOnHome }.forEach { s ->
                TextButton(onClick = { vm.toggleServicePinned(s.id); showAddDlg = false }, modifier = Modifier.fillMaxWidth()) { Text("${s.name} (${s.langTag})") }
            }
        }
    }, confirmButton = { TextButton(onClick = { showAddDlg = false }) { Text("Закрыть") } })
    playerReq?.let { VideoPlayerScreen(it, vm) { vm.closePlayer() } }
    }
}
