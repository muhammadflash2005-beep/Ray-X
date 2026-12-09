package com.rayx

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Size
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SharedRayXFile(val uri: Uri, val name: String, val size: Long, val mime: String)

fun extractRayXSharedUris(intent: Intent?): List<Uri> {
    if (intent == null) return emptyList()
    val uris = linkedSetOf<Uri>()
    when (intent.action) {
        Intent.ACTION_SEND -> {
            (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { uris.add(it) }
            intent.data?.let { uris.add(it) }
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { uris.add(it) }
        }
    }
    intent.clipData?.let { clip ->
        for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
    }
    return uris.toList()
}

fun readSharedRayXFiles(context: Context, uris: List<Uri>): List<SharedRayXFile> = uris.mapNotNull { uri ->
    try {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Shared file"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameColumn >= 0) name = cursor.getString(nameColumn) ?: name
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
            }
        }
        SharedRayXFile(uri, name, size, context.contentResolver.getType(uri) ?: "*/*")
    } catch (_: Exception) { null }
}

private fun shareBytes(size: Long): String = when {
    size < 0 -> "Size unavailable"
    size < 1024 -> "$size B"
    size < 1024 * 1024 -> "%.1f KB".format(size / 1024.0)
    size < 1024L * 1024L * 1024L -> "%.1f MB".format(size / (1024.0 * 1024.0))
    else -> "%.2f GB".format(size / (1024.0 * 1024.0 * 1024.0))
}

@Composable
fun ShareToScreen(
    files: List<SharedRayXFile>,
    favorites: List<DiscoveredDevice>,
    nearby: List<DiscoveredDevice>,
    preferredDeviceIp: String = "",
    accent: Color,
    panel: Color,
    onSend: (DiscoveredDevice) -> Unit,
    onCancel: () -> Unit
) {
    val devices = (favorites + nearby).distinctBy { it.ip }.sortedBy { if (it.ip == preferredDeviceIp) 0 else 1 }
    val total = files.filter { it.size >= 0 }.sumOf { it.size }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SEND TO…", color = accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${files.size} file(s) • ${shareBytes(total)} total", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onCancel) { Text("CANCEL", color = accent) }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(files, key = { it.uri.toString() }) { file ->
                ShareFileChip(file, accent, panel)
            }
        }
        if (favorites.isNotEmpty()) {
            Text("FAVORITES", color = accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                items(favorites, key = { "fav:${it.ip}" }) { device ->
                    ShareDeviceChip(device, accent, panel, onClick = { onSend(device) })
                }
            }
        }
        Text("NEARBY DEVICES", color = accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        if (nearby.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.foundation.Canvas(Modifier.size(130.dp)) {
                        for (fraction in listOf(0.35f, 0.65f, 0.95f)) drawCircle(accent.copy(alpha = 0.18f), size.minDimension * fraction / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        drawCircle(accent.copy(alpha = 0.8f), 5.dp.toPx())
                    }
                    Text("Ray is looking for nearby devices…", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            nearby.forEach { device -> ShareDeviceChip(device, accent, panel, onClick = { onSend(device) }, wide = true) }
        }
        Text("Choose a device to request approval and send these files.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ShareFileChip(file: SharedRayXFile, accent: Color, panel: Color) {
    val context = LocalContext.current
    var thumbnail by remember(file.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.uri) {
        thumbnail = withContext(Dispatchers.IO) {
            try {
                if (file.mime.startsWith("image/") && android.os.Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(file.uri, Size(112, 112), null)
                } else null
            } catch (_: Exception) { null }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.width(128.dp)) {
        Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF0B111A)), contentAlignment = Alignment.Center) {
                if (thumbnail != null) Image(thumbnail!!.asImageBitmap(), file.name, modifier = Modifier.fillMaxSize())
                else {
                    val icon = when {
                        file.mime.startsWith("image/") -> Icons.Rounded.Image
                        file.mime.startsWith("video/") -> Icons.Rounded.Movie
                        file.mime.startsWith("audio/") -> Icons.Rounded.MusicNote
                        file.mime == "application/vnd.android.package-archive" -> Icons.Rounded.Android
                        else -> Icons.Rounded.Description
                    }
                    Icon(icon, file.mime, tint = accent, modifier = Modifier.size(34.dp))
                }
            }
            Text(file.name, maxLines = 2, minLines = 2, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            Text(shareBytes(file.size), color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ShareDeviceChip(device: DiscoveredDevice, accent: Color, panel: Color, onClick: () -> Unit, wide: Boolean = false) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp), modifier = if (wide) Modifier.fillMaxWidth() else Modifier.width(190.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(Modifier.size(42.dp), shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.18f)) {
                Box(contentAlignment = Alignment.Center) { Text(device.name.take(1).uppercase(), color = accent, fontWeight = FontWeight.Bold) }
            }
            Column(Modifier.weight(1f)) {
                Text(device.name, fontWeight = FontWeight.SemiBold)
                Text(device.ip, color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
            }
            Text("SEND", color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}
