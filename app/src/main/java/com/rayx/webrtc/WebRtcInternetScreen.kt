package com.rayx.webrtc

import android.os.Handler
import android.Manifest
import android.content.pm.PackageManager
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.Intent
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.webrtc.PeerConnection
import kotlinx.coroutines.launch
import com.rayx.createQrBitmap
import com.rayx.QrScannerDialog

@Composable
fun WebRtcInternetScreen(
    accent: Color,
    panel: Color,
    textColor: Color,
    muted: Color,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var roomReady by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Create a one-time code or enter a code from the sender.") }
    var connected by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var incomingName by remember { mutableStateOf("") }
    var incomingSize by remember { mutableLongStateOf(0L) }
    var incomingMime by remember { mutableStateOf("application/octet-stream") }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var queuedCount by remember { mutableIntStateOf(0) }
    var lastSavedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var transferService by remember { mutableStateOf<WebRtcTransferService?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) runCatching {
            transferService?.offerFiles(uris)
            queuedCount = uris.size
            progress = 0f
            progressText = "Waiting for receiver approval…"
            status = "Offering file 1 of " + uris.size + ". Waiting for receiver approval."
        }.onFailure { queuedCount = 0; status = it.message ?: "Could not offer these files." }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) showScanner = true else status = "Camera permission is required to scan pairing QR codes."
    }
    val destinationPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(incomingMime)) { uri ->
        if (uri != null) runCatching {
            transferService?.acceptIncoming(uri)
            status = "Approved. Receiving " + incomingName + "…"
            progress = 0f
        }.onFailure { status = it.message ?: "Could not create the destination file." }
    }

    val uiCallbacks = remember { object : WebRtcTransferClient.Callbacks {
        override fun onConnected() { mainHandler.post { connected = true; connecting = false; status = "Peer-to-peer connection established. File contents do not pass through Firebase." } }
        override fun onConnectionState(state: PeerConnection.IceConnectionState) {
            mainHandler.post {
                status = when (state) {
                    PeerConnection.IceConnectionState.CHECKING -> "Finding a direct peer-to-peer route…"
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> "Peer-to-peer route connected."
                    PeerConnection.IceConnectionState.DISCONNECTED -> "Connection interrupted. Waiting for recovery…"
                    PeerConnection.IceConnectionState.FAILED -> "Connection failed. This network may require a TURN relay."
                    PeerConnection.IceConnectionState.CLOSED -> "Connection closed."
                    else -> status
                }
                if (state == PeerConnection.IceConnectionState.FAILED || state == PeerConnection.IceConnectionState.CLOSED) {
                    connected = false
                    connecting = false
                    roomReady = false
                }
            }
        }
        override fun onFailure(message: String) { mainHandler.post { connecting = false; roomReady = false; status = message } }
        override fun onIncomingFile(name: String, size: Long, mimeType: String) {
            mainHandler.post {
                incomingName = name
                incomingSize = size
                incomingMime = mimeType.ifBlank { "application/octet-stream" }
                status = "Incoming file waiting for your approval."
            }
        }
        override fun onProgress(sent: Long, total: Long, receiving: Boolean) {
            mainHandler.post {
                progress = if (total > 0L) (sent.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
                progressText = (if (receiving) "Receiving " else "Sending ") + formatWebRtcBytes(sent) + " / " + formatWebRtcBytes(total)
            }
        }
        override fun onComplete(name: String, size: Long, sha256: String) {
            mainHandler.post {
                progress = 1f
                progressText = "Verified " + name + " • SHA-256 OK"
                incomingName = ""
                queuedCount = transferService?.queuedOutgoingCount() ?: (queuedCount - 1).coerceAtLeast(0)
                status = if (queuedCount > 0) "Completed " + name + ". Sending the next queued file…" else "Transfer complete: " + name
            }
        }
        override fun onSaved(uri: android.net.Uri) { mainHandler.post { lastSavedUri = uri } }
        override fun onError(message: String) { mainHandler.post { queuedCount = 0; incomingName = ""; status = message } }
        override fun onCancelled() { mainHandler.post { queuedCount = 0; incomingName = ""; status = "Transfer cancelled."; progressText = ""; progress = 0f } }
    } }

    val serviceConnection = remember {
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: android.os.IBinder?) {
                val service = (binder as? WebRtcTransferService.LocalBinder)?.getService()
                transferService = service
                service?.setListener(uiCallbacks)
                connected = service?.isConnected() == true
                connecting = service?.hasActiveSession() == true && !connected
                status = service?.currentStatus() ?: "Transfer service ready."
                queuedCount = service?.queuedOutgoingCount() ?: 0
                lastSavedUri = service?.lastSavedFileUri()
                service?.pendingIncomingFile()?.let { pending ->
                    incomingName = pending.name
                    incomingSize = pending.size
                    incomingMime = pending.mimeType.ifBlank { "application/octet-stream" }
                }
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                transferService = null
                connected = false
                connecting = false
                status = "Internet transfer service disconnected."
            }
        }
    }

    DisposableEffect(context, serviceConnection) {
        val intent = Intent(context, WebRtcTransferService::class.java)
        val bound = context.bindService(intent, serviceConnection, android.content.Context.BIND_AUTO_CREATE)
        onDispose {
            transferService?.setListener(null)
            if (bound) runCatching { context.unbindService(serviceConnection) }
        }
    }


    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("INTERNET TRANSFER", color = accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("BACK") }
        }
        Text("Direct WebRTC data-channel transfer. Firebase exchanges connection details only, never file contents.", color = muted, style = MaterialTheme.typography.bodySmall)
        Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("SEND TO ANOTHER PHONE", color = textColor, fontWeight = FontWeight.Bold)
                Text("Create a temporary pairing code and share it with the receiving phone.", color = muted, style = MaterialTheme.typography.bodySmall)
                if (code.isNotBlank() && roomReady) {
                    Text(code, color = accent, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    val qr = remember(code) { createQrBitmap(code) }
                    if (qr != null) Image(qr.asImageBitmap(), "One-time WebRTC pairing code", Modifier.size(168.dp).align(Alignment.CenterHorizontally).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp))
                    Text("Valid for 10 minutes. Keep this code private.", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                Button(
                    enabled = transferService != null && !connecting && !connected,
                    onClick = {
                        runCatching {
                            val nextCode = PairingCode.create()
                            val service = checkNotNull(transferService) { "Transfer service is still starting. Try again in a moment." }
                            ContextCompat.startForegroundService(context, Intent(context, WebRtcTransferService::class.java).setAction(WebRtcTransferService.ACTION_START))
                            code = nextCode
                            roomReady = false
                            connecting = true
                            status = "Creating a temporary pairing room…"
                            scope.launch {
                                val turn = runCatching { TurnCredentialProvider.fetch() }.getOrElse {
                                    status = "TURN relay credentials unavailable; trying STUN only."
                                    emptyList()
                                }
                                service.startSender(nextCode, turn) {
                                    mainHandler.post { roomReady = true; status = "Pairing code ready. Waiting for the receiving phone…" }
                                }
                            }
                        }.onFailure { connecting = false; status = it.message ?: "Could not start sending." }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (connecting && code.isNotBlank()) "WAITING FOR RECEIVER…" else "CREATE PAIRING CODE") }
                if (connected) Button(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("CHOOSE FILE TO SEND") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("RECEIVE FROM ANOTHER PHONE", color = textColor, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { joinCode = it.uppercase().filter { ch -> ch in "ABCDEFGHJKMNPQRSTUVWXYZ23456789" }.take(PairingCode.LENGTH) },
                    label = { Text("8-character pairing code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) showScanner = true
                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }, modifier = Modifier.fillMaxWidth()) { Text("SCAN PAIRING QR") }
                Button(
                    enabled = transferService != null && !connecting && !connected && PairingCode.isValid(joinCode),
                    onClick = {
                        runCatching {
                            val service = checkNotNull(transferService) { "Transfer service is still starting. Try again in a moment." }
                            ContextCompat.startForegroundService(context, Intent(context, WebRtcTransferService::class.java).setAction(WebRtcTransferService.ACTION_START))
                            connecting = true
                            status = "Looking up the sender's temporary pairing room…"
                            scope.launch {
                                val turn = runCatching { TurnCredentialProvider.fetch() }.getOrElse {
                                    status = "TURN relay credentials unavailable; trying STUN only."
                                    emptyList()
                                }
                                service.startReceiver(joinCode, turn)
                            }
                        }.onFailure { connecting = false; status = it.message ?: "Could not join this transfer." }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("CONNECT WITH CODE") }
                if (connected) Button(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("CHOOSE FILE TO SEND") }
                if (incomingName.isNotBlank()) {
                    Divider(color = muted.copy(alpha = 0.25f))
                    Text("INCOMING FILE", color = accent, fontWeight = FontWeight.Bold)
                    Text(incomingName, color = textColor, fontWeight = FontWeight.SemiBold)
                    Text(formatWebRtcBytes(incomingSize), color = muted, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { destinationPicker.launch(incomingName) }, modifier = Modifier.weight(1f)) { Text("ACCEPT") }
                        OutlinedButton(onClick = {
                            runCatching { transferService?.rejectIncoming() }
                            incomingName = ""
                            status = "Incoming file rejected."
                        }, modifier = Modifier.weight(1f)) { Text("REJECT") }
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = panel), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CONNECTION STATUS", color = accent, fontWeight = FontWeight.Bold)
                Text(status, color = textColor, style = MaterialTheme.typography.bodyMedium)
                if (progressText.isNotBlank()) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = accent)
                    Text(progressText, color = muted, style = MaterialTheme.typography.bodySmall)
                }
                if (progressText.isNotBlank() && (progress in 0f..0.999f)) OutlinedButton(onClick = { transferService?.cancelTransfer() }, modifier = Modifier.fillMaxWidth()) { Text("CANCEL TRANSFER") }
                if (lastSavedUri != null) OutlinedButton(onClick = {
                    val uri = lastSavedUri
                    if (uri != null) {
                        val mime = context.contentResolver.getType(uri) ?: "*/*"
                        val viewIntent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { context.startActivity(Intent.createChooser(viewIntent, "Open received file")) }
                            .onFailure { status = "No app can open this file type." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("OPEN LAST RECEIVED FILE") }
                if (connecting || connected) OutlinedButton(onClick = {
                    transferService?.stopSession()
                    connected = false
                    connecting = false
                    roomReady = false
                    code = ""
                    incomingName = ""
                    status = "Connection closed."
                }, modifier = Modifier.fillMaxWidth()) { Text("DISCONNECT") }
            }
        }
        Text("TURN credentials are fetched at runtime when an HTTPS credential endpoint is configured. Without it, NEXORA tries public STUN only.", color = muted, style = MaterialTheme.typography.bodySmall)
        if (showScanner) QrScannerDialog(accent = accent, onDismiss = { showScanner = false }, onScanned = { raw ->
            showScanner = false
            val scannedCode = raw.trim().uppercase()
            if (PairingCode.isValid(scannedCode)) joinCode = scannedCode
            else status = "That QR code does not contain a valid NEXORA Internet pairing code."
        })
    }
}

private fun formatWebRtcBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}
