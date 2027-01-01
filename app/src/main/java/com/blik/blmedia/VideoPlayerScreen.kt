package com.blik.blmedia

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.*
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

fun fmtTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0L) / 1000L)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@Composable
fun BufferingAnimation(label: String, pct: Int) {
    val inf = rememberInfiniteTransition(label = "buf")
    val rot1 by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "r1")
    val rot2 by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "r2")
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.background(Color(0xAA0C131D), RoundedCornerShape(18.dp)).padding(24.dp)) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().rotate(rot1)) {
                drawArc(Brush.sweepGradient(listOf(Color(0xFF00E5FF), Color.Transparent)), 0f, 270f, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            }
            Canvas(Modifier.size(42.dp).rotate(rot2)) {
                drawArc(Brush.sweepGradient(listOf(Color(0xFF2979FF), Color.Transparent)), 0f, 230f, false, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(if (pct in 1..99) "$label $pct%" else label, color = Color.White, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(req: PlayerPlayRequest, vm: MainViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current; val view = LocalView.current; val act = ctx as? Activity
    val defOrient by vm.defaultOrientation.collectAsState()
    val defQual by vm.defaultQuality.collectAsState()
    var orient by remember { mutableStateOf(defOrient) }
    var curIdx by remember(req) { mutableIntStateOf(req.currentIndex) }
    val curItem = req.queue.getOrNull(curIdx)
    val curKey = curItem?.mediaKey ?: req.mediaKey
    var webStream by remember(curKey) { mutableStateOf<String?>(null) }
    var webHdrs by remember(curKey) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var disableSniff by remember(curKey) { mutableStateOf(false) }
    var forceWeb by remember(curKey) { mutableStateOf(false) }
    var curQual by remember(curKey) { mutableStateOf(defQual) }
    var resumeSeekMs by remember(curKey) { mutableLongStateOf(0L) }
    var sniffQ by remember(webStream) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(webStream) { if (!webStream.isNullOrBlank()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sniffQ = VodProviders.parseHlsPublic(webStream!!) } }
    val qMap = sniffQ.ifEmpty { curItem?.qualities?.ifEmpty { null } ?: req.qualities }
    val playUrl = webStream ?: qMap[curQual] ?: curItem?.streamUrl?.ifBlank { null } ?: req.streamUrl
    val embedUrl = curItem?.embedUrl?.ifBlank { null } ?: req.embedUrl
    val curTitle = curItem?.title ?: req.title

    DisposableEffect(orient) {
        act?.requestedOrientation = when (orient) {
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        view.keepScreenOn = true
        val win = act?.window
        win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (win != null) WindowCompat.getInsetsController(win, view).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose {
            view.keepScreenOn = false
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if (win != null) WindowCompat.getInsetsController(win, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }
    if (playUrl.isBlank() && embedUrl.isNotBlank()) {
        WebViewEmbedPlayer(embedUrl, curTitle, disableSniff, { orient = OrientationMode.entries[(orient.ordinal + 1) % 3] }, { u, h -> webStream = u; webHdrs = h }, onClose)
        return
    }
    val cleanPair = remember(playUrl) {
        val i = playUrl.indexOf("|")
        if (i < 0) playUrl to emptyMap() else playUrl.substring(0, i) to playUrl.substring(i + 1).split("&").mapNotNull {
            val kv = it.split("=", limit = 2); if (kv.size == 2) kv[0].trim() to kv[1].trim() else null
        }.toMap()
    }
    val cleanUrl = cleanPair.first
    val okFactory = remember { OkHttpDataSource.Factory(NetClient.mediaHttp).setUserAgent(NetClient.UA) }
    val player = remember {
        val rf = DefaultRenderersFactory(ctx).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER).setEnableDecoderFallback(true)
        val ts = DefaultTrackSelector(ctx).apply { parameters = buildUponParameters().setAllowAudioMixedMimeTypeAdaptiveness(true).setAllowAudioMixedSampleRateAdaptiveness(true).setExceedAudioConstraintsIfNecessary(true).setMaxAudioChannelCount(2).setPreferredAudioMimeTypes(MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_OPUS).build() }
        ExoPlayer.Builder(ctx, rf).setTrackSelector(ts).setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, okFactory))).build().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true); playWhenReady = true }
    }
    val audioMgr = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val audioFx = remember { AudioFxController() }
    var showEq by remember { mutableStateOf(false) }
    var vol200 by remember { mutableIntStateOf(audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)) }
    var isBuffering by remember { mutableStateOf(true) }
    var bufPct by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var errText by remember { mutableStateOf<String?>(null) }
    var retriedHls by remember(cleanUrl) { mutableStateOf(false) }

    LaunchedEffect(playUrl) {
        errText = null; isBuffering = true
        okFactory.setDefaultRequestProperties(req.headers + cleanPair.second + webHdrs)
        val mh = when (curQual) { "360p" -> 360; "480p" -> 480; "720p" -> 720; else -> Int.MAX_VALUE }
        val mw = if (mh == Int.MAX_VALUE) Int.MAX_VALUE else mh * 16 / 9
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setMaxVideoSize(mw, mh).build()
        player.setMediaItem(MediaItem.fromUri(cleanUrl)); audioFx.attach(player.audioSessionId); player.prepare()
        val targetSeek = if (resumeSeekMs > 1000L) resumeSeekMs else vm.getSavedPos(curKey); resumeSeekMs = 0L; if (targetSeek > 3000L) player.seekTo(targetSeek)
    }
    DisposableEffect(player) {
        val lst = object : Player.Listener {
            override fun onPlaybackStateChanged(s: Int) { isBuffering = (s == Player.STATE_BUFFERING) }
            override fun onIsPlayingChanged(p: Boolean) { isPlaying = p }
            override fun onAudioSessionIdChanged(sid: Int) { audioFx.attach(sid) }
            override fun onPlayerError(e: PlaybackException) {
                if (!retriedHls && !cleanUrl.contains(".m3u8", true)) {
                    retriedHls = true
                    player.setMediaSource(HlsMediaSource.Factory(DefaultDataSource.Factory(ctx, okFactory)).createMediaSource(MediaItem.fromUri(cleanUrl)))
                    audioFx.attach(player.audioSessionId); player.prepare()
                } else { if (webStream != null && embedUrl.isNotBlank()) { webStream = null; disableSniff = true; forceWeb = true } else { errText = "${e.errorCodeName}: ${e.cause?.localizedMessage ?: e.localizedMessage}"; isBuffering = false } }
            }
        }
        player.addListener(lst)
        onDispose { vm.saveProgress(req.copy(mediaKey = curKey, streamUrl = playUrl, currentIndex = curIdx), player.currentPosition, player.duration); audioFx.release(); player.release() }
    }
    LaunchedEffect(curKey) {
        while (true) {
            posMs = player.currentPosition; durMs = player.duration.coerceAtLeast(0L); bufPct = player.bufferedPercentage
            if (isPlaying && durMs > 0) vm.saveProgress(req.copy(mediaKey = curKey, streamUrl = playUrl, currentIndex = curIdx), posMs, durMs)
            delay(1000L)
        }
    }
    var showHud by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    LaunchedEffect(showHud, isPlaying, locked) { if (showHud && isPlaying && !locked) { delay(2000L); showHud = false } }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var gestureHud by remember { mutableStateOf<String?>(null) }
    var showTracks by remember { mutableStateOf(false) }
    var showQualDlg by remember { mutableStateOf(false) }
    var showDlDlg by remember { mutableStateOf(false) }
    if (forceWeb && embedUrl.isNotBlank()) { WebViewEmbedPlayer(embedUrl, curTitle, disableSniff, { orient = OrientationMode.entries[(orient.ordinal + 1) % 3] }, { u, h -> webStream = u; webHdrs = h }, onClose); return }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(locked) {
        detectTapGestures(onTap = { showHud = !showHud }, onDoubleTap = { off ->
            if (!locked) {
                val d = if (off.x < size.width / 2f) -10_000L else 10_000L
                player.seekTo((player.currentPosition + d).coerceAtLeast(0L)); gestureHud = if (d > 0) "+10 сек" else "-10 сек"
            }
        })
    }.pointerInput(locked) {
        if (locked) return@pointerInput
        detectDragGestures(onDragEnd = { gestureHud = null }) { ch, drag ->
            ch.consume()
            if (kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y) * 1.4f && durMs > 0) {
                val t = (player.currentPosition + (drag.x * 120).toLong()).coerceIn(0L, durMs)
                player.seekTo(t); gestureHud = "⏩ ${fmtTime(t)}"
            } else if (ch.position.x < size.width / 2f) {
                val lp = act?.window?.attributes; val cb = (lp?.screenBrightness ?: 0.5f).let { if (it < 0f) 0.5f else it }
                val nb = (cb - drag.y / 600f).coerceIn(0.05f, 1f); if (lp != null) { lp.screenBrightness = nb; act.window.attributes = lp }
                gestureHud = "☀ ${(nb * 100).toInt()}%"
            } else {
                val mv = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val step = (-drag.y / 8f).toInt()
                if (step != 0) {
                    vol200 = (vol200 + step).coerceIn(0, 200)
                    if (vol200 <= 100) { audioFx.setBoost(0); audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, (vol200 * mv / 100).coerceIn(0, mv), 0) }
                    else { audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, mv, 0); audioFx.setBoost(vol200 - 100) }
                }
                gestureHud = if (vol200 > 100) "🔊 $vol200% (Усиление)" else "🔊 $vol200%"
            }
        }
    }) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = {
            PlayerView(it).apply { keepScreenOn = true; this.player = player; useController = false; this.resizeMode = resizeMode }
        }, update = { it.resizeMode = resizeMode })
        if (isBuffering) Box(Modifier.align(Alignment.Center)) { BufferingAnimation("Буферизация...", bufPct) }
        gestureHud?.let {
            Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center)
                .background(Color(0xAA000000), RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 10.dp))
        }
        errText?.let { err ->
            Column(Modifier.align(Alignment.Center).background(Color(0xCC1B1F26), RoundedCornerShape(14.dp)).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(err, color = Color(0xFFFF7675)); Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (embedUrl.isNotBlank()) Button(onClick = { player.pause(); forceWeb = true }) { Text("WebView") }
                    Button(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(playUrl))) }) { Text("Внешний плеер") }
                }
            }
        }
        if (showHud) {
            Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color(0x99000000)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(curTitle, color = Color.White, maxLines = 1)
                    Text("${orient.label} • ${req.subtitle}", color = Color(0xFFB0BEC5), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                if (!locked) {
                    TextButton(onClick = { showQualDlg = true }) { Text(curQual, color = Color(0xFF00E5FF)) }
                    IconButton(onClick = { showDlDlg = true }) { Icon(Icons.Default.Download, null, tint = Color.White) }
                    IconButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(Uri.parse(cleanUrl), "video/*") }) } }) { Icon(Icons.Default.OpenInNew, null, tint = Color.White) }
                    IconButton(onClick = { showEq = true }) { Icon(Icons.Default.GraphicEq, null, tint = Color(0xFF00E5FF)) }
                    IconButton(onClick = { showTracks = true }) { Icon(Icons.Default.Subtitles, null, tint = Color.White) }
                    IconButton(onClick = { resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT }) {
                        Icon(Icons.Default.AspectRatio, null, tint = Color.White)
                    }
                    IconButton(onClick = { orient = OrientationMode.entries[(orient.ordinal + 1) % 3] }) {
                        Icon(Icons.Default.ScreenRotation, null, tint = Color(0xFF00E5FF))
                    }
                }
                IconButton(onClick = { locked = !locked }) { Icon(if (locked) Icons.Default.Lock else Icons.Default.LockOpen, null, tint = Color.White) }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null, tint = Color.White) }
            }
            if (!locked) Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color(0xAA000000)).padding(10.dp)) {
                if (durMs > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtTime(posMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    Slider(value = posMs.toFloat(), onValueChange = { player.seekTo(it.toLong()) }, valueRange = 0f..durMs.toFloat().coerceAtLeast(1f), modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    Text(fmtTime(durMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (curIdx > 0) curIdx-- }, enabled = curIdx > 0) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White) }
                    IconButton(onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) }) { Icon(Icons.Default.Replay10, null, tint = Color.White) }
                    IconButton(onClick = { if (isPlaying) player.pause() else player.play() }, modifier = Modifier.size(52.dp).background(Color(0xFF0D5AA7), CircleShape)) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
                    }
                    IconButton(onClick = { player.seekTo(player.currentPosition + 10_000L) }) { Icon(Icons.Default.Forward10, null, tint = Color.White) }
                    IconButton(onClick = { if (curIdx < req.queue.lastIndex) curIdx++ }, enabled = curIdx < req.queue.lastIndex) { Icon(Icons.Default.SkipNext, null, tint = Color.White) }
                }
            }
        }
        if (showQualDlg) AlertDialog(onDismissRequest = { showQualDlg = false }, title = { Text("Качество видео") }, text = {
            Column {
                val opts = if (qMap.isNotEmpty()) qMap.keys.toList() else listOf("360p", "480p", "720p", "1080p", "Авто")
                opts.forEach { q ->
                    TextButton(onClick = {
                        resumeSeekMs = player.currentPosition; curQual = q; showQualDlg = false
                        val vg = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                        val tgtH = q.filter { it.isDigit() }.toIntOrNull()
                        if (qMap.isEmpty() && vg != null && tgtH != null) {
                            val idx = (0 until vg.length).minByOrNull { kotlin.math.abs(vg.getTrackFormat(it).height - tgtH) } ?: 0
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(vg.mediaTrackGroup, idx)).build()
                        } else if (q == "Авто") player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).clearVideoSizeConstraints().build()
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (q == curQual) "✓ $q" else q) }
                }
            }
        }, confirmButton = { TextButton(onClick = { showQualDlg = false }) { Text("Закрыть") } })
        if (showDlDlg) AlertDialog(onDismissRequest = { showDlDlg = false }, title = { Text("Скачать видео") }, text = {
            Column {
                val dlMap = qMap.ifEmpty { mapOf(curQual to cleanUrl) }
                dlMap.forEach { (q, u) ->
                    TextButton(onClick = { VideoDownloader.download(ctx, curTitle, q, u); showDlDlg = false }, modifier = Modifier.fillMaxWidth()) { Text("⬇ Скачать $q") }
                }
            }
        }, confirmButton = { TextButton(onClick = { showDlDlg = false }) { Text("Отмена") } })
        if (showEq) AlertDialog(onDismissRequest = { showEq = false }, title = { Text("Эквалайзер и Усиление") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Громкость: $vol200%", style = MaterialTheme.typography.labelLarge)
                Slider(value = vol200.toFloat(), onValueChange = { v ->
                    vol200 = v.toInt(); val mv = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    if (vol200 <= 100) { audioFx.setBoost(0); audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, vol200 * mv / 100, 0) }
                    else { audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, mv, 0); audioFx.setBoost(vol200 - 100) }
                }, valueRange = 0f..200f)
                val prs = remember(showEq) { audioFx.presets() }
                if (prs.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    prs.forEachIndexed { i, nm -> FilterChip(selected = false, onClick = { audioFx.usePreset(i) }, label = { Text(nm, maxLines = 1) }) }
                }
                val cnt = remember(showEq) { audioFx.bandCount() }; val rng = remember(showEq) { audioFx.bandRange() }
                for (b in 0 until cnt) {
                    var lvl by remember(showEq, b) { mutableFloatStateOf(audioFx.getBandLevel(b).toFloat()) }
                    Text("${audioFx.bandFreqHz(b)} Гц", style = MaterialTheme.typography.labelSmall)
                    Slider(value = lvl, onValueChange = { lvl = it; audioFx.setBandLevel(b, it.toInt().toShort()) }, valueRange = rng.first.toFloat()..rng.second.toFloat())
                }
                OutlinedButton(onClick = { audioFx.openSystemEq(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("Системный эквалайзер Android") }
            }
        }, confirmButton = { TextButton(onClick = { showEq = false }) { Text("Готово") } })
        if (showTracks) AlertDialog(onDismissRequest = { showTracks = false }, title = { Text("Аудио / Субтитры") }, text = {
            Column {
                player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO || it.type == C.TRACK_TYPE_TEXT }.forEachIndexed { idx, g ->
                    TextButton(onClick = {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().addOverride(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                        showTracks = false
                    }) { Text("${if (g.type == C.TRACK_TYPE_AUDIO) "Аудио" else "Субтитры"} #${idx + 1} (${g.getTrackFormat(0).language ?: "def"})") }
                }
            }
        }, confirmButton = { TextButton(onClick = { showTracks = false }) { Text("Закрыть") } })
    }
}
