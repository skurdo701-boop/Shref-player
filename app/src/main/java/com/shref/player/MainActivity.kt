package com.shref.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

data class AudioTrack(
    val title: String,
    val artist: String,
    val path: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ShrefPlayerApp(this)
        }
    }
}

fun isExcludedWhatsAppVoice(relativePath: String?, displayName: String, mimeType: String?): Boolean {
    val path = (relativePath ?: "").lowercase()
    val name = displayName.lowercase()

    val blockedPaths = listOf(
        "com.whatsapp/whatsapp/media/whatsapp voice notes",
        "whatsapp/media/whatsapp voice notes",
        "whatsapp audio/sent"
    )
    if (blockedPaths.any { path.contains(it) }) return true
    if (name.startsWith("ptt-")) return true
    if (name.startsWith("aud-") && path.contains("whatsapp")) return true
    if (mimeType?.contains("opus", ignoreCase = true) == true && path.contains("whatsapp")) return true
    return false
}

fun loadFilteredSongs(activity: ComponentActivity, includeWhatsAppVoice: Boolean): List<AudioTrack> {
    val result = mutableListOf<AudioTrack>()
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.MIME_TYPE,
        MediaStore.Audio.Media.RELATIVE_PATH
    )

    activity.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
        val relPathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)

        while (cursor.moveToNext()) {
            val relPath = cursor.getString(relPathCol)
            val name = cursor.getString(nameCol) ?: ""
            val mime = cursor.getString(mimeCol)

            if (!includeWhatsAppVoice && isExcludedWhatsAppVoice(relPath, name, mime)) {
                continue
            }

            result.add(
                AudioTrack(
                    title = cursor.getString(titleCol) ?: name,
                    artist = cursor.getString(artistCol) ?: "Unknown",
                    path = relPath ?: ""
                )
            )
        }
    }
    return result
}

@Composable
fun ShrefPlayerApp(activity: ComponentActivity) {
    var hasPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_MEDIA_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    var includeVoiceNotes by remember { mutableStateOf(false) }
    val songs = remember(hasPermission, includeVoiceNotes) {
        if (hasPermission) loadFilteredSongs(activity, includeVoiceNotes) else emptyList()
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1116)),
        color = Color(0xFF0E1116)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Shref Player",
                color = Color(0xFFE5A93C),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (includeVoiceNotes) "يعرض ملاحظات واتساب" else "ملاحظات واتساب مستبعدة",
                    color = Color(0xFFF3F4F6)
                )
                Switch(checked = includeVoiceNotes, onCheckedChange = { includeVoiceNotes = it })
            }

            if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = { launcher.launch(Manifest.permission.READ_MEDIA_AUDIO) }) {
                    Text("منح صلاحية قراءة الأغاني")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("عدد الملفات: ${songs.size}", color = Color(0xFF9CA3AF))
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn {
                items(songs) { track ->
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(track.title, color = Color.White, fontWeight = FontWeight.Medium)
                        Text(track.artist, color = Color(0xFF9CA3AF), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
