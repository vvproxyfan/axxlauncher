package app.olauncher.ui.coded

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import app.olauncher.BuildConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

class CodedHomeController(
    private val context: Context,
    private val webView: WebView,
    private val callbacks: CodedHomeBridge.Callbacks,
) {
    private val bridge = CodedHomeBridge(context, callbacks)
    private var lastLoadedAt = 0L
    private var threeFingerHoldPending = false
    private var threeFingerHoldTriggered = false
    private val openSettingsOnThreeFingerHold = Runnable {
        threeFingerHoldPending = false
        threeFingerHoldTriggered = true
        webView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        callbacks.openSettings()
    }

    init {
        CodedHomeStore.ensureSeeded(context)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        webView.setBackgroundColor(Color.TRANSPARENT)
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            mediaPlaybackRequiresUserGesture = true
        }
        webView.addJavascriptInterface(bridge, "AxxNative")
        webView.webViewClient = LocalClient()
        webView.setOnTouchListener { _, event ->
            handleThreeFingerHold(event)
            false
        }
        load()
    }

    fun resume() = webView.onResume()

    fun pause() {
        cancelThreeFingerHold()
        webView.onPause()
    }

    fun reloadIfChanged() {
        val modified = CodedHomeStore.indexFile(context).lastModified()
        if (modified != lastLoadedAt) load()
    }

    fun destroy() {
        cancelThreeFingerHold()
        webView.setOnTouchListener(null)
        webView.stopLoading()
        webView.removeJavascriptInterface("AxxNative")
        webView.webViewClient = WebViewClient()
        webView.destroy()
    }

    private fun handleThreeFingerHold(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                threeFingerHoldTriggered = false
                trackThreeFingerHold(event.pointerCount)
            }
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_MOVE -> trackThreeFingerHold(event.pointerCount)
            MotionEvent.ACTION_POINTER_UP -> trackThreeFingerHold(event.pointerCount - 1)
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> cancelThreeFingerHold()
        }
    }

    private fun trackThreeFingerHold(pointerCount: Int) {
        if (pointerCount < 3) {
            cancelThreeFingerHold()
            return
        }
        if (threeFingerHoldPending || threeFingerHoldTriggered) return
        threeFingerHoldPending = true
        webView.postDelayed(openSettingsOnThreeFingerHold, THREE_FINGER_HOLD_MS)
    }

    private fun cancelThreeFingerHold() {
        threeFingerHoldPending = false
        webView.removeCallbacks(openSettingsOnThreeFingerHold)
    }

    private fun load() {
        lastLoadedAt = CodedHomeStore.indexFile(context).lastModified()
        webView.loadUrl("https://$HOST/index.html")
    }

    private inner class LocalClient : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val uri = request.url
            if (uri.host == HOST) return serve(uri)
            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") return null
            return blocked()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (uri.host == HOST) return false
            if (uri.scheme == "http" || uri.scheme == "https") {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }
            return true
        }
    }

    private fun serve(uri: Uri): WebResourceResponse {
        var relative = Uri.decode(uri.path ?: "/").trimStart('/')
        if (relative.isBlank()) relative = "index.html"
        if (relative.contains("..") || relative.contains('\\')) return notFound()

        val root = CodedHomeStore.root(context).canonicalFile
        val file = File(root, relative).canonicalFile
        if (!file.path.startsWith(root.path)) return notFound()

        val mime = mimeFor(relative)
        val isText = mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")
        return try {
            if (relative.endsWith(".html", ignoreCase = true)) {
                val html = readAssetOrFile(relative, file) ?: return notFound()
                val body = injectApi(html).toByteArray(Charsets.UTF_8)
                response(mime, isText, body.inputStream())
            } else {
                val stream = openAssetOrFile(relative, file) ?: return notFound()
                response(mime, isText, stream)
            }
        } catch (e: Exception) {
            notFound()
        }
    }

    private fun readAssetOrFile(relative: String, file: File): String? {
        if (file.exists()) return file.readText()
        return runCatching {
            context.assets.open("coded-home/$relative").bufferedReader().use { it.readText() }
        }.getOrNull()
    }

    private fun openAssetOrFile(relative: String, file: File): InputStream? {
        if (file.exists()) return FileInputStream(file)
        return runCatching { context.assets.open("coded-home/$relative") }.getOrNull()
    }

    private fun response(mime: String, isText: Boolean, stream: InputStream): WebResourceResponse {
        return WebResourceResponse(
            mime,
            if (isText) "UTF-8" else null,
            stream,
        ).apply {
            setResponseHeaders(mapOf("Cache-Control" to "no-store"))
        }
    }

    private fun blocked(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Blocked",
            emptyMap(),
            "Blocked".byteInputStream(),
        )
    }

    private fun notFound(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            404,
            "Not Found",
            emptyMap(),
            "Not Found".byteInputStream(),
        )
    }

    private fun injectApi(html: String): String {
        val script = "<script>$API_WRAPPER</script>"
        val head = html.indexOf("</head>", ignoreCase = true)
        if (head >= 0) return html.substring(0, head) + script + html.substring(head)
        val htmlTag = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).find(html)
        if (htmlTag != null) {
            val end = htmlTag.range.last + 1
            return html.substring(0, end) + script + html.substring(end)
        }
        return script + html
    }

    private fun mimeFor(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "glb" -> "model/gltf-binary"
        "gltf" -> "model/gltf+json"
        "bin" -> "application/octet-stream"
        "ktx2" -> "image/ktx2"
        "hdr" -> "image/vnd.radiance"
        else -> "application/octet-stream"
    }

    companion object {
        private const val HOST = "axx.local"
        private const val THREE_FINGER_HOLD_MS = 1_200L

        private val API_WRAPPER = """
            (function () {
              if (!window.AxxNative) return;
              var native = window.AxxNative;
              function parse(value, fallback) {
                try { return JSON.parse(value); } catch (error) { return fallback; }
              }
              var api = {
                get version() { return native.version(); },
                state: function () { return parse(native.state(), {}); },
                apps: function () { return parse(native.apps(), []); },
                launch: function (packageName) { return native.launchApp(String(packageName)); },
                toast: function (message) { native.toast(String(message)); },
                openApps: function () { native.openApps(); },
                openSettings: function () { native.openSettings(); },
                lock: function () { native.lock(); },
                openUrl: function (url) { return native.openUrl(String(url)); },
                data: {
                  get: function (key) {
                    var value = native.dataGet(String(key));
                    return value === undefined ? null : value;
                  },
                  set: function (key, value) { native.dataSet(String(key), String(value)); }
                },
                watch: function (callback, interval) {
                  var ms = Math.max(250, Number(interval) || 1000);
                  function tick() {
                    try { callback(api.state()); } catch (error) { console.error(error); }
                  }
                  tick();
                  return setInterval(tick, ms);
                }
              };
              window.Axx = Object.assign(window.Axx || {}, api);
              try {
                var initial = api.state();
                if (initial.accent) document.documentElement.style.setProperty('--axx-accent', initial.accent);
                if (initial.accentSoft) document.documentElement.style.setProperty('--axx-accent-soft', initial.accentSoft);
                if (initial.background) document.documentElement.style.setProperty('--axx-background', initial.background);
              } catch (error) {}
              document.documentElement.classList.add('axx-ready');
              window.dispatchEvent(new Event('axxready'));
            })();
        """.trimIndent()
    }
}
