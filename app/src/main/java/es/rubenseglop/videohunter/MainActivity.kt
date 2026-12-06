package es.rubenseglop.videohunter

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { VideoHunterApp() } }
    }
}

@Composable
private fun VideoHunterApp() {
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
                        val target = if (address.startsWith("http")) address else "https://$address"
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
                                IconButton(onClick = { playing = url }) {
                                    Icon(Icons.Default.PlayArrow, "Reproducir")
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
    AndroidView(modifier = modifier, factory = { context ->
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                    request?.url?.toString()?.let(onUrl)
                    return super.shouldInterceptRequest(view, request)
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    url?.let { onUrl(it) }
                }
            }
        }
    }, update = { it.loadUrl(url) })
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

private fun isMedia(raw: String): Boolean {
    val path = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).lowercase(Locale.ROOT)
    return listOf(".mp4", ".m3u8", ".mpd", ".webm", ".m4v", ".mov", ".mp3", ".m4a")
        .any { path.contains(it) } && (path.startsWith("http://") || path.startsWith("https://"))
}

private fun mediaName(url: String): String =
    url.substringAfterLast('/').substringBefore('?').ifBlank { "Vídeo detectado" }
