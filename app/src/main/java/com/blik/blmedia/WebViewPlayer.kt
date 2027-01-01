package com.blik.blmedia

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewEmbedPlayer(url: String, title: String, disableSniff: Boolean = false, onToggleOrientation: () -> Unit, onFoundStream: (String, Map<String, String>) -> Unit = { _, _ -> }, onClose: () -> Unit) {
    var switched by remember { mutableStateOf(disableSniff) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
            WebView(ctx).apply {
                keepScreenOn = true
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                val wv = this; CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(wv, true) }
                settings.apply {
                    javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true
                    loadWithOverviewMode = true; mediaPlaybackRequiresUserGesture = false; userAgentString = NetClient.UA
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW; safeBrowsingEnabled = false
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): WebResourceResponse? {
                        val u = r?.url?.toString().orEmpty()
                        if (!switched && (u.contains(".m3u8", true) || u.contains(".mp4", true)) && !u.contains(".js", true)) {
                            switched = true
                            val ck = CookieManager.getInstance().getCookie(u) ?: CookieManager.getInstance().getCookie(url).orEmpty()
                            val hdrs = buildMap { put("Referer", url); if (ck.isNotBlank()) put("Cookie", ck) }
                            v?.post { onFoundStream(u, hdrs) }
                        }
                        return super.shouldInterceptRequest(v, r)
                    }
                    override fun onPageFinished(v: WebView?, u: String?) {
                        if (u?.contains("filmix", true) == true) {
                            v?.evaluateJavascript("(function(){var s=document.createElement('style');s.innerHTML='header,.header,.breadcrumbs,.topmenu,.comments,.footer,.sidebar,#top{display:none!important;}';document.head.appendChild(s);var p=document.querySelector('.players,#player');if(p)p.scrollIntoView();})()", null)
                        }
                    }
                    override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?): Boolean {
                        val u = r?.url?.toString().orEmpty(); return !(u.startsWith("http://") || u.startsWith("https://"))
                    }
                }
                loadUrl(url, mapOf("Referer" to "https://filmix.my/"))
            }
        })
        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color(0x99000000)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
            IconButton(onClick = onToggleOrientation) { Icon(Icons.Default.ScreenRotation, null, tint = Color(0xFF00E5FF)) }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, null, tint = Color.White) }
        }
    }
}
