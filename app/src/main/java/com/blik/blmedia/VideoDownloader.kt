package com.blik.blmedia

import android.app.DownloadManager
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.widget.Toast
import kotlinx.coroutines.*
import okhttp3.Request
import java.io.File
import java.io.OutputStream
import java.net.URI

object VideoDownloader {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun download(ctx: Context, title: String, quality: String, rawUrl: String) {
        val cleanUrl = rawUrl.substringBefore("|")
        if (!cleanUrl.startsWith("http", true)) {
            Toast.makeText(ctx, "Нет прямой ссылки для скачивания", Toast.LENGTH_SHORT).show(); return
        }
        val safe = title.replace(Regex("""[^\w\sа-яА-ЯёЁіІїЇєЄ.-]"""), "_").take(50).trim()
        val baseName = "${safe}_$quality"
        if (!cleanUrl.contains(".m3u8", true)) {
            val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(cleanUrl))
                .setTitle("$title ($quality)").addRequestHeader("User-Agent", NetClient.UA)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "blMEDIA/$baseName.mp4")
            dm.enqueue(req)
            Toast.makeText(ctx, "Скачивание $quality начато (Downloads/blMEDIA)", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(ctx, "Скачивание HLS ($quality) начато...", Toast.LENGTH_SHORT).show()
        scope.launch {
            val ok = runCatching {
                var m3uUrl = cleanUrl
                var txt = NetClient.getText(m3uUrl) ?: return@runCatching false
                if (txt.contains("#EXT-X-STREAM-INF")) {
                    val sub = txt.lines().firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return@runCatching false
                    m3uUrl = URI(m3uUrl).resolve(sub.trim()).toString()
                    txt = NetClient.getText(m3uUrl) ?: return@runCatching false
                }
                val segs = txt.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { URI(m3uUrl).resolve(it.trim()).toString() }
                if (segs.isEmpty()) return@runCatching false
                openOut(ctx, "$baseName.ts")?.use { out ->
                    for (seg in segs) {
                        NetClient.mediaHttp.newCall(Request.Builder().url(seg).header("User-Agent", NetClient.UA).build()).execute().use { r ->
                            r.body?.byteStream()?.copyTo(out)
                        }
                    }
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                Toast.makeText(ctx, if (ok) "Сохранено: Downloads/blMEDIA/$baseName.ts" else "Ошибка скачивания", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openOut(ctx: Context, name: String): OutputStream? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/blMEDIA")
            }
            ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)?.let { ctx.contentResolver.openOutputStream(it) }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "blMEDIA").apply { mkdirs() }
            File(dir, name).outputStream()
        }
}
