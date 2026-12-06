package es.rubenseglop.videohunter

import android.annotation.SuppressLint
import android.os.Bundle
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.net.URLDecoder
import java.util.Locale
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { VideoHunterApp() } }
    }
}

@Composable
private fun VideoHunterApp() {
    val context = LocalContext.current
    var address by remember { mutableStateOf("https://www.google.com") }
    var page by remember { mutableStateOf("https://www.google.com") }
    var playing by remember { mutableStateOf<String?>(null) }
    val found = remember { mutableStateListOf<String>() }
    var tab by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBarVH(
                title = if (playing == null) "VideoHunter" else "Reproductor",
                onBack = { playing = null }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0; playing = null },
                    icon = { Icon(Icons.Default.Search, null) }, label = { Text("Navegador") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1; playing = null },
                    icon = { Icon(Icons.Default.PlayArrow, null) }, label = { Text("Detectados") })
            }
        }
    ) { padding ->
        if (playing != null) {
            VideoPlayer(url = playing!!, modifier = Modifier.padding(padding).fillMaxSize())
        } else if (tab == 0) {
            Column(Modifier.padding(padding).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = address, onValueChange = { address = it },
                        modifier = Modifier.weight(1f), singleLine = true,
                        label = { Text("Dirección web") }
                    )
                    IconButton(onClick = {
                        val target = normalizeWebAddress(address)
                        address = target
                        page = target
                    }) { Icon(Icons.Default.Search, "Ir") }
                }
                Browser(url = page, onUrl = { url ->
                    if (isMedia(url) && !found.contains(url)) found.add(0, url)
                }, modifier = Modifier.weight(1f))
            }
        } else {
            if (found.isEmpty()) {
                Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Todavía no se han detectado vídeos. Navega por una web con contenido multimedia.")
                }
            } else {
                LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                    items(found) { url ->
                        ListItem(
                            headlineContent = { Text(mediaName(url), maxLines = 2) },
                            supportingContent = { Text(url, maxLines = 2) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { playing = url }) {
                                        Icon(Icons.Default.PlayArrow, "Reproducir")
                                    }
                                    IconButton(onClick = {
                                        val result = enqueueMediaDownload(context, url, page)
                                        Toast.makeText(context, result, Toast.LENGTH_LONG).show()
                                    }) {
                                        Icon(Icons.Default.Download, "Descargar")
                                    }
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopAppBarVH(title: String, onBack: () -> Unit) {
    TopAppBar(title = { Text(title) }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Volver") }
    })
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(url: String, onUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AndroidView(modifier = modifier, factory = { ctx ->
        WebView(ctx).apply {
            addJavascriptInterface(object {
                @JavascriptInterface
                fun reportMedia(candidate: String) {
                    Handler(Looper.getMainLooper()).post { onUrl(candidate) }
                }
            }, "VideoHunterBridge")
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return handleNavigation(view, request.url.toString(), url, context)
                }

                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView, targetUrl: String): Boolean {
                    return handleNavigation(view, targetUrl, url, context)
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    request?.url?.toString()?.let(onUrl)
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    finishedUrl?.let(onUrl)
                    // Also inspect HTML5 video/source elements and resource URLs.
                    // Many sites (including social platforms) use opaque URLs without file extensions.
                    view?.evaluateJavascript("""
                        (function() {
                          const send = u => {
                            if (u && /^https?:/i.test(u)) {
                              try { VideoHunterBridge.reportMedia(u); } catch(e) {}
                            }
                          };
                          const scan = () => {
                            document.querySelectorAll('video, video source, source').forEach(e => {
                              send(e.currentSrc || e.src || e.getAttribute('src'));
                            });
                            try {
                              performance.getEntriesByType('resource').forEach(e => {
                                const u = e.name || '';
                                if (/\\.(mp4|m4v|mov|webm|m3u8|mpd)(?:[?#]|$)|videoplayback|\\/(?:video|manifest|playlist)(?:[/?._-]|$)/i.test(u)) send(u);
                              });
                            } catch(e) {}
                          };
                          scan();
                          if (!window.__videoHunterObserver) {
                            window.__videoHunterObserver = new MutationObserver(scan);
                            window.__videoHunterObserver.observe(document.documentElement, {childList:true,subtree:true,attributes:true});
                            setInterval(scan, 2500);
                          }
                        })();
                    """.trimIndent(), null)
                }
            }
            loadUrl(url)
        }
    }, update = { webView ->
        // Avoid reloading the page on every Compose recomposition (e.g. when a media URL is detected).
        if (webView.url != url) webView.loadUrl(url)
    })
}

private fun handleNavigation(
    view: WebView,
    target: String,
    originalPage: String,
    context: android.content.Context
): Boolean {
    val scheme = runCatching { android.net.Uri.parse(target).scheme?.lowercase(Locale.ROOT) }.getOrNull()
    if (scheme == "http" || scheme == "https") return false

    if (scheme == "fb") {
        // Facebook often redirects a Reel to fb://fullscreen_video/<id>.
        // This is an app-only deep link, not a web address. Cancel that navigation
        // so WebView stays on the HTTPS Reel instead of showing ERR_UNKNOWN_URL_SCHEME.
        val requestedId = runCatching {
            android.net.Uri.parse(originalPage).pathSegments.lastOrNull()
        }.getOrNull()
        val redirectId = runCatching {
            android.net.Uri.parse(target).pathSegments.lastOrNull()
        }.getOrNull()
        if (!requestedId.isNullOrBlank() && requestedId == redirectId) {
            Toast.makeText(context, "Manteniendo el vídeo en Facebook web", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Enlace interno de Facebook bloqueado; seguimos en el navegador", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    // Never pass unsupported schemes to WebView: they cause ERR_UNKNOWN_URL_SCHEME.
    Toast.makeText(context, "Este tipo de enlace no se puede abrir dentro del navegador", Toast.LENGTH_SHORT).show()
    return true
}

private fun normalizeWebAddress(input: String): String {
    val value = input.trim()
    if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
    return "https://$value"
}

@Composable
private fun VideoPlayer(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(modifier = modifier, factory = { ctx ->
        PlayerView(ctx).apply { this.player = player }
    }, update = { it.player = player })
}

private fun enqueueMediaDownload(
    context: android.content.Context,
    rawUrl: String,
    referer: String
): String {
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull()
        ?: return "Dirección de vídeo no válida"
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return "Solo se pueden descargar direcciones HTTP/HTTPS"
    val path = uri.lastPathSegment?.substringBefore('?').orEmpty()
    val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (extension !in setOf("mp4", "webm", "m4v", "mov", "mp3", "m4a")) {
        return "Este enlace no es un archivo directo compatible. HLS/DASH y vídeos protegidos necesitan otro sistema."
    }

    return runCatching {
        val request = DownloadManager.Request(uri)
            .setTitle(path.ifBlank { "VideoHunter" })
            .setDescription("Descargando con VideoHunter")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "VideoHunter_" + System.currentTimeMillis() + "_" + path.substringAfterLast('/')
            )
        CookieManager.getInstance().getCookie(rawUrl)?.takeIf { it.isNotBlank() }?.let {
            request.addRequestHeader("Cookie", it)
        }
        request.addRequestHeader("Referer", referer)
        request.addRequestHeader("User-Agent", WebSettings.getDefaultUserAgent(context))
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.enqueue(request)
        "Descarga iniciada. Puedes seguir el progreso en las notificaciones."
    }.getOrElse { "No se pudo iniciar la descarga: " + (it.message ?: "error desconocido") }
}

private fun isMedia(raw: String): Boolean {
    val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    val uri = runCatching { Uri.parse(decoded) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return false

    val pathAndQuery = (uri.encodedPath.orEmpty() + "?" + uri.encodedQuery.orEmpty())
        .lowercase(Locale.ROOT)
    val host = uri.host.orEmpty().lowercase(Locale.ROOT)

    // Direct files and adaptive-stream manifests.
    val extensions = listOf(".mp4", ".m3u8", ".mpd", ".webm", ".m4v", ".mov", ".mp3", ".m4a")
    if (extensions.any { pathAndQuery.contains(it) }) return true

    // Common media endpoints whose URLs deliberately have no file extension.
    return (host.endsWith("googlevideo.com") && pathAndQuery.contains("videoplayback")) ||
        pathAndQuery.contains("/videoplayback") ||
        pathAndQuery.contains("/video/") ||
        pathAndQuery.contains("mime=video") ||
        pathAndQuery.contains("content_type=video") ||
        pathAndQuery.contains("manifest") ||
        pathAndQuery.contains("playlist")
}

private fun mediaName(url: String): String =
    url.substringAfterLast('/').substringBefore('?').ifBlank { "Vídeo detectado" }
