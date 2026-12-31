package com.blik.blmedia

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume

object WebExtractor {
    private val cookies = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun clearCookies() { cookies.clear(); CookieManager.getInstance().removeAllCookies(null) }
    fun getCookie(url: String): String = cookies[Regex("^https?://[^/]+").find(url)?.value.orEmpty()].orEmpty()
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchHtml(ctx: Context, url: String, timeoutMs: Long = 10_000L): String? = withTimeoutOrNull(timeoutMs) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val wv = WebView(ctx.applicationContext)
                wv.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = NetClient.UA; loadsImagesAutomatically = false }
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView?, u: String?) {
                        fun poll(tries: Int) {
                            Handler(Looper.getMainLooper()).postDelayed({
                                v?.evaluateJavascript("(function(){return document.documentElement.outerHTML;})()") { raw ->
                                    val clean = raw?.let { runCatching { VodProviders.json.parseToJsonElement(it).let { el -> (el as? kotlinx.serialization.json.JsonPrimitive)?.content } }.getOrNull() }
                                    if (clean != null && (clean.contains("within.website") || clean.contains("не бот") || clean.contains("Just a moment")) && tries > 0) poll(tries - 1)
                                    else { val host = Regex("^https?://[^/]+").find(u ?: url)?.value; if (host != null) CookieManager.getInstance().getCookie(host)?.let { cookies[host] = it }
                                    if (cont.isActive) cont.resume(clean); wv.destroy() }
                                }
                            }, 900L)
                        }
                        poll(12)
                    }
                }
                cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { wv.destroy() } }
                wv.loadUrl(url)
            }
        }
    }


    suspend fun postInWebView(ctx: Context, pageUrl: String, postUrl: String, body: String): String? = withTimeoutOrNull(14_000L) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val wv = WebView(ctx.applicationContext)
                wv.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; userAgentString = NetClient.UA; loadsImagesAutomatically = false }
                var sent = false
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView?, u: String?) {
                        fun tick(tries: Int) {
                            Handler(Looper.getMainLooper()).postDelayed({
                                v?.evaluateJavascript("(function(){return document.body?document.body.innerHTML:'';})()") { raw ->
                                    if (raw != null && (raw.contains("within.website") || raw.contains("не бот")) && tries > 0) tick(tries - 1)
                                    else if (!sent) {
                                        sent = true
                                        val js = "window.__r=null;fetch('$postUrl',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded','X-Requested-With':'XMLHttpRequest'},body:'$body'}).then(r=>r.text()).then(t=>{window.__r=t;}).catch(()=>{window.__r='';});"
                                        v?.evaluateJavascript(js, null)
                                        fun waitRes(n: Int) {
                                            Handler(Looper.getMainLooper()).postDelayed({
                                                v?.evaluateJavascript("(function(){return window.__r;})()") { res ->
                                                    val clean = res?.takeIf { it != "null" }?.let { runCatching { VodProviders.json.parseToJsonElement(it).let { el -> (el as? kotlinx.serialization.json.JsonPrimitive)?.content } }.getOrNull() }
                                                    if (clean != null || n <= 0) { val host = Regex("^https?://[^/]+").find(u ?: pageUrl)?.value; if (host != null) CookieManager.getInstance().getCookie(host)?.let { cookies[host] = it }
                                    if (cont.isActive) cont.resume(clean); wv.destroy() } else waitRes(n - 1)
                                                }
                                            }, 350L)
                                        }
                                        waitRes(10)
                                    }
                                }
                            }, 800L)
                        }
                        tick(8)
                    }
                }
                cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { wv.destroy() } }
                wv.loadUrl(pageUrl)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniffStream(ctx: Context, url: String, timeoutMs: Long = 11_000L): String? = withTimeoutOrNull(timeoutMs) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val wv = WebView(ctx.applicationContext)
                wv.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false; userAgentString = NetClient.UA }
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): WebResourceResponse? {
                        val u = r?.url?.toString().orEmpty()
                        if ((u.contains(".m3u8", true) || u.contains(".mp4", true)) && !u.contains(".js", true) && !u.contains("poster", true)) {
                            if (cont.isActive) { cont.resume(u); Handler(Looper.getMainLooper()).post { wv.destroy() } }
                        }
                        return super.shouldInterceptRequest(v, r)
                    }
                    override fun onPageFinished(v: WebView?, u: String?) {
                        v?.evaluateJavascript("setTimeout(function(){var b=document.querySelector('.play,.pjs-play,[data-play],video');if(b)b.click();},500);", null)
                    }
                }
                cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { wv.destroy() } }
                wv.loadUrl(url)
            }
        }
    }
}
