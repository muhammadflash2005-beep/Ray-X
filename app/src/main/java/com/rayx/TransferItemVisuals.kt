package com.rayx

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val transferBitmapCache = object : LruCache<String, Bitmap>(12 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
}

private fun transferCacheKey(file: File?, uri: Uri?, name: String): String {
    if (file != null) return "${file.absolutePath}:${file.lastModified()}:${file.length()}"
    return "${uri ?: name}:${name.hashCode()}"
}

private fun loadTransferBitmap(context: Context, file: File?, uri: Uri?, name: String, mime: String?): Bitmap? {
    val extension = name.substringAfterLast('.', "").lowercase()
    val key = transferCacheKey(file, uri, name)
    transferBitmapCache.get(key)?.let { return it }
    val bitmap = try {
        if (extension == "apk") {
            val apkFile = file ?: run {
                val temp = File(context.cacheDir, "rayx-icon-${uri.toString().hashCode()}.apk")
                if (!temp.exists()) {
                    context.contentResolver.openInputStream(uri!!)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
                }
                temp
            }
            val archive = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            val appInfo = archive?.applicationInfo
            if (appInfo != null) {
                appInfo.sourceDir = apkFile.absolutePath
                appInfo.publicSourceDir = apkFile.absolutePath
                appInfo.loadIcon(context.packageManager).toBitmap(112, 112)
            } else null
        } else if (uri != null && (mime?.startsWith("image/") == true || mime?.startsWith("video/") == true || extension in listOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "mkv", "webm", "3gp"))) {
            if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(uri, Size(192, 192), null)
            else context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        } else if (file != null && file.exists() && extension in listOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "mkv", "webm", "3gp")) {
            if (Build.VERSION.SDK_INT >= 29) {
                if (extension in listOf("mp4", "mkv", "webm", "3gp")) ThumbnailUtils.createVideoThumbnail(file, Size(192, 192), null)
                else ThumbnailUtils.createImageThumbnail(file, Size(192, 192), null)
            } else null
        } else null
    } catch (_: Exception) { null }
    if (bitmap != null) transferBitmapCache.put(key, bitmap)
    return bitmap
}

private fun transferFileVector(name: String): ImageVector {
    return when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> Icons.Rounded.PictureAsPdf
        "zip", "rar", "7z", "tar", "gz" -> Icons.Rounded.Archive
        "mp4", "mkv", "webm", "3gp", "mov", "avi" -> Icons.Rounded.VideoFile
        "mp3", "wav", "m4a", "aac", "ogg", "flac" -> Icons.Rounded.MusicNote
        "jpg", "jpeg", "png", "webp", "gif" -> Icons.Rounded.Image
        else -> Icons.Rounded.InsertDriveFile
    }
}

@Composable
fun TransferItemIcon(
    context: Context,
    name: String,
    modifier: Modifier = Modifier.size(46.dp),
    uri: Uri? = null,
    file: File? = null,
    mime: String? = null,
    progress: Float? = null,
    completed: Boolean = false,
    accent: Color = Color(0xFFB58CFF)
) {
    val key = transferCacheKey(file, uri, name)
    val bitmapState = produceState<Bitmap?>(initialValue = transferBitmapCache.get(key), key1 = key) {
        if (value == null) value = withContext(Dispatchers.IO) { loadTransferBitmap(context, file, uri, name, mime) }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val bitmap = bitmapState.value
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (name.substringAfterLast('.', "").lowercase() in listOf("pdf", "zip", "rar", "7z", "tar", "gz", "mp4", "mkv", "webm", "3gp", "mov", "avi", "mp3", "wav", "m4a", "aac", "ogg", "flac", "jpg", "jpeg", "png", "webp", "gif")) {
            Icon(transferFileVector(name), contentDescription = name, tint = accent, modifier = Modifier.fillMaxSize(0.72f))
        } else {
            val placeholder = rememberAndroidPlaceholder(context)
            if (placeholder != null) Image(placeholder.asImageBitmap(), contentDescription = "Android file placeholder", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Icon(Icons.Rounded.InsertDriveFile, contentDescription = name, tint = accent, modifier = Modifier.fillMaxSize(0.72f))
        }
        if (progress != null && !completed) {
            CircularProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxSize(),
                color = accent,
                trackColor = accent.copy(alpha = 0.18f),
                strokeWidth = 3.dp
            )
        }
        if (completed) Icon(Icons.Rounded.CheckCircle, contentDescription = "Transfer complete", tint = accent, modifier = Modifier.align(Alignment.BottomEnd).size(17.dp).background(Color.Black.copy(alpha = 0.55f), androidx.compose.foundation.shape.CircleShape))
    }
}

@Composable
private fun rememberAndroidPlaceholder(context: Context): Bitmap? {
    val result = produceState<Bitmap?>(initialValue = null, key1 = context) {
        value = withContext(Dispatchers.IO) {
            try { context.packageManager.defaultActivityIcon.toBitmap(96, 96) } catch (_: Exception) { null }
        }
    }
    return result.value
}

@Composable
fun TransferAppIcon(
    context: Context,
    packageName: String,
    modifier: Modifier = Modifier.size(46.dp),
    fallbackName: String = packageName
) {
    val iconState = produceState<Bitmap?>(initialValue = null, key1 = packageName) {
        value = withContext(Dispatchers.IO) {
            try { context.packageManager.getApplicationIcon(packageName).toBitmap(112, 112) }
            catch (_: Exception) { null }
        }
    }
    val bitmap = iconState.value
    Box(modifier, contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = "$fallbackName app icon", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Icon(Icons.Rounded.InsertDriveFile, contentDescription = "$fallbackName app icon unavailable", tint = Color.Gray, modifier = Modifier.fillMaxSize(0.72f))
        }
    }
}
