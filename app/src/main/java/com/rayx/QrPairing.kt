package com.rayx

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

data class RayXPairingPayload(
    val deviceName: String,
    val ip: String,
    val port: Int,
    val mode: ConnectionMode,
    val token: String,
    val expiresAt: Long
) {
    fun toJson() = JSONObject().apply {
        put("type", "rayx-pair")
        put("v", 1)
        put("name", deviceName)
        put("ip", ip)
        put("port", port)
        put("mode", mode.id)
        put("token", token)
        put("expiresAt", expiresAt)
    }.toString()
}

fun parseRayXPairingPayload(raw: String): RayXPairingPayload? {
    return try {
        val json = JSONObject(raw)
        val ip = json.getString("ip").trim()
        val port = json.getInt("port")
        val token = json.getString("token")
        val mode = if (json.optString("mode") == "zerotier") ConnectionMode.ZEROTIER else ConnectionMode.LOCAL
        if (json.optString("type") != "rayx-pair" || json.optInt("v") != 1 || ip.isBlank() || port != ReceiveService.PORT || token.isBlank()) null
        else RayXPairingPayload(json.optString("name", "Ray-X device"), ip, port, mode, token, json.getLong("expiresAt"))
    } catch (_: Exception) { null }
}

fun extractZeroTierNetworkId(raw: String): String? {
    // A ZeroTier network ID is 16 hexadecimal characters.
    val match = Regex("(?i)(?:^|[^0-9a-f])([0-9a-f]{16})(?:$|[^0-9a-f])").find(raw.trim())
    return match?.groupValues?.getOrNull(1)?.lowercase()
}

fun createRayXPairingPayload(context: Context, mode: ConnectionMode): RayXPairingPayload {
    val ip = findRayXAddress(mode) ?: throw IllegalStateException(
        if (mode == ConnectionMode.LOCAL) "Connect to Wi-Fi or a hotspot before showing your QR code."
        else "Connect to your ZeroTier network before showing your QR code."
    )
    val token = UUID.randomUUID().toString()
    val expiresAt = System.currentTimeMillis() + 60_000L
    context.getSharedPreferences("rayx_qr_pairing", Context.MODE_PRIVATE).edit()
        .putString("token", token).putLong("expires_at", expiresAt).putBoolean("used", false).apply()
    return RayXPairingPayload((Build.MODEL ?: "Android device").replace("|", " ").take(40), ip, ReceiveService.PORT, mode, token, expiresAt)
}

private fun findRayXAddress(mode: ConnectionMode): String? {
    return try {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        val candidates = mutableListOf<Triple<Int, String, String>>()
        while (interfaces.hasMoreElements()) {
            val network = interfaces.nextElement()
            if (!network.isUp || network.isLoopback) continue
            val label = (network.name + " " + network.displayName).lowercase()
            val tunnel = label.contains("zt") || label.contains("zerotier") || label.contains("tun") || label.contains("vpn")
            val wifiOrLan = listOf("wlan", "wifi", "ap", "p2p", "eth", "en").any { label.contains(it) }
            val cellular = label.contains("rmnet") || label.contains("cell")
            for (entry in network.interfaceAddresses) {
                val address = entry.address
                if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                    val rank = when (mode) {
                        ConnectionMode.LOCAL -> when { wifiOrLan -> 0; !tunnel && !cellular -> 1; cellular -> 2; else -> 3 }
                        ConnectionMode.ZEROTIER -> if (tunnel) 0 else 3
                    }
                    candidates.add(Triple(rank, address.hostAddress, label))
                }
            }
        }
        if (mode == ConnectionMode.ZEROTIER) candidates.filter { it.first == 0 }.minByOrNull { it.first }?.second
        else candidates.filter { it.first < 3 }.minByOrNull { it.first }?.second
    } catch (_: Exception) { null }
}

fun createQrBitmap(contents: String): Bitmap? = try {
    val matrix = QRCodeWriter().encode(contents, BarcodeFormat.QR_CODE, 720, 720)
    Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until 720) for (y in 0 until 720) {
            setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
} catch (_: Exception) { null }

@Composable
fun QrScannerDialog(accent: Color, onDismiss: () -> Unit, onScanned: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var torchOn by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val delivered = remember { AtomicBoolean(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
    }
    var galleryStatus by remember { mutableStateOf("") }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            galleryStatus = "Reading QR code from image…"
            try {
                scanner.process(InputImage.fromFilePath(context, uri))
                    .addOnSuccessListener { codes ->
                        val raw = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                        if (!raw.isNullOrBlank() && delivered.compareAndSet(false, true)) onScanned(raw)
                        else galleryStatus = "No QR code found in that image. Try another image."
                    }
                    .addOnFailureListener { galleryStatus = "Could not read that image. Try another image." }
            } catch (_: Exception) {
                galleryStatus = "Could not open that image. Try another image."
            }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val view = PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { proxy ->
                    val mediaImage = proxy.image
                    if (mediaImage == null || delivered.get()) {
                        proxy.close()
                    } else {
                        scanner.process(InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees))
                            .addOnSuccessListener { codes ->
                                val raw = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                if (!raw.isNullOrBlank() && delivered.compareAndSet(false, true)) onScanned(raw)
                            }
                            .addOnCompleteListener { proxy.close() }
                    }
                }
                provider.unbindAll()
                camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                previewView = view
            } catch (_: Exception) { cameraError = true }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
        onDispose {
            try { camera?.let { ProcessCameraProvider.getInstance(context).get().unbindAll() } } catch (_: Exception) { }
            scanner.close()
            executor.shutdown()
        }
    }
    LaunchedEffect(torchOn, camera) { try { camera?.cameraControl?.enableTorch(torchOn) } catch (_: Exception) { } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF080B12)).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("SCAN QR CODE", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { torchOn = !torchOn }) {
                    Icon(if (torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, "Toggle flash", tint = accent)
                }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Color(0xFF111B25)), contentAlignment = Alignment.Center) {
                previewView?.let { view -> AndroidView(factory = { view }, modifier = Modifier.fillMaxSize()) }
                if (cameraError) Text("Camera could not start. Close the scanner and enter the receiver IP manually.", color = Color.White)
                Canvas(Modifier.fillMaxSize().padding(24.dp)) {
                    val length = 38.dp.toPx()
                    val stroke = 5.dp.toPx()
                    val corners = listOf(Offset(0f,0f), Offset(size.width,0f), Offset(0f,size.height), Offset(size.width,size.height))
                    corners.forEachIndexed { index, point ->
                        val sx = if (index % 2 == 0) 1f else -1f
                        val sy = if (index < 2) 1f else -1f
                        drawLine(accent, point, Offset(point.x + sx * length, point.y), stroke)
                        drawLine(accent, point, Offset(point.x, point.y + sy * length), stroke)
                    }
                }
                if (previewView == null && !cameraError) CircularProgressIndicator(color = accent)
            }
            Text("Scan with your camera or choose a saved QR image from your gallery.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { galleryPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Image, contentDescription = null, tint = accent)
                Spacer(Modifier.width(6.dp))
                Text("CHOOSE FROM GALLERY", color = accent)
            }
            if (galleryStatus.isNotBlank()) Text(galleryStatus, color = accent, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss) { Text("CANCEL", color = accent) }
        }
    }
}
