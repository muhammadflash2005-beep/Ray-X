package com.rayx

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

private val Ink = Color(0xFF080B12)
private val Panel = Color(0xFF151B27)
private val Accent = Color(0xFF58D6C8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Ink, surface = Panel)) {
                RayXScreen()
            }
        }
    }
}

@Composable
private fun RayXScreen() {
    val context = LocalContext.current
    var ip by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Connect both phones to the same ZeroTier network.") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = "Sending file…"
            val result = withContext(Dispatchers.IO) { sendFile(context, ip.trim(), uri) }
            status = result
            busy = false
        }
    }
    LaunchedEffect(Unit) {
        context.startForegroundService(Intent(context, ReceiveService::class.java))
    }
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Router, null, tint = Accent, modifier = Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("RAY-X", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    Text("DIRECT FILE TRANSFER", color = Accent, style = MaterialTheme.typography.labelSmall)
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("NETWORK CHECK", color = Accent, style = MaterialTheme.typography.labelLarge)
                    Text("1. Open ZeroTier One on both Android phones.\n2. Join and authorize both devices on the same network.\n3. Keep ZeroTier connected while transferring.")
                }
            }
            Text("SEND TO DEVICE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = ip, onValueChange = { ip = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Recipient ZeroTier IP") }, placeholder = { Text("e.g. 10.147.20.8") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy && ip.isNotBlank(), modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Icon(Icons.Rounded.CloudUpload, null); Spacer(Modifier.width(8.dp)); Text(if (busy) "TRANSFERRING…" else "CHOOSE FILE & SEND")
            }
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("TRANSFER STATUS", color = Accent, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(status)
                }
            }
            Spacer(Modifier.weight(1f))
            Text("RECEIVING IS ON  •  TCP PORT ${ReceiveService.PORT}", color = Accent, style = MaterialTheme.typography.labelSmall)
            Text("Received files are stored in Ray-X's app folder: Android/data/com.rayx/files/Received", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun sendFile(context: android.content.Context, host: String, uri: Uri): String {
    return try {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "shared_file"
        val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size < 0) return "Could not determine file size for this item."
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, ReceiveService.PORT), 12_000)
            socket.soTimeout = 30_000
            val output = DataOutputStream(socket.getOutputStream())
            output.writeUTF("RAYX1"); output.writeUTF(name); output.writeLong(size)
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            } ?: return "Could not open the selected file."
            output.flush()
        }
        "Sent $name successfully."
    } catch (e: Exception) { "Transfer failed: ${e.message ?: "check IP and ZeroTier connection"}" }
}
