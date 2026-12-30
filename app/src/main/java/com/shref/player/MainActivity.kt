package com.shref.player

import android.Manifest
import android.app.DownloadManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri,
    val path: String
)

class MainActivity : ComponentActivity() {
    private var exoPlayer: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exoPlayer = ExoPlayer.Builder(this).build()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ShrefPlayerApp(player = exoPlayer!!)
            }
        }
    }

    override fun onDestroy() {
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShrefPlayerApp(player: ExoPlayer) {
    val context = LocalContext.current
    var excludeWhatsApp by remember { mutableStateOf(true) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var currentIndex by remember { mutableIntStateOf(-1) }
    var isPlaying by remember { mutableStateOf(false) }
    var showFullPlayer by remember { mutableStateOf(false) }
    var accentColor by remember { mutableStateOf(Color(0xFF1E293B)) }
    var downloadUrl by remember { mutableStateOf("") }
    var permissionGranted by remember { mutableStateOf(hasAudioPermission(context)) }

    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
    }

    LaunchedEffect(Unit) {
        if (!permissionGranted) {
            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            permissionLauncher.launch(perm)
        }
    }

    LaunchedEffect(excludeWhatsApp, permissionGranted) {
        tracks = if (permissionGranted) loadAudioTracks(context, excludeWhatsApp) else emptyList()
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = player.currentMediaItemIndex
                if (idx in tracks.indices) {
                    currentIndex = idx
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(isPlaying, currentIndex) {
        while (isPlaying) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(500)
        }
    }

    LaunchedEffect(currentIndex, tracks) {
        if (currentIndex in tracks.indices) {
            val track = tracks[currentIndex]
            accentColor = withContext(Dispatchers.IO) {
                extractDominantColor(context, track.uri)
            }
        }
    }

    fun playTrackAt(index: Int) {
        if (tracks.isEmpty() || index !in tracks.indices) return
        currentIndex = index
        val mediaItems = tracks.map { MediaItem.fromUri(it.uri) }
        player.setMediaItems(mediaItems, index, 0L)
        player.prepare()
        player.play()
    }

    val currentTrack = tracks.getOrNull(currentIndex)

    Scaffold(
        containerColor = Color(0xFF090B10),
        topBar = {
            TopAppBar(
                title = { Text("Shref Player", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0E1118))
            )
        },
        bottomBar = {
            Column(modifier = Modifier.background(Color(0xFF0E1118))) {
                if (currentTrack != null) {
                    MiniPlayerBar(
                        track = currentTrack,
                        isPlaying = isPlaying,
                        accentColor = accentColor,
                        onOpenFull = { showFullPlayer = true },
                        onTogglePlay = {
                            if (player.isPlaying) player.pause() else player.play()
                        },
                        onNext = {
                            if (tracks.isNotEmpty()) playTrackAt((currentIndex + 1) % tracks.size)
                        }
                    )
                }
                NavigationBar(containerColor = Color(0xFF0E1118)) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                        label = { Text("المكتبة") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Download, contentDescription = null) },
                        label = { Text("التحميل") }
                    )
                }
            }
        }
    ) { padding ->
        if (selectedTab == 0) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("استبعاد صوتيات واتساب", color = Color.LightGray)
                    Switch(checked = excludeWhatsApp, onCheckedChange = { excludeWhatsApp = it })
                }

                if (!permissionGranted) {
                    Button(
                        onClick = {
                            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Manifest.permission.READ_MEDIA_AUDIO
                            } else {
                                Manifest.permission.READ_EXTERNAL_STORAGE
                            }
                            permissionLauncher.launch(perm)
                        },
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        Text("منح صلاحية قراءة الأغاني")
                    }
                }

                Text(
                    text = "عدد الملفات: ${tracks.size}",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(tracks) { index, track ->
                        val active = index == currentIndex
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) Color(0xFF1B2436) else Color(0xFF141821)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { playTrackAt(index) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = track.title,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    text = track.artist,
                                    color = Color.Gray,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else {
            DownloadTab(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                url = downloadUrl,
                onUrlChange = { downloadUrl = it },
                onStartDownload = { rawUrl ->
                    startDirectDownload(context, rawUrl.trim())
                }
            )
        }
    }

    if (showFullPlayer && currentTrack != null) {
        FullPlayerSheet(
            track = currentTrack,
            isPlaying = isPlaying,
            accentColor = accentColor,
            positionMs = positionMs,
            durationMs = durationMs,
            onDismiss = { showFullPlayer = false },
            onSeek = { player.seekTo(it) },
            onTogglePlay = { if (player.isPlaying) player.pause() else player.play() },
            onPrev = {
                if (tracks.isNotEmpty()) {
                    val prev = if (currentIndex - 1 < 0) tracks.lastIndex else currentIndex - 1
                    playTrackAt(prev)
                }
            },
            onNext = {
                if (tracks.isNotEmpty()) playTrackAt((currentIndex + 1) % tracks.size)
            }
        )
    }
}

private fun hasAudioPermission(context: Context): Boolean {
    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun MiniPlayerBar(
    track: AudioTrack,
    isPlaying: Boolean,
    accentColor: Color,
    onOpenFull: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(listOf(accentColor.copy(alpha = 0.55f), Color(0xFF151924)))
            )
            .clickable(onClick = onOpenFull)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Color.LightGray, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        IconButton(onClick = onTogglePlay) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color.White
            )
        }
        IconButton(onClick = onNext) {
            Icon(Icons.Default.SkipNext, contentDescription = null, tint = Color.White)
        }
    }
}

@Composable
private fun FullPlayerSheet(
    track: AudioTrack,
    isPlaying: Boolean,
    accentColor: Color,
    positionMs: Long,
    durationMs: Long,
    onDismiss: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(accentColor, Color(0xFF090B10))))
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = Color.White)
                }
            }

            Box(
                modifier = Modifier
                    .size(240.dp)
                    .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(96.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    track.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(track.artist, color = Color.LightGray)
                Spacer(Modifier.height(20.dp))

                val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
                Slider(
                    value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L)).toFloat(),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..safeDuration
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onPrev, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    FilledIconButton(onClick = onTogglePlay, modifier = Modifier.size(72.dp)) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTab(
    modifier: Modifier,
    url: String,
    onUrlChange: (String) -> Unit,
    onStartDownload: (String) -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("تحميل الوسائط", style = MaterialTheme.typography.titleMedium, color = Color.White)
        OutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            label = { Text("الصق رابط ملف مباشر (MP3 / MP4)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onStartDownload(url) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Download, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("بدء التحميل")
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF141821))) {
            Text(
                text = "ملاحظة: التحميل المباشر يعمل مع الروابط المباشرة للملفات. روابط يوتيوب وتيك توك المحمية تحتاج أداة خارجية مثل yt-dlp أو خدمة وسيطة لاستخراج الرابط.",
                color = Color.LightGray,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

private fun startDirectDownload(context: Context, rawUrl: String) {
    if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
        Toast.makeText(context, "أدخل رابطاً صحيحاً يبدأ بـ http أو https", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = Uri.parse(rawUrl)
        val fileName = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "media_${System.currentTimeMillis()}"
        val request = DownloadManager.Request(uri)
            .setTitle(fileName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "ShrefPlayer/$fileName")
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(request)
        Toast.makeText(context, "بدأ التحميل إلى Downloads/ShrefPlayer", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(context, "تعذر بدء التحميل: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
    }
}

private fun extractDominantColor(context: Context, uri: Uri): Color {
    return try {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(context, uri)
        val bytes = retriever.embeddedPicture
        retriever.release()
        if (bytes != null) {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val palette = Palette.from(bitmap).generate()
            val rgb = palette.dominantSwatch?.rgb ?: palette.vibrantSwatch?.rgb
            if (rgb != null) Color(rgb) else Color(0xFF1E293B)
        } else {
            Color(0xFF1E293B)
        }
    } catch (_: Exception) {
        Color(0xFF1E293B)
    }
}

private suspend fun loadAudioTracks(context: Context, excludeWhatsApp: Boolean): List<AudioTrack> =
    withContext(Dispatchers.IO) {
        val result = mutableListOf<AudioTrack>()
        val collection = MediaStore.Audio.Media.EXTERNAL_
