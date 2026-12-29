package com.rayx

import com.rayx.phantom.CircuitBackgroundView
import com.rayx.webrtc.WebRtcInternetScreen

import android.content.Intent
import android.provider.ContactsContract
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.*
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.webkit.MimeTypeMap
import java.io.File
import java.util.concurrent.TimeUnit
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.delay
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject



private data class RayXUpdate(val version: String, val apkUrl: String)
private data class MediaItemInfo(val name: String, val uri: Uri, val size: Long, val mime: String, val modified: Long, val durationMs: Long = 0L)
private data class RayXContact(val id: String, val name: String, val phone: String, val uri: Uri)
private data class SelectedTransferItem(val key: String, val name: String, val uri: Uri, val hasSplits: Boolean = false)
private data class InstalledAppItem(val label: String, val packageName: String, val version: String, val versionCode: Long, val apkPath: String, val apkSize: Long, val hasSplits: Boolean, val isSystem: Boolean, val permissions: List<String>, val icon: android.graphics.Bitmap, val lastUpdated: Long)

class RayXAppScanWorker(context: android.content.Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        withContext(Dispatchers.IO) { loadInstalledAppsCached(applicationContext, true) }
        Result.success()
    } catch (_: Exception) { Result.retry() }
}

private fun scheduleRayXAppAutoScan(context: android.content.Context) {
    val request = PeriodicWorkRequestBuilder<RayXAppScanWorker>(2, TimeUnit.HOURS).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("rayx_app_auto_scan_2h", ExistingPeriodicWorkPolicy.KEEP, request)
}

class MainActivity : ComponentActivity() {
    private var shareIntentUris by mutableStateOf(emptyList<Uri>())
    private var directShareIp by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheduleRayXAppAutoScan(this)
        shareIntentUris = extractRayXSharedUris(intent)
        directShareIp = intent.getStringExtra(EXTRA_DIRECT_SHARE_IP).orEmpty()
        val prefs = getSharedPreferences("rayx_theme", android.content.Context.MODE_PRIVATE)
        val storedBackground = prefs.getInt("background_rgb", Int.MIN_VALUE)
        val storedAccent = prefs.getInt("accent_rgb", Int.MIN_VALUE)
        val storedIsDark = if (storedBackground == Int.MIN_VALUE) true else {
            val saved = Color(storedBackground)
            (0.2126f * saved.red + 0.7152f * saved.green + 0.0722f * saved.blue) < 0.48f
        }
        val selectedPreset = if (storedIsDark) RayXThemeTokens.DarkThemes.first() else RayXThemeTokens.LightThemes.first()
        val initial = selectedPreset.background
        val initialAccent = selectedPreset.accent
        // Migrate older custom/colourful selections to the closest supported monochrome mode.
        if (storedBackground != initial || storedAccent != initialAccent) {
            prefs.edit().putInt("background_rgb", initial).putInt("accent_rgb", initialAccent).apply()
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 9001)
        }
        setContent {
            var backgroundRgb by remember { mutableIntStateOf(initial) }
            var accentRgb by remember { mutableIntStateOf(initialAccent) }
            val palette = remember(backgroundRgb, accentRgb) { buildRayXPalette(backgroundRgb, accentRgb) }
            CompositionLocalProvider(LocalRayXPalette provides palette) {
                val scheme = if (palette.isDark) darkColorScheme(primary = palette.accent, background = palette.background, surface = palette.panel, onBackground = palette.text, onSurface = palette.text) else lightColorScheme(primary = palette.accent, background = palette.background, surface = palette.panel, onBackground = palette.text, onSurface = palette.text)
                MaterialTheme(colorScheme = scheme, shapes = Shapes(
                    small = RoundedCornerShape(10.dp),
                    medium = RoundedCornerShape(14.dp),
                    large = RoundedCornerShape(20.dp),
                    extraLarge = RoundedCornerShape(24.dp)
                )) {
                    RayXScreen(backgroundRgb = backgroundRgb, accentRgb = accentRgb, incomingSharedUris = shareIntentUris, incomingDirectShareIp = directShareIp, onBackgroundRgbChange = {
                        backgroundRgb = it
                        prefs.edit().putInt("background_rgb", it).apply()
                    }, onAccentRgbChange = {
                        accentRgb = it
                        prefs.edit().putInt("accent_rgb", it).apply()
                    })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shareIntentUris = extractRayXSharedUris(intent)
        directShareIp = intent.getStringExtra(EXTRA_DIRECT_SHARE_IP).orEmpty()
    }
}

@Composable
private fun HomeGhostIcon(
    accent: androidx.compose.ui.graphics.Color,
    cutout: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val ghost = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.08f)
            cubicTo(size.width * 0.22f, size.height * 0.08f, size.width * 0.10f, size.height * 0.30f, size.width * 0.10f, size.height * 0.52f)
            lineTo(size.width * 0.10f, size.height * 0.90f)
            lineTo(size.width * 0.29f, size.height * 0.78f)
            lineTo(size.width * 0.43f, size.height * 0.90f)
            lineTo(size.width * 0.57f, size.height * 0.78f)
            lineTo(size.width * 0.71f, size.height * 0.90f)
            lineTo(size.width * 0.90f, size.height * 0.78f)
            lineTo(size.width * 0.90f, size.height * 0.52f)
            cubicTo(size.width * 0.90f, size.height * 0.30f, size.width * 0.78f, size.height * 0.08f, size.width * 0.5f, size.height * 0.08f)
            close()
        }
        drawPath(ghost, accent)
        drawCircle(cutout, radius = size.width * 0.055f, center = androidx.compose.ui.geometry.Offset(size.width * 0.37f, size.height * 0.43f))
        drawCircle(cutout, radius = size.width * 0.055f, center = androidx.compose.ui.geometry.Offset(size.width * 0.63f, size.height * 0.43f))
    }
}

@Composable
private fun HomeActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    panel: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .background(panel)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = RoundedCornerShape(20.dp),
            color = accent.copy(alpha = 0.10f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(26.dp))
            }
        }
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BrowserTools(sort: String, onSort: (String) -> Unit, ascending: Boolean, onAscending: (Boolean) -> Unit, grid: Boolean, onGrid: (Boolean) -> Unit, accent: Color, showView: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("Name", "Size", "Date").forEach { option ->
                FilterChip(selected = sort == option, onClick = { onSort(option) }, label = { Text(option) })
            }
            IconButton(onClick = { onAscending(!ascending) }) { Text(if (ascending) "↑" else "↓", color = accent) }
            if (showView) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onGrid(true) }) { Icon(Icons.Rounded.Apps, "Grid", tint = if (grid) accent else Color.LightGray) }
                IconButton(onClick = { onGrid(false) }) { Icon(Icons.Rounded.Menu, "List", tint = if (!grid) accent else Color.LightGray) }
            }
        }
    }
}

private fun queryRayXContacts(context: android.content.Context): List<RayXContact> {
    val output = mutableListOf<RayXContact>()
    val resolver = context.contentResolver
    val columns = arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.HAS_PHONE_NUMBER)
    resolver.query(ContactsContract.Contacts.CONTENT_URI, columns, null, null, ContactsContract.Contacts.DISPLAY_NAME + " COLLATE NOCASE ASC")?.use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
        val lookupIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
        val nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)
        val phoneIndex = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER)
        while (cursor.moveToNext()) {
            val id = cursor.getString(idIndex) ?: continue
            val lookup = cursor.getString(lookupIndex) ?: continue
            var phone = ""
            if (cursor.getInt(phoneIndex) > 0) {
                resolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", arrayOf(id), null)?.use { phones ->
                    if (phones.moveToFirst()) phone = phones.getString(0).orEmpty()
                }
            }
            output.add(RayXContact(id, cursor.getString(nameIndex).orEmpty(), phone, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, lookup)))
        }
    }
    return output
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun RayXScreen(backgroundRgb: Int, accentRgb: Int, incomingSharedUris: List<Uri>, incomingDirectShareIp: String, onBackgroundRgbChange: (Int) -> Unit, onAccentRgbChange: (Int) -> Unit) {
    val palette = LocalRayXPalette.current
    val Ink = palette.background
    val Panel = palette.panel
    val Accent = palette.accent
    val accentLuminance = 0.2126f * Accent.red + 0.7152f * Accent.green + 0.0722f * Accent.blue
    val AccentContent = if (accentLuminance > 0.58f) Color(0xFF111827) else Color.White
    val context = LocalContext.current
    val localPeerPrefs = remember { context.getSharedPreferences("rayx_local_peer", android.content.Context.MODE_PRIVATE) }
    var connectionMode by remember { mutableStateOf(ConnectionMode.LOCAL) }
    val peerPrefs = localPeerPrefs
    var ip by remember { mutableStateOf("") }
    var connectedName by remember { mutableStateOf("") }
    var connectingIp by remember { mutableStateOf("") }
    var discoveredDevices by remember { mutableStateOf(emptyList<DiscoveredDevice>()) }
    var savedPeers by remember { mutableStateOf(emptyList<DiscoveredDevice>()) }
    var peerBeingEdited by remember { mutableStateOf<DiscoveredDevice?>(null) }
    var peerNicknameDraft by remember { mutableStateOf("") }
    var peerAvatarDraft by remember { mutableIntStateOf(0) }
    var scanStatus by remember { mutableStateOf("Looking for NEXORA devices…") }
    var isScanning by remember { mutableStateOf(false) }
    var showConnectionHelp by remember { mutableStateOf(false) }
    var showSendConnectionChoice by remember { mutableStateOf(false) }
    var pendingSettingsAction by remember { mutableStateOf("") }
    var showMyQrSheet by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var cameraPermissionDenied by remember { mutableStateOf(false) }
    var qrPayload by remember { mutableStateOf<RayXPairingPayload?>(null) }
    var qrSecondsRemaining by remember { mutableIntStateOf(60) }
    var ipInvalid by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Choose Local Wi-Fi or Internet transfer to begin.") }
    var busy by remember { mutableStateOf(false) }
    var updateBusy by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableFloatStateOf(0f) }
    var updateProgressText by remember { mutableStateOf("") }
    var downloadedUpdate by remember { mutableStateOf<File?>(null) }
    var sendProgress by remember { mutableFloatStateOf(0f) }
    var sendProgressText by remember { mutableStateOf("") }
    var activeTransferName by remember { mutableStateOf("") }
    var activeTransferUri by remember { mutableStateOf<Uri?>(null) }
    var receiveProgress by remember { mutableFloatStateOf(0f) }
    var receiveProgressText by remember { mutableStateOf("") }
    var receivedFiles by remember { mutableStateOf(listOf<File>()) }
    var filePendingDelete by remember { mutableStateOf<File?>(null) }
    var selectedReceivedFiles by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sentHistory by remember { mutableStateOf(emptyList<String>()) }
    var installedApps by remember { mutableStateOf(emptyList<InstalledAppItem>()) }
    var appsLoading by remember { mutableStateOf(false) }
    var selectedAppInfo by remember { mutableStateOf<InstalledAppItem?>(null) }
    var showUninstallConfirm by remember { mutableStateOf(false) }
    var showMediaDeleteConfirm by remember { mutableStateOf(false) }
    var pendingUninstallPackages by remember { mutableStateOf(emptyList<String>()) }
    var uninstallIndex by remember { mutableIntStateOf(0) }
    var selectedImagePreview by remember { mutableStateOf<MediaItemInfo?>(null) }
    var activePlayerItem by remember { mutableStateOf<MediaItemInfo?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedTransferItems by remember { mutableStateOf<Map<String, SelectedTransferItem>>(emptyMap()) }
    var selectedTotalBytes by remember { mutableLongStateOf(0L) }
    var playbackPosition by remember { mutableLongStateOf(0L) }
    var playbackDuration by remember { mutableLongStateOf(0L) }
    var playbackPlaying by remember { mutableStateOf(false) }
    var playbackHolding by remember { mutableStateOf(false) }
    val mediaPlayer = remember(context) { androidx.media3.exoplayer.ExoPlayer.Builder(context).build() }
    DisposableEffect(mediaPlayer) { onDispose { mediaPlayer.release() } }
    var mediaCategory by remember { mutableStateOf("Images") }
    var browserSort by remember { mutableStateOf("Name") }
    var browserAscending by remember { mutableStateOf(true) }
    var browserGrid by remember { mutableStateOf(true) }
    var contacts by remember { mutableStateOf(emptyList<RayXContact>()) }
    var contactsGranted by remember { mutableStateOf(false) }
    var contactsStatus by remember { mutableStateOf("Allow contacts access to browse and share contacts.") }
    var mediaItems by remember { mutableStateOf(emptyList<MediaItemInfo>()) }
    var visibleMedia by remember { mutableStateOf(emptyList<MediaItemInfo>()) }
    var mediaAccessGranted by remember { mutableStateOf(false) }
    var mediaStatus by remember { mutableStateOf("Grant media access to scan your library.") }
    val folderPrefs = remember { context.getSharedPreferences("rayx_shared_folders", android.content.Context.MODE_PRIVATE) }
    var folderCategory by remember { mutableStateOf("Downloads") }
    var selectedFolderUri by remember { mutableStateOf<Uri?>(null) }
    var folderItems by remember { mutableStateOf(emptyList<MediaItemInfo>()) }
    var folderStatus by remember { mutableStateOf("Choose a shared folder to scan.") }
    var updateStatus by remember { mutableStateOf("Checking for updates keeps NEXORA current.") }
    var latestUpdate by remember { mutableStateOf<RayXUpdate?>(null) }
    val scope = rememberCoroutineScope()
    val qrCameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { cameraPermissionDenied = false; showQrScanner = true }
        else { cameraPermissionDenied = true; showQrScanner = false }
    }
    LaunchedEffect(showMyQrSheet, connectionMode) {
        if (showMyQrSheet) {
            while (showMyQrSheet) {
                qrPayload = try {
                    withContext(Dispatchers.IO) { createRayXPairingPayload(context, connectionMode) }
                } catch (error: Exception) {
                    status = error.message ?: "Connect to a network before showing a QR code."
                    showMyQrSheet = false
                    null
                }
                if (qrPayload != null) {
                    qrSecondsRemaining = 60
                    repeat(60) { delay(1000); qrSecondsRemaining = (qrSecondsRemaining - 1).coerceAtLeast(0) }
                } else break
            }
        } else { qrPayload = null; qrSecondsRemaining = 60 }
    }
    var page by remember { mutableStateOf("apps") }
    val connectionSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        when (pendingSettingsAction) {
            "send_wifi", "send_hotspot" -> { page = "local"; showMyQrSheet = true; status = "Connection QR is ready. Ask the other device to scan it." }
            "receive_wifi" -> { page = "receive"; status = "Wi-Fi settings closed. Scanning for nearby NEXORA devices…" }
        }
        pendingSettingsAction = ""
    }

    val hotspotController = remember(context) { RayXHotspotController(context) }
    val wifiJoinController = remember(context) { RayXWifiJoinController(context) }
    var hotspotWifiJoined by remember { mutableStateOf(false) }
    var hotspotInfo by remember { mutableStateOf<RayXHotspotInfo?>(null) }
    var scannedHotspot by remember { mutableStateOf<RayXHotspotInfo?>(null) }
    val wifiJoinPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val pending = scannedHotspot
        if (granted && pending != null) {
            wifiJoinController.join(
                pending,
                onConnecting = { status = "Approve Android's Wi-Fi prompt to join ${pending.ssid}…" },
                onConnected = { hotspotWifiJoined = true; status = "Joined receiver Wi-Fi. Tap Connect to request receiver approval." },
                onError = { message -> status = message; hotspotWifiJoined = false }
            )
        } else if (!granted) status = "Nearby Wi-Fi permission is required to join the receiver hotspot."
    }
    var hotspotStatus by remember { mutableStateOf("Create a temporary NEXORA Wi-Fi network for a nearby device.") }
    var hotspotBusy by remember { mutableStateOf(false) }
    val hotspotPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        hotspotStatus = if (results.values.all { it }) "Permission granted. Tap Create Wi-Fi Hotspot again." else "Nearby Wi-Fi permission is required. Allow it in Android settings to create a hotspot."
    }
    DisposableEffect(hotspotController, wifiJoinController) { onDispose { hotspotController.stop(); wifiJoinController.release() } }
    val pcServer = remember(context) { PcTransferServer(context) }
    var pcPin by remember { mutableStateOf("") }
    var pcUrl by remember { mutableStateOf("") }
    var pcServerError by remember { mutableStateOf("") }
    LaunchedEffect(page) {
        if (page == "pc") {
            val newPin = (100000 + kotlin.random.Random.nextInt(900000)).toString()
            pcPin = newPin
            pcServerError = ""
            try {
                val address = withContext(Dispatchers.IO) {
                    pcServer.start(newPin)
                    pcServer.localAddress()
                }
                pcUrl = if (address.isNullOrBlank()) "" else "http://$address:${PcTransferServer.PORT}/?pin=$newPin"
                if (address.isNullOrBlank()) pcServerError = "PC Connect is running, but NEXORA could not detect your Wi-Fi IP. Check that both devices are on the same network."
            } catch (error: Exception) {
                pcUrl = ""
                pcServerError = error.message ?: "Could not start the PC connection server."
            }
        } else {
            pcServer.stop()
            pcUrl = ""
        }
    }
    DisposableEffect(pcServer) { onDispose { pcServer.stop() } }
    var sharedFiles by remember { mutableStateOf(emptyList<SharedRayXFile>()) }
    LaunchedEffect(incomingSharedUris) {
        if (incomingSharedUris.isNotEmpty()) {
            sharedFiles = withContext(Dispatchers.IO) { readSharedRayXFiles(context, incomingSharedUris) }
            page = "share"
        }
    }
    var transferActionsVisible by remember { mutableStateOf(true) }
    val screenScrollState = rememberScrollState()
    fun navigateMedia(current: MediaItemInfo, direction: Int, images: Boolean) {
        if (mediaItems.isEmpty()) return
        val currentIndex = mediaItems.indexOfFirst { it.uri == current.uri }
        if (currentIndex < 0) return
        val nextIndex = (currentIndex + direction).coerceIn(0, mediaItems.lastIndex)
        if (nextIndex == currentIndex) return
        val nextItem = mediaItems[nextIndex]
        if (images) selectedImagePreview = nextItem else activePlayerItem = nextItem
    }
    fun toggleSelection(item: SelectedTransferItem) {
        val next = selectedTransferItems.toMutableMap()
        if (next.containsKey(item.key)) next.remove(item.key) else next[item.key] = item
        selectedTransferItems = next
        selectionMode = true
    }
    LaunchedEffect(selectedTransferItems) {
        selectedTotalBytes = withContext(Dispatchers.IO) {
            selectedTransferItems.values.sumOf { selectedTransferItemSize(context, it.uri) }
        }
    }
    val uninstallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val nextIndex = uninstallIndex + 1
        if (nextIndex < pendingUninstallPackages.size) uninstallIndex = nextIndex
        else {
            pendingUninstallPackages = emptyList()
            uninstallIndex = 0
            selectedTransferItems = emptyMap()
            selectionMode = false
            scope.launch { delay(700); installedApps = withContext(Dispatchers.IO) { loadInstalledAppsCached(context, true) } }
        }
    }
    LaunchedEffect(pendingUninstallPackages, uninstallIndex) {
        val packageName = pendingUninstallPackages.getOrNull(uninstallIndex)
        if (packageName != null) {
            try { uninstallLauncher.launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))) }
            catch (_: Exception) { status = "Could not open Android uninstall confirmation for $packageName" }
        }
    }
    fun sendSingleApp(app: InstalledAppItem) {
        if (ip.isBlank()) { status = "Connect to a recipient before sending."; page = "home"; return }
        if (busy) return
        scope.launch {
            busy = true
            activeTransferName = app.label + ".apk"
            activeTransferUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(app.apkPath))
            sendProgress = 0f
            status = "Preparing ${app.label} APK…"
            val result = withContext(Dispatchers.IO) {
                try {
                    val apk = File(app.apkPath)
                    if (!apk.exists()) "Cached APK missing. Scan apps again."
                    else sendFile(context, ip.trim(), FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), connectionMode) { done, total ->
                        scope.launch {
                            sendProgress = if (total > 0) done.toFloat() / total else 0f
                            sendProgressText = "Sending ${app.label}: ${formatBytes(done)} / ${formatBytes(total)}"
                        }
                    }
                } catch (e: Exception) { "APK send failed: ${e.message ?: "unknown error"}" }
            }
            status = if (app.hasSplits) "${result} Split APK detected: the base APK may not install by itself." else result
            sentHistory = recordSentHistory(context, "Sent app: ${app.label}.apk • ${result} • package:${app.packageName}")
            sendProgressText = result
            busy = false
        }
    }
    LaunchedEffect(screenScrollState) {
        var previous = screenScrollState.value
        snapshotFlow { screenScrollState.value }.collect { current ->
            if (current > previous + 2) transferActionsVisible = false
            else if (current < previous - 2) transferActionsVisible = true
            previous = current
        }
    }
    LaunchedEffect(savedPeers, localPeerPrefs) {
        val recentPeers = loadSavedPeers(localPeerPrefs, ConnectionMode.LOCAL).distinctBy { it.ip }.take(4)
        refreshRayXDirectShareShortcuts(context, recentPeers)
    }
    LaunchedEffect(busy) {
        while (busy) {
            val prefs = context.getSharedPreferences(OutgoingTransferService.PREFS, android.content.Context.MODE_PRIVATE)
            val active = prefs.getBoolean("active", false)
            val progress = prefs.getFloat("progress", 0f)
            val message = prefs.getString("message", "") ?: ""
            sendProgress = progress
            if (message.isNotBlank()) sendProgressText = message
            if (!active) {
                if (message.isNotBlank()) status = message
                sentHistory = withContext(Dispatchers.IO) {
                    try { RayXTransferHistory.read(context, "sent") } catch (_: Exception) { readSentHistory(context) }
                }
                busy = false
            } else if (message.isNotBlank()) status = message
            delay(300)
        }
    }
    LaunchedEffect(Unit) {
        sentHistory = withContext(Dispatchers.IO) {
            val stored = try { RayXTransferHistory.read(context, "sent") } catch (_: Exception) { emptyList() }
            if (stored.isNotEmpty()) stored else {
                val legacy = readSentHistory(context)
                legacy.forEach { RayXTransferHistory.record(context, "sent", it) }
                legacy
            }
        }
    }
    LaunchedEffect(activePlayerItem?.uri) {
        val item = activePlayerItem
        if (item == null) {
            mediaPlayer.pause()
            mediaPlayer.clearMediaItems()
            playbackPosition = 0L
            playbackDuration = 0L
            playbackPlaying = false
        } else {
            mediaPlayer.setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
            mediaPlayer.prepare()
            mediaPlayer.playWhenReady = true
        }
    }
    LaunchedEffect(activePlayerItem?.uri) {
        if (activePlayerItem != null) {
            while (activePlayerItem != null) {
                playbackPosition = mediaPlayer.currentPosition.coerceAtLeast(0L)
                playbackDuration = mediaPlayer.duration.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET } ?: 0L
                playbackPlaying = mediaPlayer.isPlaying
                delay(350)
            }
        }
    }
    LaunchedEffect(page) {
        if (page == "contacts" && contactsGranted) { contacts = withContext(Dispatchers.IO) { queryRayXContacts(context) }; contactsStatus = contacts.size.toString() + " contacts found." }
        if (page == "apps") {
            while (page == "apps") {
                if (!appsLoading) {
                    appsLoading = true
                    installedApps = withContext(Dispatchers.IO) { loadInstalledAppsCached(context, true) }
                    appsLoading = false
                }
                delay(60_000)
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            folderPrefs.edit().putString("folder_" + folderCategory, uri.toString()).apply()
            selectedFolderUri = uri
            folderStatus = folderCategory + " folder selected. Scanning…"
        }
    }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsGranted = granted
        if (granted) scope.launch { contacts = withContext(Dispatchers.IO) { queryRayXContacts(context) }; contactsStatus = contacts.size.toString() + " contacts found." }
        else contactsStatus = "Contacts permission was not granted."
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        mediaAccessGranted = hasMediaPermission(context, mediaCategory)
        mediaStatus = if (mediaAccessGranted) "Media access granted. Scanning your library…" else "Media permission was not granted."
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            status = "Sending file…"
            sendProgress = 0f
            sendProgressText = "Preparing file…"
            val result = withContext(Dispatchers.IO) { sendFile(context, ip.trim(), uri, connectionMode) { sent, total ->
                sendProgress = if (total > 0) sent.toFloat() / total else 0f
                sendProgressText = "Sending ${formatBytes(sent)} of ${formatBytes(total)}"
            } }
            status = result
            sentHistory = recordSentHistory(context, "Sent: " + getUriDisplayName(context, uri) + " • " + result)
            sendProgressText = if (result.startsWith("Sent ")) "Transfer complete" else result
            busy = false
        }
    }
    LaunchedEffect(Unit) {
        localPeerPrefs.edit().putBoolean("session_active", false).apply()
        context.startForegroundService(Intent(context, ReceiveService::class.java))
        // Saved peer addresses are remembered only; each new session requires fresh approval.
        updateBusy = true
        val result = withContext(Dispatchers.IO) { checkForRayXUpdate() }
        latestUpdate = result.first
        updateStatus = result.second
        updateBusy = false
    }
    LaunchedEffect(page, folderCategory) {
        if (page == "folders") selectedFolderUri = folderPrefs.getString("folder_" + folderCategory, null)?.let { Uri.parse(it) }
    }
    LaunchedEffect(page, folderCategory, selectedFolderUri) {
        if (page == "folders" && selectedFolderUri != null) {
            while (true) {
                try {
                    folderItems = withContext(Dispatchers.IO) { querySharedFolder(context, selectedFolderUri!!) }
                    folderStatus = folderItems.size.toString() + " items found. This folder refreshes automatically while open."
                } catch (_: Exception) {
                    folderStatus = "Could not read this folder. Re-select it and grant access."
                    folderItems = emptyList()
                }
                delay(5000)
            }
        }
    }
    LaunchedEffect(page, mediaCategory) {
        if (page == "media") mediaAccessGranted = hasMediaPermission(context, mediaCategory)
    }
    LaunchedEffect(mediaItems, browserSort, browserAscending) {
        visibleMedia = withContext(Dispatchers.Default) {
            val sorted = when (browserSort) {
                "Size" -> mediaItems.sortedBy { it.size }
                "Date" -> mediaItems.sortedBy { it.modified }
                else -> mediaItems.sortedBy { it.name.lowercase() }
            }
            if (browserAscending) sorted else sorted.reversed()
        }
    }
    LaunchedEffect(page, mediaCategory, mediaAccessGranted) {
        if (page == "media" && mediaAccessGranted) {
            val prefs = context.getSharedPreferences("rayx_media_library", android.content.Context.MODE_PRIVATE)
            val cacheKey = "items_" + mediaCategory.lowercase()
            val generationKey = "generation_" + mediaCategory.lowercase()
            mediaItems = withContext(Dispatchers.IO) { loadCachedMediaItems(prefs, cacheKey) }
            try {
                val generation = if (android.os.Build.VERSION.SDK_INT >= 30) android.provider.MediaStore.getGeneration(context, android.provider.MediaStore.VOLUME_EXTERNAL) else -1L
                val previous = prefs.getLong(generationKey, Long.MIN_VALUE)
                if (mediaItems.isEmpty() || generation < 0L || generation != previous) {
                    mediaItems = withContext(Dispatchers.IO) { queryMediaLibrary(context, mediaCategory) }
                    saveCachedMediaItems(prefs, cacheKey, generationKey, mediaItems, generation)
                }
                mediaStatus = "${mediaItems.size} ${mediaCategory.lowercase()} found. Saved library is reused until Android reports a media change."
            } catch (_: SecurityException) {
                mediaStatus = "Android limited media access. Grant access to this media category in app settings."
                mediaItems = emptyList()
            } catch (e: Exception) {
                mediaStatus = "Could not load media: " + (e.message ?: "unknown error")
            }
        }
    }
    DisposableEffect(page, mediaCategory, mediaAccessGranted) {
        if (page == "media" && mediaAccessGranted) {
            val collection = when (mediaCategory) {
                "Videos" -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                "Audio" -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val observerHandler = android.os.Handler(android.os.Looper.getMainLooper())
            val refreshTask = Runnable {
                scope.launch {
                    try {
                        val refreshed = withContext(Dispatchers.IO) { queryMediaLibrary(context, mediaCategory) }
                        mediaItems = refreshed
                        val prefs = context.getSharedPreferences("rayx_media_library", android.content.Context.MODE_PRIVATE)
                        val generation = if (android.os.Build.VERSION.SDK_INT >= 30) android.provider.MediaStore.getGeneration(context, android.provider.MediaStore.VOLUME_EXTERNAL) else -1L
                        saveCachedMediaItems(prefs, "items_" + mediaCategory.lowercase(), "generation_" + mediaCategory.lowercase(), refreshed, generation)
                        mediaStatus = "${refreshed.size} ${mediaCategory.lowercase()} found. Library updated after a device media change."
                    } catch (_: Exception) { mediaStatus = "Media library refresh failed. Reopen this section to retry." }
                }
            }
            val observer = object : android.database.ContentObserver(observerHandler) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    observerHandler.removeCallbacks(refreshTask)
                    observerHandler.postDelayed(refreshTask, 500L)
                }
            }
            context.contentResolver.registerContentObserver(collection, true, observer)
            onDispose {
                observerHandler.removeCallbacks(refreshTask)
                context.contentResolver.unregisterContentObserver(observer)
            }
        } else onDispose { }
    }
    LaunchedEffect(connectionMode, page) {
        if (page == "home" || page == "share" || page == "receive") {
            while (true) {
                isScanning = true
                try {
                    val found = withContext(Dispatchers.IO) { DeviceDiscovery.scanLocal(context) }
                    discoveredDevices = found
                    scanStatus = if (found.isEmpty()) "No local NEXORA devices found. Connect both phones to the same Wi-Fi or hotspot." else "${found.size} NEXORA device(s) detected"
                } finally {
                    isScanning = false
                }
                delay(8000)
            }
        }
    }
    LaunchedEffect(connectionMode) {
        savedPeers = loadSavedPeers(peerPrefs, connectionMode)
        ip = peerPrefs.getString("ip", "") ?: ""
        connectedName = if (peerPrefs.getBoolean("session_active", false)) peerPrefs.getString("name", "") ?: "" else ""
        while (true) {
            val prefs = context.getSharedPreferences(ReceiveService.PREFS, android.content.Context.MODE_PRIVATE)
            val nextProgress = prefs.getFloat("progress", 0f)
            val nextMessage = prefs.getString("message", "Waiting for incoming files") ?: "Waiting for incoming files"
            if (nextProgress != receiveProgress) receiveProgress = nextProgress
            if (nextMessage != receiveProgressText) receiveProgressText = nextMessage
            val sessionActive = peerPrefs.getBoolean("session_active", false)
            val approvedPeerIp = if (sessionActive) peerPrefs.getString("ip", null) else null
            val approvedPeerName = peerPrefs.getString("name", "NEXORA device") ?: "NEXORA device"
            if (!approvedPeerIp.isNullOrBlank() && connectedName.isBlank()) {
                ip = approvedPeerIp
                connectedName = approvedPeerName
                status = "Connected to " + approvedPeerName + ". Both devices can now send and receive files."
            }
            if (page == "history") {
                val nextFiles = withContext(Dispatchers.IO) {
                    (context.getExternalFilesDir("Received") ?: File(context.filesDir, "Received")).listFiles()
                        ?.filter { it.isFile && !it.name.endsWith(".part") }
                        ?.sortedByDescending { it.lastModified() } ?: emptyList()
                }
                val oldSignature = receivedFiles.joinToString("|") { "${it.absolutePath}:${it.length()}:${it.lastModified()}" }
                val newSignature = nextFiles.joinToString("|") { "${it.absolutePath}:${it.length()}:${it.lastModified()}" }
                if (oldSignature != newSignature) receivedFiles = nextFiles
            }
            delay(1200)
        }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { viewContext -> CircuitBackgroundView(viewContext, backgroundRgb, accentRgb) },
            update = { view -> view.setThemeColors(backgroundRgb, accentRgb) },
            modifier = Modifier.matchParentSize()
        )
    Column(
        Modifier.fillMaxSize().background(Color.Transparent)
    ) {
        Row(
            Modifier.fillMaxWidth().background(Color.Transparent).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple("history", "History", Icons.Rounded.History),
                Triple("apps", "Apps", Icons.Rounded.Apps),
                Triple("photos", "Photos", Icons.Rounded.Image),
                Triple("videos", "Videos", Icons.Rounded.Image),
                Triple("music", "Music", Icons.Rounded.MusicNote),
                Triple("files", "Files", Icons.Rounded.FolderOpen),
                Triple("contacts", "Contacts", Icons.Rounded.Smartphone)
            ).forEach { (target, label, icon) ->
                val selected = when (target) {
                    "photos" -> page == "media" && mediaCategory == "Images"
                    "videos" -> page == "media" && mediaCategory == "Videos"
                    "music" -> page == "media" && mediaCategory == "Audio"
                    "files" -> page == "folders"
                    "contacts" -> page == "contacts"
                    else -> page == target
                }
                Surface(
                    Modifier.clip(RoundedCornerShape(22.dp)).clickable {
                        when (target) {
                            "photos" -> { page = "media"; mediaCategory = "Images" }
                            "videos" -> { page = "media"; mediaCategory = "Videos" }
                            "music" -> { page = "media"; mediaCategory = "Audio" }
                            "files" -> page = "folders"
                            "contacts" -> page = "contacts"
                            else -> page = target
                        }
                    },
                    color = if (selected) {
                        Accent
                    } else Color.Transparent,
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(icon, contentDescription = null, tint = if (selected) AccentContent else palette.mutedText, modifier = Modifier.size(20.dp))
                        Text(label, color = if (selected) AccentContent else palette.mutedText, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
        var sectionSwipeDistance by remember { mutableFloatStateOf(0f) }
        Surface(
            Modifier.weight(1f).fillMaxWidth().pointerInput(page, mediaCategory) {
                val destinations = listOf("history", "apps", "photos", "videos", "music", "files", "contacts")
                val current = when {
                    page == "media" && mediaCategory == "Images" -> "photos"
                    page == "media" && mediaCategory == "Videos" -> "videos"
                    page == "media" && mediaCategory == "Audio" -> "music"
                    page == "folders" -> "files"
                    else -> page
                }
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, amount -> sectionSwipeDistance += amount },
                    onDragEnd = {
                        val currentIndex = destinations.indexOf(current)
                        val nextIndex = when {
                            currentIndex < 0 -> -1
                            sectionSwipeDistance <= -70f -> (currentIndex + 1).coerceAtMost(destinations.lastIndex)
                            sectionSwipeDistance >= 70f -> (currentIndex - 1).coerceAtLeast(0)
                            else -> currentIndex
                        }
                        if (nextIndex >= 0 && nextIndex != currentIndex) {
                            when (destinations[nextIndex]) {
                                "photos" -> { page = "media"; mediaCategory = "Images" }
                                "videos" -> { page = "media"; mediaCategory = "Videos" }
                                "music" -> { page = "media"; mediaCategory = "Audio" }
                                "files" -> page = "folders"
                                else -> page = destinations[nextIndex]
                            }
                        }
                        sectionSwipeDistance = 0f
                    },
                    onDragCancel = { sectionSwipeDistance = 0f }
                )
            },
            color = Color.Transparent
        ) {
        Column(Modifier.fillMaxSize().then(if (page == "media") Modifier else Modifier.verticalScroll(screenScrollState)).padding(start = if (page == "apps") 8.dp else 16.dp, top = 16.dp, end = if (page == "apps") 8.dp else 16.dp, bottom = 92.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            filePendingDelete?.let { file ->
                AlertDialog(
                    onDismissRequest = { filePendingDelete = null },
                    title = { Text("Delete received file?") },
                    text = { Text("Delete ${file.name} from NEXORA storage? This cannot be undone.") },
                    confirmButton = {
                        TextButton(onClick = {
                            val deleted = file.delete()
                            val publicDeleted = ReceivedStorage.deletePublished(context, file)
                            if (deleted) receivedFiles = receivedFiles.filterNot { it == file }
                            status = if (deleted) "Deleted ${file.name}." else if (publicDeleted > 0) "Deleted the public copy of ${file.name}; NEXORA's private copy could not be removed." else "Could not delete ${file.name}."
                            filePendingDelete = null
                        }) { Text("DELETE", color = Color(0xFFFF7777)) }
                    },
                    dismissButton = { TextButton(onClick = { filePendingDelete = null }) { Text("CANCEL") } }
                )
            }
                if (showSendConnectionChoice) {
                    AlertDialog(
                        onDismissRequest = { showSendConnectionChoice = false },
                        title = { Text("Choose a local connection") },
                        text = { Text("Choose how this phone will connect before creating its pairing QR code.") },
                        confirmButton = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    showSendConnectionChoice = false
                                    pendingSettingsAction = "send_wifi"
                                    connectionSettingsLauncher.launch(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("WI-FI TRANSFER")
                                }
                                OutlinedButton(onClick = {
                                    showSendConnectionChoice = false
                                    pendingSettingsAction = "send_hotspot"
                                    connectionSettingsLauncher.launch(Intent("android.settings.TETHER_SETTINGS"))
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Rounded.Router, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("HOTSPOT TO WI-FI TRANSFER")
                                }
                            }
                        },
                        dismissButton = { TextButton(onClick = { showSendConnectionChoice = false }) { Text("CANCEL") } }
                    )
                }
            if (page == "settings") {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("APPEARANCE", color = Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text("NEXORA and PHANTOM share these two themes. Your choice is saved automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (RayXThemeTokens.DarkThemes + RayXThemeTokens.LightThemes).forEach { theme ->
                            val selected = backgroundRgb == theme.background && accentRgb == theme.accent
                            FilterChip(
                                selected = selected,
                                onClick = { onBackgroundRgbChange(theme.background); onAccentRgbChange(theme.accent) },
                                label = { Text(theme.name, maxLines = 1) },
                                leadingIcon = {
                                    Surface(
                                        Modifier.size(14.dp),
                                        color = Color(theme.background),
                                        shape = RoundedCornerShape(50),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(theme.accent).copy(alpha = 0.55f))
                                    ) {}
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            }
            if (page == "internet") {
                WebRtcInternetScreen(
                    accent = Accent,
                    panel = Panel,
                    textColor = palette.text,
                    muted = palette.mutedText,
                    onBack = { page = "home" }
                )
            }
            if (page == "pc") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("CONNECT TO PC", color = Accent, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { page = "home" }) { Text("CLOSE") }
                    }
                    Text("Your phone and computer must be connected to the same Wi-Fi network. A phone hotspot also works if the computer joins it.", color = palette.mutedText, style = MaterialTheme.typography.bodyMedium)
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (pcUrl.isNotBlank()) {
                                val pcQr = remember(pcUrl) { createQrBitmap(pcUrl) }
                                if (pcQr != null) Image(bitmap = pcQr.asImageBitmap(), contentDescription = "NEXORA PC connection QR", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(8.dp))
                                Text("SCAN THIS CODE ON YOUR COMPUTER", color = Accent, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                Text(pcUrl.substringBefore("/?"), color = palette.text, style = MaterialTheme.typography.titleMedium)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("PIN", color = palette.mutedText, fontWeight = FontWeight.Bold)
                                    Text(pcPin, color = palette.text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                                }
                                Text("Enter the address in your computer browser and use the PIN, or scan the QR code.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                            } else {
                                CircularProgressIndicator(color = Accent)
                                Text(if (pcServerError.isBlank()) "Starting PC Connect…" else pcServerError, color = if (pcServerError.isBlank()) palette.mutedText else Accent, textAlign = TextAlign.Center)
                            }
                            if (pcServerError.isNotBlank()) {
                                OutlinedButton(onClick = { page = "home"; scope.launch { delay(150); page = "pc" } }) { Text("TRY AGAIN") }
                            }
                        }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("WHAT YOU CAN DO", color = Accent, fontWeight = FontWeight.Bold)
                            Text("• Upload files from your computer to the phone's NEXORA Received folder.\n• Browse and download files already received by NEXORA.\n• Multiple files can be uploaded in one selection.")
                            Text("Keep NEXORA open on this screen while transferring. Closing this screen stops the server and invalidates the PIN.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (page == "replicate") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("PHONE REPLICATE", color = Accent, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Build one transfer queue from several categories. Your selections stay selected as you move between sections.", color = palette.mutedText, style = MaterialTheme.typography.bodyMedium)
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("MIGRATION QUEUE", color = Accent, fontWeight = FontWeight.Bold)
                            Text("${selectedTransferItems.size} selected • ${formatBytes(selectedTotalBytes)}", color = palette.text, style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(progress = { if (selectedTransferItems.isEmpty()) 0f else 1f }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Accent.copy(alpha = 0.16f))
                            Text("Choose a category below, select multiple items (or Select All where available), then use the SEND bar at the bottom.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("CHOOSE WHAT TO MOVE", color = Accent, fontWeight = FontWeight.Bold)
                            listOf(
                                Triple("PHOTOS", "Images from your gallery", "Images"),
                                Triple("VIDEOS", "Video clips", "Videos"),
                                Triple("MUSIC", "Audio and music files", "Audio")
                            ).forEach { item ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { mediaCategory = item.third; page = "media" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Image, null, tint = Accent)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) { Text(item.first, fontWeight = FontWeight.SemiBold); Text(item.second, color = palette.mutedText, style = MaterialTheme.typography.bodySmall) }
                                    Text("OPEN", color = Accent, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            HorizontalDivider(color = Accent.copy(alpha = 0.16f))
                            listOf(
                                Triple("APPS", "Share installable APKs (not private app data)", "apps"),
                                Triple("FILES", "Browse documents and folders", "files"),
                                Triple("CONTACTS", "Share contacts as vCard files", "contacts")
                            ).forEach { item ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { page = item.third }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.FolderOpen, null, tint = Accent)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) { Text(item.first, fontWeight = FontWeight.SemiBold); Text(item.second, color = palette.mutedText, style = MaterialTheme.typography.bodySmall) }
                                    Text("OPEN", color = Accent, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Text("Important: Android does not allow NEXORA to copy another app's private data or recreate accounts. App migration sends APK installers only; some apps require split APK support or a fresh sign-in.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (page == "home") {
                Card(shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.55f)), colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HomeActionButton(
                            label = "Send",
                            icon = Icons.Rounded.Send,
                            accent = Accent,
                            panel = Panel,
                            modifier = Modifier.weight(1f),
                            onClick = { page = "files" }
                        )
                        HomeActionButton(
                            label = "Receive",
                            icon = Icons.Rounded.MoveToInbox,
                            accent = Accent,
                            panel = Panel,
                            modifier = Modifier.weight(1f),
                            onClick = {
                val wifiEnabled = runCatching { (context.applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as android.net.wifi.WifiManager).isWifiEnabled }.getOrDefault(false)
                if (ip.isBlank() && !wifiEnabled) {
                    pendingSettingsAction = "receive_wifi"
                    connectionSettingsLauncher.launch(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                } else page = "receive"
            }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.weight(1f).aspectRatio(1f).clickable {
                            context.startActivity(Intent(context, com.rayx.phantom.PhantomActivity::class.java))
                        },
                        color = Panel,
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Accent.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            HomeGhostIcon(accent = Accent, cutout = Panel, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(7.dp))
                            Text("PHANTOM", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f).aspectRatio(1f).clickable { page = "pc" },
                        color = Panel,
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Accent.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Laptop, contentDescription = "Computer", tint = Accent, modifier = Modifier.size(23.dp).align(Alignment.TopStart))
                                Icon(Icons.Rounded.Smartphone, contentDescription = "Phone", tint = Accent, modifier = Modifier.size(14.dp).align(Alignment.BottomEnd))
                            }
                            Spacer(Modifier.height(7.dp))
                            Text("CONNECT TO PC", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 9.sp, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f).aspectRatio(1f).clickable { page = "replicate" },
                        color = Panel,
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Accent.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Image(painter = painterResource(id = R.drawable.phone_replicate_icon), contentDescription = "Phone Replicate", modifier = Modifier.size(30.dp))
                            Spacer(Modifier.height(7.dp))
                            Text("PHONE REPLICATE", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 9.sp, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.weight(1f).aspectRatio(1.15f).clickable {
                            connectionMode = ConnectionMode.LOCAL
                            page = "local"
                        },
                        color = Panel,
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Accent.copy(alpha = 0.65f))
                    ) {
                        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Rounded.Wifi, contentDescription = "Local Wi-Fi transfer", tint = Accent, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(7.dp))
                            Text("LOCAL WI-FI", color = palette.text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f).aspectRatio(1.15f).clickable { page = "internet" },
                        color = Panel,
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Accent.copy(alpha = 0.65f))
                    ) {
                        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Rounded.Public, contentDescription = "Internet transfer", tint = Accent, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(7.dp))
                            Text("INTERNET", color = palette.text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            if (page == "local") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("LOCAL WI-FI TRANSFER", color = palette.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { page = "home" }) { Text("← HOME") }
                    }
                    Text("Connect to another device on the same Wi-Fi or hotspot.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                }
                val haptics = LocalHapticFeedback.current
                val reduceMotion = remember {
                    android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                }
                Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("SEND TO DEVICE", color = Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(if (connectedName.isNotBlank()) "Secure session established" else "Connect to a receiver to begin", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                            }
                            if (connectedName.isNotBlank()) Surface(shape = RoundedCornerShape(50), color = Accent.copy(alpha = 0.16f)) {
                                Text("CONNECTED", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (connectedName.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Smartphone, null, tint = Accent)
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(connectedName, fontWeight = FontWeight.SemiBold)
                                    Text(ip, color = palette.mutedText, style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = {
                                    peerPrefs.edit().remove("ip").remove("name").putBoolean("session_active", false).apply()
                                    wifiJoinController.release()
                                    hotspotWifiJoined = false
                                    ip = ""; connectedName = ""; status = "Disconnected."
                                }) { Text("DISCONNECT", color = Accent) }
                            }
                        } else {
                            Text("The receiver must approve every connection request.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                            val shake by animateFloatAsState(
                                targetValue = if (ipInvalid) 1f else 0f,
                                animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.45f, stiffness = 700f),
                                label = "invalidIpShake"
                            )

                            OutlinedTextField(
                                value = ip,
                                onValueChange = { ip = it; connectedName = ""; ipInvalid = false },
                                modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = kotlin.math.sin(shake * Math.PI * 6.0).toFloat() * 9.dp.toPx() },
                                label = { Text("Receiver IP address") },
                                placeholder = { Text(if (connectionMode == ConnectionMode.LOCAL) "192.168.1.20" else "10.147.20.8") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                isError = ipInvalid
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                OutlinedButton(onClick = {
                                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) showQrScanner = true
                                    else qrCameraPermission.launch(Manifest.permission.CAMERA)
                                }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(18.dp)) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("SCAN QR")
                                }
                                OutlinedButton(onClick = { showMyQrSheet = true }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(18.dp)) {
                                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("SHOW MY QR")
                                }
                            }
                            Button(onClick = {
                                if (ip.isBlank()) {
                                    ipInvalid = true
                                    scope.launch { delay(420); ipInvalid = false }
                                } else {
                                    val target = ip.trim()
                                    scope.launch {
                                        connectingIp = target; status = "Requesting permission from " + target + "…"
                                        val result = withContext(Dispatchers.IO) { DeviceDiscovery.connect(target, connectionMode) }
                                        if (result.accepted) {
                                            ip = result.peerIp; connectedName = result.name
                                            peerPrefs.edit().putString("ip", result.peerIp).putString("name", result.name).putBoolean("session_active", true).apply()
                                            savedPeers = savePeer(peerPrefs, connectionMode, result.peerIp, result.name)
                                            status = "Connected to " + result.name + ". Both devices can now send and receive files."
                                        } else {
                                            connectedName = ""
                                            peerPrefs.edit().remove("ip").remove("name").putBoolean("session_active", false).apply()
                                            status = result.message
                                        }
                                        connectingIp = ""
                                    }
                                }
                            }, enabled = connectingIp.isBlank(), modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(18.dp)) {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (connectingIp.isNotBlank()) "WAITING FOR APPROVAL…" else "CONNECT")
                            }
                        }
                        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy && ip.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(50)) {
                            Icon(Icons.Rounded.CloudUpload, null); Spacer(Modifier.width(8.dp)); Text(if (busy) "TRANSFERRING…" else "CHOOSE FILE & SEND")
                        }
                        if (busy || sendProgressText.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TransferItemIcon(context, activeTransferName.ifBlank { "transfer.bin" }, uri = activeTransferUri,
                                    modifier = Modifier.size(46.dp), progress = if (busy) sendProgress else null,
                                    completed = !busy && sendProgressText.startsWith("Sent "), accent = Accent)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(activeTransferName.ifBlank { "Preparing transfer…" }, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                    LinearProgressIndicator(progress = { sendProgress }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Accent.copy(alpha = 0.18f))
                                    Text(sendProgressText, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("RECEIVING", color = Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        val incomingName = receiveProgressText.substringAfter("Receiving ", "").substringBefore(" •").ifBlank {
                            receiveProgressText.substringAfter("Received and saved: ", "").ifBlank { "Incoming file" }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TransferItemIcon(context, incomingName, modifier = Modifier.size(46.dp),
                                progress = if (receiveProgressText.startsWith("Receiving ")) receiveProgress else null,
                                completed = receiveProgressText.startsWith("Received and saved:"), accent = Accent)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                LinearProgressIndicator(progress = { receiveProgress }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Accent.copy(alpha = 0.18f))
                                Text(receiveProgressText, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text("Incoming requests appear here. Approve the sender on this device.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (showMyQrSheet) {
                    ModalBottomSheet(onDismissRequest = { showMyQrSheet = false }, containerColor = Panel) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("PAIR WITH QR", color = Accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Let the other phone scan this code. They will still need your approval.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                            qrPayload?.let { payload ->
                                val qrBitmap = remember(payload.token) { createQrBitmap(payload.toJson()) }
                                if (qrBitmap != null) Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "NEXORA pairing QR code", modifier = Modifier.size(236.dp).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(10.dp))
                                Text(payload.deviceName, fontWeight = FontWeight.SemiBold)
                                Text("${payload.ip}:${payload.port} • ${payload.mode.title}", color = palette.mutedText, style = MaterialTheme.typography.labelSmall)
                            } ?: CircularProgressIndicator(color = Accent)
                            Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawArc(Accent.copy(alpha = 0.2f), -90f, 360f, false, style = Stroke(width = 5.dp.toPx()))
                                    drawArc(Accent, -90f, 360f * (qrSecondsRemaining / 60f), false, style = Stroke(width = 5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                                }
                                Text("${qrSecondsRemaining}s", color = Accent, fontWeight = FontWeight.Bold)
                            }
                            Text("The code refreshes automatically every 60 seconds.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (showQrScanner) {
                    QrScannerDialog(accent = Accent, onDismiss = { showQrScanner = false }, onScanned = { raw ->
                        showQrScanner = false
                        val hotspotPairing = parseRayXHotspotPayload(raw)
                        if (hotspotPairing != null) {
                            scannedHotspot = hotspotPairing
                            hotspotWifiJoined = false
                            connectionMode = ConnectionMode.LOCAL
                            ip = hotspotPairing.ip
                            val requiredPermission = if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, requiredPermission) != PackageManager.PERMISSION_GRANTED) {
                                wifiJoinPermissionLauncher.launch(requiredPermission)
                            } else {
                                wifiJoinController.join(
                                    hotspotPairing,
                                    onConnecting = { status = "Approve Android's Wi-Fi prompt to join " + hotspotPairing.ssid + "…" },
                                    onConnected = { hotspotWifiJoined = true; status = "Joined receiver Wi-Fi. Tap Connect to request receiver approval." },
                                    onError = { message -> status = message; hotspotWifiJoined = false }
                                )
                            }
                        } else {
                            val pairing = parseRayXPairingPayload(raw)
                            if (pairing == null) status = "That QR code is not a valid NEXORA pairing code."
                            else if (pairing.expiresAt <= System.currentTimeMillis()) status = "That pairing code has expired. Ask the other phone to show a new QR code."
                            else {
                                connectionMode = ConnectionMode.LOCAL
                                ip = pairing.ip
                                connectingIp = pairing.ip
                                status = "Requesting approval from " + pairing.deviceName + "…"
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { DeviceDiscovery.connect(pairing.ip, ConnectionMode.LOCAL, pairing.token) }
                                    if (result.accepted) {
                                        ip = result.peerIp
                                        connectedName = result.name.ifBlank { pairing.deviceName }
                                        localPeerPrefs.edit().putString("ip", result.peerIp).putString("name", connectedName).putBoolean("session_active", true).apply()
                                        savedPeers = savePeer(localPeerPrefs, ConnectionMode.LOCAL, result.peerIp, connectedName)
                                        status = "Connected to " + connectedName + ". Both devices can now send and receive files."
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    } else { connectedName = ""; status = result.message }
                                    connectingIp = ""
                                }
                            }
                        }
                    })
                }
        peerBeingEdited?.let { peer ->
            val avatarChoices = listOf(0xFFC8F0E0.toInt(), 0xFF9CCBFF.toInt(), 0xFFFFC98A.toInt(), 0xFFD7B8FF.toInt(), 0xFFFFA6B8.toInt())
            AlertDialog(
                onDismissRequest = { peerBeingEdited = null },
                title = { Text("Edit favorite device") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(value = peerNicknameDraft, onValueChange = { peerNicknameDraft = it.take(32) },
                            label = { Text("Device nickname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Avatar color", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            avatarChoices.forEach { colorValue ->
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(Color(colorValue))
                                    .clickable { peerAvatarDraft = colorValue }, contentAlignment = Alignment.Center) {
                                    if (peerAvatarDraft == colorValue) Text("✓", color = Color(0xFF07110F), fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val updated = peer.copy(nickname = peerNicknameDraft.trim(), avatarColor = peerAvatarDraft)
                        savedPeers = updateSavedPeer(peerPrefs, connectionMode, updated)
                        peerBeingEdited = null
                    }) { Text("SAVE") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            savedPeers = savedPeers.filterNot { it.ip == peer.ip }
                            val array = org.json.JSONArray()
                            savedPeers.forEach { item ->
                                array.put(org.json.JSONObject().put("name", item.name).put("ip", item.ip).put("version", item.version)
                                    .put("nickname", item.nickname).put("avatarColor", item.avatarColor))
                            }
                            peerPrefs.edit().putString("saved_peers", array.toString()).apply()
                            peerBeingEdited = null
                        }) { Text("REMOVE") }
                        TextButton(onClick = { peerBeingEdited = null }) { Text("CANCEL") }
                    }
                }
            )
        }
                scannedHotspot?.let { hotspot ->
                    AlertDialog(
                        onDismissRequest = { scannedHotspot = null },
                        title = { Text("Join receiver Wi-Fi") },
                        text = { Text(if (hotspotWifiJoined) "Connected to ${hotspot.ssid}. NEXORA is ready to request approval from ${hotspot.ip}. Close this message and tap Connect." else "Network: ${hotspot.ssid}\nPassword: ${hotspot.password}\n\n${status}\n\nIf automatic joining is unavailable, open Wi-Fi settings and join manually. Receiver address: ${hotspot.ip}.") },
                        confirmButton = {
                            TextButton(onClick = {
                                scannedHotspot = null
                                if (!hotspotWifiJoined) {
                                    try { context.startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) }
                                    catch (_: Exception) { status = "Open Wi-Fi settings and join ${hotspot.ssid} manually." }
                                }
                            }) { Text(if (hotspotWifiJoined) "CONTINUE" else "OPEN WI-FI SETTINGS") }
                        },
                        dismissButton = { TextButton(onClick = { scannedHotspot = null }) { Text("CLOSE") } }
                    )
                }
                if (cameraPermissionDenied) {
                    AlertDialog(onDismissRequest = { cameraPermissionDenied = false }, title = { Text("Camera permission needed") },
                        text = { Text("NEXORA uses the camera only to scan another device's pairing QR. You can still connect by entering the receiver IP manually below.") },
                        confirmButton = { TextButton(onClick = { cameraPermissionDenied = false; qrCameraPermission.launch(Manifest.permission.CAMERA) }) { Text("TRY AGAIN") } },
                        dismissButton = { TextButton(onClick = { cameraPermissionDenied = false }) { Text("USE IP INSTEAD") } })
                }
                if (showConnectionHelp) {
                    ModalBottomSheet(onDismissRequest = { showConnectionHelp = false }, containerColor = Panel) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("CONNECTING WITH NEXORA", color = Accent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("LOCAL WI-FI", fontWeight = FontWeight.Bold)
                            Text("1. Connect both phones to the same Wi-Fi or hotspot.\n2. Keep NEXORA open on both phones.\n3. Choose the discovered phone, or enter its local IP.")
                            HorizontalDivider(color = Accent.copy(alpha = 0.2f))
                            Text("The receiver always gets a connection request and must approve it before the session starts.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (page == "share") {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    ShareToScreen(
                        files = sharedFiles,
                        favorites = savedPeers,
                        nearby = discoveredDevices,
                        preferredDeviceIp = incomingDirectShareIp,
                        accent = Accent,
                        panel = Panel,
                        onCancel = { page = "home"; sharedFiles = emptyList() },
                        onSend = { device ->
                            if (!busy && sharedFiles.isNotEmpty()) scope.launch {
                                busy = true
                                connectingIp = device.ip
                                status = "Requesting approval from ${device.name}…"
                                val connection = withContext(Dispatchers.IO) { DeviceDiscovery.connect(device.ip, device.mode) }
                                if (!connection.accepted) {
                                    status = connection.message
                                    connectingIp = ""
                                    busy = false
                                } else {
                                    val targetPrefs = localPeerPrefs
                                    targetPrefs.edit().putString("ip", connection.peerIp).putString("name", connection.name.ifBlank { device.name }).putBoolean("session_active", true).apply()
                                    ip = connection.peerIp
                                    connectedName = connection.name.ifBlank { device.name }
                                    connectionMode = device.mode
                                    savedPeers = savePeer(targetPrefs, device.mode, connection.peerIp, connectedName)
                                    var completed = 0
                                    for (file in sharedFiles) {
                                        status = "Sending ${file.name}…"
                                        activeTransferName = file.name
                                        activeTransferUri = file.uri
                                        sendProgress = 0f
                                        val result = withContext(Dispatchers.IO) {
                                            sendFile(context, connection.peerIp, file.uri, device.mode) { sent, total ->
                                                scope.launch {
                                                    sendProgress = if (total > 0) sent.toFloat() / total else 0f
                                                    sendProgressText = "Sending ${file.name}: ${formatBytes(sent)} / ${formatBytes(total)}"
                                                }
                                            }
                                        }
                                        sentHistory = recordSentHistory(context, "Shared: ${file.name} • ${result}")
                                        if (!result.startsWith("Sent ")) {
                                            status = result
                                            break
                                        }
                                        completed++
                                    }
                                    if (completed == sharedFiles.size) status = "Sent all ${completed} shared file(s) to ${connectedName}."
                                    connectingIp = ""
                                    busy = false
                                    sharedFiles = emptyList()
                                    page = "home"
                                }
                            }
                        }
                    )
                }
            }
            if (page == "receive") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Receive files", color = palette.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Keep NEXORA open while another device connects and sends files.", color = palette.mutedText, style = MaterialTheme.typography.bodyMedium)
                    Text(if (isScanning) "SCANNING FOR NEARBY DEVICES…" else scanStatus, color = Accent, style = MaterialTheme.typography.labelMedium)
                    discoveredDevices.forEach { device ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).clickable {
                            connectionMode = device.mode
                            ip = device.ip
                            connectingIp = device.ip
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { DeviceDiscovery.connect(device.ip, device.mode) }
                                if (result.accepted) {
                                    ip = result.peerIp
                                    connectedName = result.name.ifBlank { device.name }
                                    localPeerPrefs.edit().putString("ip", result.peerIp).putString("name", connectedName).putBoolean("session_active", true).apply()
                                    savedPeers = savePeer(localPeerPrefs, device.mode, result.peerIp, connectedName)
                                    status = "Connected to " + connectedName + ". Ready to receive."
                                } else status = result.message
                                connectingIp = ""
                            }
                        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Smartphone, contentDescription = null, tint = Accent)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) { Text(device.name, color = palette.text, fontWeight = FontWeight.SemiBold); Text(device.ip, color = palette.mutedText, style = MaterialTheme.typography.labelSmall) }
                            Text(if (connectingIp == device.ip) "CONNECTING…" else "CONNECT", color = Accent, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.CallReceived, contentDescription = null, tint = Accent, modifier = Modifier.size(42.dp))
                            Text("Your device is ready to receive", color = palette.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Connection mode: Local Wi-Fi", color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { showMyQrSheet = true }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                                Text("SHOW CONNECTION QR")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (hotspotInfo == null && !hotspotBusy) {
                                        val requiredPermission = if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
                                        if (androidx.core.content.ContextCompat.checkSelfPermission(context, requiredPermission) != PackageManager.PERMISSION_GRANTED) {
                                            hotspotPermissionLauncher.launch(arrayOf(requiredPermission))
                                        } else {
                                            hotspotBusy = true
                                            hotspotStatus = "Asking Android to create a temporary Wi-Fi network…"
                                            hotspotController.start(
                                                onReady = { info ->
                                                    hotspotInfo = info
                                                    hotspotBusy = false
                                                    hotspotStatus = "Hotspot ready. Connect the other device to this network, then use the address below."
                                                },
                                                onStopped = {
                                                    hotspotInfo = null
                                                    hotspotBusy = false
                                                    hotspotStatus = "Hotspot stopped."
                                                },
                                                onError = { message ->
                                                    hotspotBusy = false
                                                    hotspotStatus = message
                                                }
                                            )
                                        }
                                    } else if (hotspotInfo != null) {
                                        hotspotController.stop()
                                        hotspotInfo = null
                                        hotspotStatus = "Hotspot stopped."
                                    }
                                },
                                enabled = !hotspotBusy,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text(if (hotspotInfo != null) "STOP NEXORA HOTSPOT" else if (hotspotBusy) "STARTING HOTSPOT…" else "CREATE WI-FI HOTSPOT")
                            }
                            Text(hotspotStatus, color = palette.mutedText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                            hotspotInfo?.let { info ->
                                val hotspotQr = remember(info) { createQrBitmap(info.qrPayload(android.os.Build.MODEL ?: "Android device")) }
                                if (hotspotQr != null) Image(bitmap = hotspotQr.asImageBitmap(), contentDescription = "NEXORA hotspot Wi-Fi QR", modifier = Modifier.size(190.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(8.dp))
                                Text("NETWORK: ${info.ssid}", color = Accent, fontWeight = FontWeight.Bold)
                                Text("PASSWORD: ${info.password}", color = palette.text, style = MaterialTheme.typography.bodySmall)
                                Text("NEXORA ADDRESS: ${info.ip}:${info.port}", color = palette.text, style = MaterialTheme.typography.bodySmall)
                                Text("Scan the QR to read the Wi-Fi details, join this network in Android Wi-Fi settings, then connect using the NEXORA address above. Android requires the joining device to approve the Wi-Fi connection.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                            }
                            Text("The sender must scan your code or enter your address, then you approve the connection.", color = palette.mutedText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Incoming transfer", color = Accent, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            val incomingName = receiveProgressText.substringAfter("Receiving ", "").substringBefore(" •").ifBlank { "Waiting for sender…" }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TransferItemIcon(context, incomingName, modifier = Modifier.size(48.dp), progress = if (receiveProgressText.startsWith("Receiving ")) receiveProgress else null, completed = receiveProgressText.startsWith("Received and saved:"), accent = Accent)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(incomingName, color = palette.text, maxLines = 1)
                                    LinearProgressIndicator(progress = { receiveProgress }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Accent.copy(alpha = 0.18f))
                                    Text(receiveProgressText.ifBlank { "No active transfer" }, color = palette.mutedText, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
            if (page == "files") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("YOUR FILES", color = Accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Choose what you want to browse or share from this device.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { page = "media"; mediaCategory = "Images" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Image, null, tint = Accent, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) { Text("Photos & media", fontWeight = FontWeight.SemiBold); Text("Images, videos and music", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { page = "media"; mediaCategory = "Videos" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Image, null, tint = Accent, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) { Text("Videos", fontWeight = FontWeight.SemiBold); Text("Browse and select video clips", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { page = "media"; mediaCategory = "Audio" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.MusicNote, null, tint = Accent, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) { Text("Music", fontWeight = FontWeight.SemiBold); Text("Browse songs and audio files", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { page = "apps" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Apps, null, tint = Accent, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) { Text("Installed apps", fontWeight = FontWeight.SemiBold); Text("Select and share APK files", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { page = "folders" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.FolderOpen, null, tint = Accent, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) { Text("Shared folders", fontWeight = FontWeight.SemiBold); Text("Browse Downloads and selected folders", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (page == "apps") {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("APPS", color = Accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        }
                        Text("Apps refresh automatically every minute.", style = MaterialTheme.typography.bodySmall, color = palette.mutedText)
                        val lastAppScan = context.getSharedPreferences("rayx_app_library", android.content.Context.MODE_PRIVATE).getLong("last_scan_at", 0L)
                        Text(if (lastAppScan > 0L) "${installedApps.size} apps • Last scan: " + java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(lastAppScan)) else "${installedApps.size} apps • First scan pending", color = Accent, style = MaterialTheme.typography.labelSmall)
                        if (selectedTransferItems.keys.any { it.startsWith("app:") }) OutlinedButton(onClick = {
                            val next = selectedTransferItems.toMutableMap()
                            installedApps.forEach { app ->
                                val apk = File(app.apkPath)
                                if (apk.exists()) {
                                    val key = "app:" + app.packageName
                                    next[key] = SelectedTransferItem(key, app.label + ".apk", FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), app.hasSplits)
                                }
                            }
                            selectedTransferItems = next
                            selectionMode = true
                        }, enabled = installedApps.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) { Text("SELECT ALL APPS") }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("INSTALLED APPS", color = Accent, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text("Tap to select • Long press for info", color = palette.mutedText, style = MaterialTheme.typography.labelSmall)
                    }
                        BrowserTools(sort = browserSort, onSort = { browserSort = it }, ascending = browserAscending, onAscending = { browserAscending = it }, grid = browserGrid, onGrid = { browserGrid = it }, accent = Accent)
                        val userApps = installedApps.filter { !it.isSystem }.let { list -> if (browserSort == "Size") list.sortedBy { it.apkSize }.let { if (browserAscending) it else it.reversed() } else list.sortedBy { it.label.lowercase() }.let { if (browserAscending) it else it.reversed() } }
                        if (!browserGrid) {
                            userApps.forEach { app ->
                                val key = "app:" + app.packageName
                                val chosen = selectedTransferItems.containsKey(key)
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (chosen) Accent.copy(alpha = 0.16f) else Color.Transparent).combinedClickable(onClick = { val apk = File(app.apkPath); if (apk.exists()) toggleSelection(SelectedTransferItem(key, app.label + ".apk", FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk), app.hasSplits)) else status = "Cached APK missing. Scan apps again." }, onLongClick = { selectedAppInfo = app }).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Image(bitmap = app.icon.asImageBitmap(), contentDescription = app.label, modifier = Modifier.size(42.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) { Text(app.label, maxLines = 1); Text(formatBytes(app.apkSize) + " • " + java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(app.lastUpdated)), color = palette.mutedText, style = MaterialTheme.typography.labelSmall) }
                                    Surface(color = if (chosen) Accent else Panel, shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(30.dp).clickable(enabled = !busy) { val apk = File(app.apkPath); if (apk.exists()) toggleSelection(SelectedTransferItem(key, "${app.label}.apk", FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), app.hasSplits)) }) {
                                        Box(contentAlignment = Alignment.Center) { NexoraSelectionCheck(selected = chosen, accent = Accent) }
                                    }
                                }
                            }
                        } else userApps.chunked(4).forEach { appRow ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                appRow.forEach { app ->
                                    val key = "app:${app.packageName}"
                                    val chosen = selectedTransferItems.containsKey(key)
                                    Box(Modifier.weight(1f).height(128.dp).clip(MaterialTheme.shapes.medium)
                                        .background(if (chosen) Accent.copy(alpha = 0.16f) else Color.Transparent)
                                        .combinedClickable(enabled = !busy, onClick = {
                                            val apk = File(app.apkPath)
                                            if (apk.exists()) toggleSelection(SelectedTransferItem(key, "${app.label}.apk", FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), app.hasSplits))
                                            else status = "Cached APK missing. Scan apps again."
                                        }, onLongClick = { selectedAppInfo = app })
                                        .padding(vertical = 8.dp), contentAlignment = Alignment.TopEnd) {
                                        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Surface(shape = MaterialTheme.shapes.large, color = Color.Black.copy(alpha = 0.16f), shadowElevation = 4.dp) {
                                                Image(bitmap = app.icon.asImageBitmap(), contentDescription = app.label, modifier = Modifier.size(60.dp).padding(2.dp))
                                            }
                                            Text(app.label, fontWeight = FontWeight.SemiBold, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                            Text(formatBytes(app.apkSize), color = palette.mutedText, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Surface(color = if (chosen) Accent else Panel, shape = androidx.compose.foundation.shape.CircleShape, shadowElevation = 3.dp, modifier = Modifier.padding(3.dp).size(24.dp).clickable(enabled = !busy) { val apk = File(app.apkPath); if (apk.exists()) toggleSelection(SelectedTransferItem(key, "${app.label}.apk", FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), app.hasSplits)) }) {
                                            Box(contentAlignment = Alignment.Center) { NexoraSelectionCheck(selected = chosen, accent = Accent) }
                                        }
                                    }
                                }
                                repeat(4 - appRow.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Text("SYSTEM APPS", color = Accent, style = MaterialTheme.typography.labelLarge)
                        val systemApps = installedApps.filter { it.isSystem }
                        systemApps.chunked(4).forEach { appRow ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                appRow.forEach { app ->
                                    val key = "app:${app.packageName}"
                                    val chosen = selectedTransferItems.containsKey(key)
                                    Box(Modifier.weight(1f).height(112.dp).clip(MaterialTheme.shapes.medium)
                                        .background(if (chosen) Accent.copy(alpha = 0.16f) else Color.Transparent)
                                        .combinedClickable(enabled = !busy, onClick = {
                                            val apk = File(app.apkPath)
                                            if (apk.exists()) toggleSelection(SelectedTransferItem(key, "${app.label}.apk", FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), app.hasSplits))
                                            else status = "Cached APK missing. Scan apps again."
                                        }, onLongClick = { selectedAppInfo = app })
                                        .padding(vertical = 8.dp), contentAlignment = Alignment.TopEnd) {
                                        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Surface(shape = MaterialTheme.shapes.large, color = Color.Black.copy(alpha = 0.16f), shadowElevation = 4.dp) {
                                                Image(bitmap = app.icon.asImageBitmap(), contentDescription = app.label, modifier = Modifier.size(52.dp).padding(2.dp))
                                            }
                                            Text(app.label, fontWeight = FontWeight.SemiBold, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                            Text(formatBytes(app.apkSize), color = palette.mutedText, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Surface(color = if (chosen) Accent else Panel, shape = androidx.compose.foundation.shape.CircleShape, shadowElevation = 3.dp, modifier = Modifier.padding(3.dp).size(24.dp).clickable(enabled = !busy) { val apk = File(app.apkPath); if (apk.exists()) toggleSelection(SelectedTransferItem(key, "${app.label}.apk", FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk), app.hasSplits)) }) {
                                            Box(contentAlignment = Alignment.Center) { NexoraSelectionCheck(selected = chosen, accent = Accent) }
                                        }
                                    }
                                }
                                repeat(4 - appRow.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                if (showUninstallConfirm) {
            val chosenApps = selectedTransferItems.values.filter { it.key.startsWith("app:") }
            val removable = chosenApps.map { it.key.removePrefix("app:") }.filter { pkg -> installedApps.any { it.packageName == pkg && !it.isSystem } }
            AlertDialog(onDismissRequest = { showUninstallConfirm = false }, title = { Text("Uninstall selected apps?") },
                text = { Text("Android will ask you to confirm each of the ${removable.size} app uninstalls. System apps cannot be uninstalled here.") },
                confirmButton = { TextButton(onClick = {
                    showUninstallConfirm = false
                    pendingUninstallPackages = removable
                    uninstallIndex = 0
                }) { Text("CONTINUE") } },
                dismissButton = { TextButton(onClick = { showUninstallConfirm = false }) { Text("CANCEL") } })
        }
        if (showMediaDeleteConfirm) {
            val mediaSelection = selectedTransferItems.values.filter { it.key.startsWith("media:") }
            AlertDialog(onDismissRequest = { showMediaDeleteConfirm = false }, title = { Text("Delete selected media?") },
                text = { Text("Permanently delete ${mediaSelection.size} selected item(s) from this device? This cannot be undone.") },
                confirmButton = { TextButton(onClick = {
                    showMediaDeleteConfirm = false
                    val targets = mediaSelection.map { it.uri }
                    scope.launch {
                        var deleted = 0
                        targets.forEach { uri ->
                            val result = withContext(Dispatchers.IO) { runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false) }
                            if (result) deleted++
                        }
                        mediaItems = mediaItems.filterNot { item -> targets.contains(item.uri) }
                        selectedTransferItems = emptyMap(); selectionMode = false
                        status = "Deleted $deleted of ${targets.size} selected media item(s)."
                    }
                }) { Text("DELETE") } },
                dismissButton = { TextButton(onClick = { showMediaDeleteConfirm = false }) { Text("CANCEL") } })
        }
        selectedAppInfo?.let { app ->
                    AlertDialog(onDismissRequest = { selectedAppInfo = null }, title = { Text(app.label) },
                        text = { Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Package: ${app.packageName}"); Text("Version: ${app.version} (${app.versionCode})")
                            Text("Base APK: ${formatBytes(app.apkSize)}")
                            Text(if (app.isSystem) "System application" else "User-installed application")
                            Text(if (app.hasSplits) "Split APK detected" else "Single APK")
                            Text("Requested permissions:")
                            Text(app.permissions.take(12).joinToString("\n").ifBlank { "No permissions listed" }, style = MaterialTheme.typography.bodySmall)
                            if (app.permissions.size > 12) Text("and ${app.permissions.size - 12} more…", style = MaterialTheme.typography.bodySmall)
                        } }, confirmButton = { TextButton(onClick = { selectedAppInfo = null }) { Text("CLOSE") } })
                }
            }
            if (page == "contacts") {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("CONTACTS", color = Accent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (!contactsGranted) {
                            Text("NEXORA needs contacts permission to show names and phone numbers.")
                            Button(onClick = { contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS) }) { Text("ALLOW CONTACTS ACCESS") }
                        } else {
                            Text(contactsStatus, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                            BrowserTools(sort = browserSort, onSort = { browserSort = it }, ascending = browserAscending, onAscending = { browserAscending = it }, grid = false, onGrid = { }, accent = Accent, showView = false)
                            val shown = contacts.let { list -> if (browserSort == "Date") list else list.sortedBy { it.name.lowercase() }.let { if (browserAscending) it else it.reversed() } }
                            shown.forEach { contact ->
                                val key = "contact:" + contact.id
                                val chosen = selectedTransferItems.containsKey(key)
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (chosen) Accent.copy(alpha = 0.16f) else Panel).clickable { toggleSelection(SelectedTransferItem(key, contact.name + ".vcf", contact.uri)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Smartphone, null, tint = Accent, modifier = Modifier.size(30.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) { Text(contact.name, maxLines = 1); Text(contact.phone.ifBlank { "No phone number" }, color = Color.LightGray, style = MaterialTheme.typography.labelSmall) }
                                    if (chosen) Text("✓", color = Accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            if (page == "media") {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("MEDIA LIBRARY", color = Accent, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            Text("${selectedTransferItems.keys.count { it.startsWith("media:") }} selected", color = Accent, style = MaterialTheme.typography.labelSmall)
                        }
                        Text("Select multiple images, videos or audio tracks using the check buttons on each item.", style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("Images", "Videos", "Audio").forEach { category ->
                                val chosen = mediaCategory == category
                                Surface(Modifier.weight(1f).height(34.dp).clip(MaterialTheme.shapes.large).clickable { mediaCategory = category }, color = if (chosen) Accent.copy(alpha = 0.22f) else Color.Transparent, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, if (chosen) Accent else Accent.copy(alpha = 0.25f))) {
                                    Box(contentAlignment = Alignment.Center) { Text(category, maxLines = 1, style = MaterialTheme.typography.labelSmall, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium) }
                                }
                            }
                        }
                        if (!mediaAccessGranted) {
                            Button(onClick = {
                                val permissions = if (android.os.Build.VERSION.SDK_INT >= 34) arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO, android.Manifest.permission.READ_MEDIA_AUDIO, android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                                else if (android.os.Build.VERSION.SDK_INT >= 33) arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO, android.Manifest.permission.READ_MEDIA_AUDIO)
                                else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                                mediaPermissionLauncher.launch(permissions)
                            }, modifier = Modifier.fillMaxWidth()) { Text("GRANT MEDIA ACCESS") }
                        }
                        Text(mediaStatus, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        BrowserTools(sort = browserSort, onSort = { browserSort = it }, ascending = browserAscending, onAscending = { browserAscending = it }, grid = browserGrid, onGrid = { browserGrid = it }, accent = Accent)
                        OutlinedButton(onClick = {
                            val next = selectedTransferItems.toMutableMap()
                            visibleMedia.forEach { item ->
                                val key = "media:${item.uri}"
                                next[key] = SelectedTransferItem(key, item.name, item.uri)
                            }
                            selectedTransferItems = next
                            selectionMode = true
                        }, enabled = visibleMedia.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) { Text("SELECT ALL VISIBLE ${mediaCategory.uppercase()}") }
                        if (mediaCategory == "Audio") {
                            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(visibleMedia, key = { it.uri.toString() }) { item ->
                                    val key = "media:" + item.uri
                                    val chosen = selectedTransferItems.containsKey(key)
                                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (chosen) Accent.copy(alpha = 0.16f) else Color.Transparent).clickable { if (selectionMode) toggleSelection(SelectedTransferItem(key, item.name, item.uri)) else activePlayerItem = item }.padding(vertical = 10.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        TransferItemIcon(context, item.name, uri = item.uri, mime = item.mime, modifier = Modifier.size(42.dp), accent = Accent)
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) { Text(item.name, maxLines = 2); Text(formatBytes(item.size) + " • " + item.mime, color = Color.LightGray, style = MaterialTheme.typography.labelSmall) }
                                        Surface(color = if (chosen) Accent else Panel, shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(30.dp).clickable(enabled = !busy) { toggleSelection(SelectedTransferItem(key, item.name, item.uri)) }) { Box(contentAlignment = Alignment.Center) { NexoraSelectionCheck(selected = chosen, accent = Accent) } }
                                    }
                                    HorizontalDivider(color = Accent.copy(alpha = 0.12f))
                                }
                            }
                        } else if (browserGrid) {
                            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(5), modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(visibleMedia, key = { _, item -> item.uri.toString() }) { index, item ->
                                    NexoraStaggeredItem(index) {
                                        val key = "media:" + item.uri
                                        val chosen = selectedTransferItems.containsKey(key)
                                        MediaGridTile(item = item, isVideo = mediaCategory == "Videos", onClick = { if (selectionMode) toggleSelection(SelectedTransferItem(key, item.name, item.uri)) else if (mediaCategory == "Images") selectedImagePreview = item else activePlayerItem = item }, isSelected = chosen, onToggleSelection = { toggleSelection(SelectedTransferItem(key, item.name, item.uri)) })
                                    }
                                }
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                items(visibleMedia, key = { it.uri.toString() }) { item ->
                                    val key = "media:" + item.uri
                                    val chosen = selectedTransferItems.containsKey(key)
                                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (chosen) Accent.copy(alpha = 0.16f) else Panel).clickable { if (selectionMode) toggleSelection(SelectedTransferItem(key, item.name, item.uri)) else if (mediaCategory == "Images") selectedImagePreview = item else activePlayerItem = item }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                        TransferItemIcon(context, item.name, uri = item.uri, mime = item.mime, modifier = Modifier.size(42.dp), accent = Accent)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) { Text(if (mediaCategory == "Videos") "VIDEO" else "IMAGE", maxLines = 1); Text(formatBytes(item.size), color = Color.LightGray, style = MaterialTheme.typography.labelSmall) }
                                        Surface(color = if (chosen) Accent else Panel, shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(28.dp).clickable(enabled = !busy) { toggleSelection(SelectedTransferItem(key, item.name, item.uri)) }) { Box(contentAlignment = Alignment.Center) { NexoraSelectionCheck(selected = chosen, accent = Accent) } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (page == "folders") {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("INTERNAL STORAGE", color = Accent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(folderStatus, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        BrowserTools(sort = browserSort, onSort = { browserSort = it }, ascending = browserAscending, onAscending = { browserAscending = it }, grid = false, onGrid = { }, accent = Accent, showView = false)
                        val shownFiles = folderItems.let { list -> when (browserSort) { "Size" -> list.sortedBy { it.size }; "Date" -> list.sortedBy { it.modified }; else -> list.sortedBy { it.name.lowercase() } }.let { if (browserAscending) it else it.reversed() } }
                        OutlinedButton(onClick = {
                            val next = selectedTransferItems.toMutableMap()
                            shownFiles.forEach { item ->
                                val key = "folder:" + item.uri.toString()
                                next[key] = SelectedTransferItem(key, item.name, item.uri)
                            }
                            selectedTransferItems = next
                            selectionMode = true
                        }, enabled = shownFiles.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) { Text("SELECT ALL VISIBLE FILES") }
                        shownFiles.forEach { item ->
                            val key = "folder:" + item.uri.toString()
                            val chosen = selectedTransferItems.containsKey(key)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (chosen) Accent.copy(alpha = 0.16f) else Panel).clickable { toggleSelection(SelectedTransferItem(key, item.name, item.uri)) }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                TransferItemIcon(context, item.name, uri = item.uri, mime = item.mime, modifier = Modifier.size(42.dp), accent = Accent)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) { Text(item.name, maxLines = 1); Text(formatBytes(item.size), color = Color.LightGray, style = MaterialTheme.typography.labelSmall) }
                                if (chosen) Text("✓", color = Accent)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("CHOOSE FOLDER") }
                            OutlinedButton(onClick = { folderCategory = "Downloads"; folderPicker.launch(null) }, modifier = Modifier.weight(1f)) { Text("DOWNLOADS") }
                        }
                        Text(if (selectedFolderUri == null) "No shared folder selected yet." else "Shared folder is active and refreshes automatically.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        Text("Browse your phone storage with Android's file browser. Choose any file and NEXORA will send it to your connected device.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Icon(Icons.Rounded.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("BROWSE INTERNAL STORAGE")
                        }
                        Text(if (ip.isBlank()) "Connect to a receiver before selecting a file." else "Connected to $connectedName. Select a file to send.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (selectedImagePreview != null) {
                val preview = selectedImagePreview!!
                Dialog(onDismissRequest = { selectedImagePreview = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    var bitmap by remember(preview.uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
                    LaunchedEffect(preview.uri) {
                        bitmap = withContext(Dispatchers.IO) {
                            try {
                                val resolver = context.contentResolver
                                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                resolver.openInputStream(preview.uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                                val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                                val sample = Integer.highestOneBit((largest / 4096).coerceAtLeast(1))
                                val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                                resolver.openInputStream(preview.uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                            } catch (_: Exception) { null }
                        }
                    }
                    Column(Modifier.fillMaxSize().background(Color.Black).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("IMAGE", color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                            TextButton(onClick = { selectedImagePreview = null }) { Text("CLOSE", color = Color.White) }
                        }
                        var swipeDistance by remember(preview.uri) { mutableFloatStateOf(0f) }
                        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(preview.uri, mediaItems) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { _, amount -> swipeDistance += amount },
                                onDragEnd = {
                                    if (swipeDistance < -65f) navigateMedia(preview, 1, true)
                                    else if (swipeDistance > 65f) navigateMedia(preview, -1, true)
                                    swipeDistance = 0f
                                },
                                onDragCancel = { swipeDistance = 0f }
                            )
                        }, contentAlignment = Alignment.Center) {
                            if (bitmap != null) Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = "Image preview", modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                            else CircularProgressIndicator(color = Color.White)
                        }
                    }
                }
            }
            if (activePlayerItem != null) {
                val playingItem = activePlayerItem!!
                val isVideo = playingItem.mime.startsWith("video/")
                Dialog(onDismissRequest = { activePlayerItem = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Column(Modifier.fillMaxSize().background(Color.Black).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (isVideo) "VIDEO" else playingItem.name, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                            TextButton(onClick = { activePlayerItem = null }) { Text("CLOSE", color = Color.White) }
                        }
                        if (isVideo) {
                            Box(Modifier.weight(1f).fillMaxWidth()
                                .pointerInput(playingItem.uri, mediaItems) {
                                    var swipeDistance = 0f
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { _, amount -> swipeDistance += amount },
                                        onDragEnd = {
                                            if (swipeDistance < -65f) navigateMedia(playingItem, 1, false)
                                            else if (swipeDistance > 65f) navigateMedia(playingItem, -1, false)
                                            swipeDistance = 0f
                                        },
                                        onDragCancel = { swipeDistance = 0f }
                                    )
                                }
                                .pointerInput(playingItem.uri) {
                                detectTapGestures(
                                    onDoubleTap = { point ->
                                        val jump = if (point.x >= size.width / 2f) 10_000L else -10_000L
                                        mediaPlayer.seekTo((mediaPlayer.currentPosition + jump).coerceAtLeast(0L))
                                    },
                                    onPress = {
                                        val holdJob = kotlinx.coroutines.CoroutineScope(kotlin.coroutines.coroutineContext).launch {
                                            delay(350)
                                            mediaPlayer.setPlaybackParameters(androidx.media3.common.PlaybackParameters(2f))
                                            playbackHolding = true
                                        }
                                        tryAwaitRelease()
                                        holdJob.cancel()
                                        mediaPlayer.setPlaybackParameters(androidx.media3.common.PlaybackParameters(1f))
                                        playbackHolding = false
                                    }
                                )
                            }) {
                                AndroidView(factory = { viewContext ->
                                    androidx.media3.ui.PlayerView(viewContext).apply {
                                        player = mediaPlayer
                                        useController = false
                                        resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }, update = { it.player = mediaPlayer }, modifier = Modifier.fillMaxSize())
                                Text(if (playbackHolding) "2× SPEED" else "Double-tap left/right: −10s / +10s  •  Hold: 2×", color = Color.White, style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.small).padding(7.dp))
                            }
                        } else {
                            Box(Modifier.weight(1f).fillMaxWidth().pointerInput(playingItem.uri, mediaItems) {
                                var swipeDistance = 0f
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { _, amount -> swipeDistance += amount },
                                    onDragEnd = {
                                        if (swipeDistance < -65f) navigateMedia(playingItem, 1, false)
                                        else if (swipeDistance > 65f) navigateMedia(playingItem, -1, false)
                                        swipeDistance = 0f
                                    },
                                    onDragCancel = { swipeDistance = 0f }
                                )
                            }, contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Rounded.FolderOpen, null, tint = Accent, modifier = Modifier.size(76.dp))
                                    Text("NOW PLAYING", color = Accent, style = MaterialTheme.typography.labelLarge)
                                    Text(playingItem.name, color = Color.White, maxLines = 2)
                                }
                            }
                        }
                        Slider(value = if (playbackDuration > 0L) (playbackPosition.toFloat() / playbackDuration).coerceIn(0f, 1f) else 0f,
                            onValueChange = { fraction -> if (playbackDuration > 0L) { val target = (fraction * playbackDuration).toLong(); mediaPlayer.seekTo(target); playbackPosition = target } },
                            valueRange = 0f..1f, enabled = playbackDuration > 0L)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(formatPlayerTime(playbackPosition), color = Color.White, style = MaterialTheme.typography.labelSmall)
                            Text(formatPlayerTime(playbackDuration), color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { mediaPlayer.seekTo((mediaPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }) { Text("−10s", color = Color.White) }
                            Button(onClick = { if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play() }) { Text(if (playbackPlaying) "PAUSE" else "PLAY") }
                            TextButton(onClick = { mediaPlayer.seekTo((mediaPlayer.currentPosition + 10_000L).coerceAtMost(playbackDuration)) }) { Text("+10s", color = Color.White) }
                        }
                        if (!isVideo) Text("Audio plays directly inside NEXORA.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (page == "history") {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("HUNTER STATISTICS • SENT (${sentHistory.size})", color = Accent, style = MaterialTheme.typography.labelLarge)
                    if (sentHistory.isEmpty()) Text("Files you send will appear here.", color = Color.LightGray)
                    else TextButton(onClick = {
                        sentHistory = emptyList()
                        context.getSharedPreferences("rayx_transfer_history", android.content.Context.MODE_PRIVATE).edit().remove("sent").apply()
                        RayXTransferHistory.clear(context, "sent")
                    }) { Text("CLEAR SENT HISTORY", color = Accent) }
                    sentHistory.forEach { entry ->
                        val sentAppName = entry.substringAfter("Sent app: ", "").substringBefore(" •").removeSuffix(".apk").trim()
                        val sentAppPackage = entry.substringAfter(" • package:", "").substringBefore(" •").trim()
                        val sentApp = installedApps.firstOrNull { it.label.equals(sentAppName, ignoreCase = true) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (sentAppPackage.isNotBlank()) TransferAppIcon(context, sentAppPackage, modifier = Modifier.size(34.dp), fallbackName = sentAppName)
                            else if (sentApp != null) TransferItemIcon(context, sentAppName + ".apk", file = File(sentApp.apkPath), modifier = Modifier.size(34.dp), accent = Accent)
                            else TransferItemIcon(context, entry.substringAfter(": ").substringBefore(" •").trim(), modifier = Modifier.size(34.dp), accent = Accent)
                            Text(entry.substringBefore(" • package:"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                    }
                    HorizontalDivider(color = Accent.copy(alpha = 0.2f))
                    Text("INVENTORY • RECEIVED (${receivedFiles.size})", color = Accent, style = MaterialTheme.typography.labelLarge)
                    if (selectedReceivedFiles.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${selectedReceivedFiles.size} selected", color = Accent, modifier = Modifier.weight(1f))
                            TextButton(onClick = { selectedReceivedFiles = emptySet() }) { Text("CLEAR") }
                            TextButton(onClick = {
                                val targets = receivedFiles.filter { selectedReceivedFiles.contains(it.absolutePath) }
                                val deleted = targets.count { it.delete() }
                                receivedFiles = receivedFiles.filterNot { selectedReceivedFiles.contains(it.absolutePath) }
                                selectedReceivedFiles = emptySet()
                                status = "Deleted $deleted received file(s)."
                            }) { Text("DELETE", color = Color(0xFFFF7777)) }
                        }
                    }
                    if (receivedFiles.isEmpty()) Text("Your received files will appear here.", color = Color.LightGray)
                    receivedFiles.forEach { file ->
                        val isApk = file.extension.equals("apk", ignoreCase = true)
                        val chosen = selectedReceivedFiles.contains(file.absolutePath)
                        val apkLabel = if (isApk) runCatching {
                            val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
                            archive?.applicationInfo?.let { info ->
                                info.sourceDir = file.absolutePath
                                info.publicSourceDir = file.absolutePath
                                context.packageManager.getApplicationLabel(info).toString()
                            }
                        }.getOrNull() ?: file.nameWithoutExtension else file.name
                        Row(Modifier.fillMaxWidth().background(if (chosen) Accent.copy(alpha = 0.12f) else Color.Transparent)
                            .combinedClickable(onClick = {
                                if (isApk) selectedReceivedFiles = if (chosen) selectedReceivedFiles - file.absolutePath else selectedReceivedFiles + file.absolutePath
                                else try {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    val ext = file.extension.lowercase()
                                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                                    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    context.startActivity(Intent.createChooser(view, "Open ${file.name}"))
                                } catch (_: Exception) { status = "No app found to open ${file.name}" }
                            }, onLongClick = { selectedReceivedFiles = selectedReceivedFiles + file.absolutePath })
                            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (isApk) Checkbox(checked = chosen, onCheckedChange = { checked ->
                                selectedReceivedFiles = if (checked) selectedReceivedFiles + file.absolutePath else selectedReceivedFiles - file.absolutePath
                            })
                            if (isApk) TransferItemIcon(context, file.name, file = file, modifier = Modifier.size(34.dp), accent = Accent)
                            else TransferItemIcon(context, file.name, file = file, modifier = Modifier.size(34.dp), accent = Accent)
                            Column(Modifier.weight(1f)) {
                                Text(apkLabel, maxLines = 1, fontWeight = FontWeight.Medium)
                            }
                            if (isApk) {
                                Button(onClick = {
                                    try {
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                        val install = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        context.startActivity(install)
                                    } catch (e: Exception) { status = "Could not open installer: ${e.message ?: "unknown error"}" }
                                }) { Text("INSTALL") }
                            } else {
                                Text("OPEN", color = Accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            }
            if (page == "settings") {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("APP UPDATES", color = Accent, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text("v${BuildConfig.VERSION_NAME}", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                    }
                    Text(updateStatus)
                    if (updateBusy && updateProgressText.isNotBlank()) {
                        LinearProgressIndicator(progress = { updateProgress }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Accent.copy(alpha = 0.18f))
                        Text(updateProgressText, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                updateBusy = true
                                updateStatus = "Checking GitHub for updates…"
                                val result = withContext(Dispatchers.IO) { checkForRayXUpdate() }
                                latestUpdate = result.first
                                updateStatus = result.second
                                downloadedUpdate = null
                                updateBusy = false
                            }
                        }, enabled = !updateBusy, modifier = Modifier.weight(1f)) {
                            Text(if (updateBusy) "WORKING…" else "CHECK UPDATES")
                        }
                        Button(onClick = {
                            val update = latestUpdate
                            if (update != null) scope.launch {
                                updateBusy = true
                                updateProgress = 0f
                                updateProgressText = "Preparing secure download…"
                                updateStatus = "Downloading NEXORA ${update.version}…"
                                val result = withContext(Dispatchers.IO) {
                                    downloadRayXUpdate(context, update) { downloaded, total ->
                                        updateProgress = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0f
                                        updateProgressText = if (total > 0L) {
                                            "Downloaded ${formatBytes(downloaded)} of ${formatBytes(total)} (${(downloaded * 100 / total).toInt()}%)"
                                        } else {
                                            "Downloaded ${formatBytes(downloaded)}"
                                        }
                                    }
                                }
                                updateBusy = false
                                if (result.isSuccess) {
                                    downloadedUpdate = result.getOrThrow()
                                    updateProgress = 1f
                                    updateProgressText = "Download complete"
                                    updateStatus = "NEXORA ${update.version} is downloaded and ready to install."
                                    installRayXUpdate(context, downloadedUpdate!!)
                                } else {
                                    updateStatus = "Download failed: ${result.exceptionOrNull()?.message ?: "Please try again."}"
                                    updateProgressText = ""
                                }
                            }
                        }, enabled = latestUpdate != null && !updateBusy, modifier = Modifier.weight(1f)) {
                            Text(if (updateBusy) "DOWNLOADING…" else "DOWNLOAD & INSTALL")
                        }
                    }
                    if (downloadedUpdate != null && !updateBusy) {
                        OutlinedButton(onClick = { installRayXUpdate(context, downloadedUpdate!!) }, modifier = Modifier.fillMaxWidth()) {
                            Text("INSTALL DOWNLOADED UPDATE")
                        }
                    }
                }
            }
            }
            if (page == "home") {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("SYSTEM STATUS", color = Accent, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(status)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("RECEIVING IS ON  •  TCP PORT ${ReceiveService.PORT}", color = Accent, style = MaterialTheme.typography.labelSmall)
            }
        }
        Box(Modifier.fillMaxSize()) {
            if (selectedTransferItems.isNotEmpty() && (page == "apps" || page == "media")) {
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 116.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Button(onClick = {
                        val queue = selectedTransferItems.values.toList()
                        if (ip.isBlank()) { showSendConnectionChoice = true }
                        else if (!busy && queue.isNotEmpty()) {
                            try {
                                context.getSharedPreferences(OutgoingTransferService.PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("active", true).putFloat("progress", 0f).putString("message", "Preparing selected files…").apply()
                                val intent = Intent(context, OutgoingTransferService::class.java).setAction(OutgoingTransferService.ACTION_START)
                                    .putExtra(OutgoingTransferService.EXTRA_HOST, ip.trim()).putExtra(OutgoingTransferService.EXTRA_MODE, connectionMode.id)
                                    .putStringArrayListExtra(OutgoingTransferService.EXTRA_URIS, ArrayList(queue.map { it.uri.toString() }))
                                    .putStringArrayListExtra(OutgoingTransferService.EXTRA_NAMES, ArrayList(queue.map { it.name }))
                                androidx.core.content.ContextCompat.startForegroundService(context, intent)
                                busy = true; status = "Background transfer started."; sendProgress = 0f
                                sendProgressText = "Preparing " + queue.size + " selected items…"
                                selectedTransferItems = emptyMap(); selectionMode = false
                            } catch (error: Exception) {
                                context.getSharedPreferences(OutgoingTransferService.PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("active", false).apply()
                                status = "Could not start background transfer: " + (error.message ?: "unknown error")
                            }
                        }
                    }, enabled = !busy && ip.isNotBlank(), modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(18.dp)) {
                        AnimatedContent(targetState = busy, label = "send-action-icon") { sending -> Icon(if (sending) Icons.Rounded.CloudUpload else Icons.Rounded.Send, contentDescription = null) }; Spacer(Modifier.width(8.dp)); Text("SEND")
                    }
                    Button(onClick = { if (page == "apps") showUninstallConfirm = true else showMediaDeleteConfirm = true }, enabled = !busy,
                        modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E), contentColor = Color.White)) {
                        AnimatedContent(targetState = showUninstallConfirm || showMediaDeleteConfirm, label = "delete-action-icon") { confirming -> Icon(if (confirming) Icons.Rounded.HelpOutline else Icons.Rounded.Delete, contentDescription = null) }; Spacer(Modifier.width(8.dp)); Text("DELETE")
                    }
                }
            } else if (selectedTransferItems.isNotEmpty()) {
                val selectedAppCount = selectedTransferItems.keys.count { it.startsWith("app:") }
                Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 116.dp).fillMaxWidth(0.94f)) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            NexoraRollingValue("${selectedTransferItems.size} ITEMS SELECTED", color = Accent, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Total size: ", color = Color.LightGray, style = MaterialTheme.typography.labelSmall); NexoraRollingValue(formatBytes(selectedTotalBytes), color = Color.LightGray); Text(" • Tap selected items again to remove them", color = Color.LightGray, style = MaterialTheme.typography.labelSmall) }
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                selectedTransferItems.values.take(5).forEach { item ->
                                    TransferItemIcon(context, item.name, uri = item.uri, modifier = Modifier.size(28.dp), accent = Accent)
                                }
                                if (selectedTransferItems.size > 5) Text("+${selectedTransferItems.size - 5}", color = Accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (selectedAppCount > 0) TextButton(onClick = { showUninstallConfirm = true }, enabled = !busy) { Text("DELETE", color = Color(0xFFFF7777)) }
                        TextButton(onClick = { selectedTransferItems = emptyMap(); selectionMode = false }, enabled = !busy) { Text("CLEAR") }
                        Button(onClick = {
                            val queue = selectedTransferItems.values.toList()
                            if (ip.isBlank()) { showSendConnectionChoice = true }
                            else if (!busy && queue.isNotEmpty()) {
                                try {
                                    context.getSharedPreferences(OutgoingTransferService.PREFS, android.content.Context.MODE_PRIVATE)
                                        .edit().putBoolean("active", true).putFloat("progress", 0f).putString("message", "Preparing selected files…").apply()
                                    val intent = Intent(context, OutgoingTransferService::class.java)
                                        .setAction(OutgoingTransferService.ACTION_START)
                                        .putExtra(OutgoingTransferService.EXTRA_HOST, ip.trim())
                                        .putExtra(OutgoingTransferService.EXTRA_MODE, connectionMode.id)
                                        .putStringArrayListExtra(OutgoingTransferService.EXTRA_URIS, ArrayList(queue.map { it.uri.toString() }))
                                        .putStringArrayListExtra(OutgoingTransferService.EXTRA_NAMES, ArrayList(queue.map { it.name }))
                                    androidx.core.content.ContextCompat.startForegroundService(context, intent)
                                    busy = true
                                    status = "Background transfer started."
                                    sendProgress = 0f
                                    sendProgressText = "Preparing " + queue.size + " selected items…"
                                    selectedTransferItems = emptyMap()
                                    selectionMode = false
                                } catch (error: Exception) {
                                    context.getSharedPreferences(OutgoingTransferService.PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("active", false).apply()
                                    status = "Could not start background transfer: " + (error.message ?: "unknown error")
                                }
                            }
                        }, enabled = !busy && ip.isNotBlank()) { Text(if (busy) "SENDING…" else "SEND") }
                    }
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    RayXBottomNavigation(
                        selectedDestination = when {
                            page == "home" || page == "share" -> "home"
                            page == "history" -> "history"
                            page == "settings" -> "me"
                            else -> "files"
                        },
                        onDestinationSelected = { destination ->
                            page = when (destination) {
                                "home" -> "home"
                                "history" -> "history"
                                "me" -> "settings"
                                else -> "files"
                            }
                        }
                    )
                }
            }
        }
    }
    }
}
}

private object RayXMediaThumbnailCache {
    private val thumbnails = object : android.util.LruCache<String, android.graphics.Bitmap>(12 * 1024) { override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1) }
    @Synchronized fun get(uri: Uri): android.graphics.Bitmap? = thumbnails.get(uri.toString())
    @Synchronized fun put(uri: Uri, bitmap: android.graphics.Bitmap) {
        val sizeKb = (bitmap.byteCount / 1024).coerceAtLeast(1)
        if (sizeKb <= 12 * 1024) thumbnails.put(uri.toString(), bitmap)
    }
}

@Composable
private fun NexoraSelectionCheck(selected: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val motionEnabled = remember(context) {
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }.getOrDefault(true)
    }
    val progress by animateFloatAsState(if (selected) 1f else 0f, animationSpec = if (motionEnabled) tween(190) else snap(), label = "selection-check")
    Canvas(modifier = modifier.size(26.dp)) {
        val stroke = 2.dp.toPx()
        drawCircle(accent.copy(alpha = 0.85f), radius = size.minDimension / 2f - stroke, style = Stroke(stroke))
        if (progress > 0f) {
            drawCircle(accent.copy(alpha = 0.18f + 0.82f * progress))
            val start = Offset(size.width * 0.27f, size.height * 0.52f)
            val mid = Offset(size.width * 0.44f, size.height * 0.68f)
            val end = Offset(size.width * 0.75f, size.height * 0.34f)
            drawLine(Color.Black, start, Offset(start.x + (mid.x - start.x) * progress, start.y + (mid.y - start.y) * progress), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            if (progress > 0.48f) {
                val p = ((progress - 0.48f) / 0.52f).coerceIn(0f, 1f)
                drawLine(Color.Black, mid, Offset(mid.x + (end.x - mid.x) * p, mid.y + (end.y - mid.y) * p), strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun NexoraRollingValue(value: String, modifier: Modifier = Modifier, color: Color, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelSmall) {
    AnimatedContent(targetState = value, transitionSpec = {
        (fadeIn(tween(120)) + scaleIn(initialScale = 0.96f, animationSpec = tween(150))) togetherWith
            (fadeOut(tween(90)) + scaleOut(targetScale = 0.98f, animationSpec = tween(120)))
    }, label = "rolling-value") { current ->
        Text(current, modifier = modifier, color = color, style = style)
    }
}

@Composable
private fun NexoraStaggeredItem(index: Int, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val motionEnabled = remember(context) {
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }.getOrDefault(true)
    }
    if (!motionEnabled) content()
    else AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(150, delayMillis = index.coerceAtMost(8) * 16)) +
            slideInVertically(tween(150, delayMillis = index.coerceAtMost(8) * 16)) { it / 12 }
    ) { content() }
}

@Composable
private fun MediaGridTile(modifier: Modifier = Modifier, item: MediaItemInfo, isVideo: Boolean, onClick: () -> Unit, isSelected: Boolean = false, onToggleSelection: (() -> Unit)? = null) {
    val context = LocalContext.current
    var thumbnail by remember(item.uri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(item.uri) {
        thumbnail = RayXMediaThumbnailCache.get(item.uri)
        if (thumbnail == null) {
            val loaded = withContext(Dispatchers.IO) {
                try { if (android.os.Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(item.uri, android.util.Size(160, 160), null) else null }
                catch (_: Exception) { null }
            }
            if (loaded != null) { RayXMediaThumbnailCache.put(item.uri, loaded); thumbnail = loaded }
        }
    }
    val palette = LocalRayXPalette.current
    val selectionTint by androidx.compose.animation.animateColorAsState(
        targetValue = if (isSelected) palette.accent.copy(alpha = 0.16f) else palette.panel,
        animationSpec = tween(180),
        label = "media-selection-surface"
    )
    val edgeProgress by animateFloatAsState(if (isSelected) 1f else 0f, animationSpec = tween(200), label = "media-selection-edge")
    Column(
        modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)
            .background(selectionTint)
            .drawBehind {
                if (edgeProgress > 0f) drawRoundRect(
                    color = palette.accent.copy(alpha = edgeProgress * 0.9f),
                    style = Stroke(width = 1.4.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
                )
            }.padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.small).background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            if (thumbnail != null) {
                Image(bitmap = thumbnail!!.asImageBitmap(), contentDescription = item.name, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            } else {
                Icon(if (isVideo) Icons.Rounded.CloudUpload else Icons.Rounded.Image, contentDescription = null, tint = LocalRayXPalette.current.accent, modifier = Modifier.size(22.dp))
            }
            if (isVideo) {
                Surface(Modifier.align(Alignment.BottomEnd).padding(4.dp), color = Color.Black.copy(alpha = 0.78f), shape = MaterialTheme.shapes.extraSmall) {
                    Text(formatDuration(item.durationMs), modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (onToggleSelection != null) {
                Surface(Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clickable { onToggleSelection() }, color = if (isSelected) LocalRayXPalette.current.accent else Color.Black.copy(alpha = 0.72f), shape = androidx.compose.foundation.shape.CircleShape) {
                    Box(contentAlignment = Alignment.Center) { NexoraSelectionCheck(selected = isSelected, accent = LocalRayXPalette.current.accent) }
                }
            }
        }
        Text(if (isVideo) "VIDEO" else "IMAGE", maxLines = 1, minLines = 1, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
        Text(formatBytes(item.size), color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
        Text(java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(item.modified * 1000L)), color = Color.Gray, style = MaterialTheme.typography.labelSmall)
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

@Composable
private fun ConnectionRadarDisplay(isScanning: Boolean, accent: Color) {
    val rotation = 28f
    val radarBlue = Color(0xFF168BFF)
    val radarCyan = Color(0xFF42E8FF)

    Canvas(Modifier.fillMaxWidth().height(260.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = minOf(size.width * 0.43f, size.height * 0.44f)
        val outerRadius = radius * 1.08f

        // Dark radar field and concentric range rings.
        drawCircle(Color(0xFF061A38).copy(alpha = 0.42f), radius * 1.12f, center)
        for (ring in 1..4) {
            drawCircle(
                color = radarBlue.copy(alpha = if (ring == 4) 0.48f else 0.22f),
                radius = radius * ring / 4f,
                center = center,
                style = Stroke(width = if (ring == 4) 2.4.dp.toPx() else 1.dp.toPx())
            )
        }

        // Radial bearing lines.
        for (bearing in 0 until 36) {
            val angle = Math.toRadians((bearing * 10.0) - 90.0)
            val inner = radius * 0.08f
            val outer = radius * 0.98f
            val start = Offset(center.x + kotlin.math.cos(angle).toFloat() * inner, center.y + kotlin.math.sin(angle).toFloat() * inner)
            val finish = Offset(center.x + kotlin.math.cos(angle).toFloat() * outer, center.y + kotlin.math.sin(angle).toFloat() * outer)
            drawLine(radarCyan.copy(alpha = if (bearing % 3 == 0) 0.22f else 0.09f), start, finish, 0.8.dp.toPx())
        }

        // Outer segmented compass ring and fine tick marks.
        drawCircle(radarBlue.copy(alpha = 0.82f), outerRadius, center, style = Stroke(width = 5.dp.toPx()))
        for (tick in 0 until 120) {
            val angle = Math.toRadians((tick * 3.0) - 90.0)
            val major = tick % 10 == 0
            val r1 = outerRadius + if (major) 1.dp.toPx() else 3.dp.toPx()
            val r2 = outerRadius + if (major) 13.dp.toPx() else 7.dp.toPx()
            drawLine(
                radarCyan.copy(alpha = if (major) 0.95f else 0.36f),
                Offset(center.x + kotlin.math.cos(angle).toFloat() * r1, center.y + kotlin.math.sin(angle).toFloat() * r1),
                Offset(center.x + kotlin.math.cos(angle).toFloat() * r2, center.y + kotlin.math.sin(angle).toFloat() * r2),
                if (major) 2.dp.toPx() else 1.dp.toPx()
            )
        }

        // Rotating illuminated sweep sector.
        rotate(rotation, center) {
            val sweepPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(center.x, center.y)
                arcTo(
                    androidx.compose.ui.geometry.Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius),
                    -58f,
                    58f,
                    false
                )
                close()
            }
            drawPath(
                sweepPath,
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(radarCyan.copy(alpha = 0.40f), radarBlue.copy(alpha = 0.20f), radarBlue.copy(alpha = 0.015f)),
                    center = center,
                    radius = radius
                )
            )
            val beamAngle = Math.toRadians(-58.0)
            drawLine(
                radarCyan.copy(alpha = 0.95f),
                center,
                Offset(center.x + kotlin.math.cos(beamAngle).toFloat() * radius, center.y + kotlin.math.sin(beamAngle).toFloat() * radius),
                2.dp.toPx()
            )
        }

        // Detected signal points and center pulse.
        val signals = listOf(22f to 0.76f, 132f to 0.82f, 218f to 0.70f, 292f to 0.88f, 344f to 0.58f)
        signals.forEachIndexed { index, (degrees, distance) ->
            val angle = Math.toRadians(degrees.toDouble() - 90.0)
            val point = Offset(center.x + kotlin.math.cos(angle).toFloat() * radius * distance, center.y + kotlin.math.sin(angle).toFloat() * radius * distance)
            drawCircle(radarCyan.copy(alpha = 0.16f), (5 + index % 2 * 2).dp.toPx(), point)
            drawCircle(radarCyan.copy(alpha = 0.92f), 3.dp.toPx(), point)
        }
        drawCircle(radarCyan.copy(alpha = 0.18f), 13.dp.toPx(), center)
        drawCircle(radarCyan, 5.dp.toPx(), center)
    }
}

@Composable
private fun DeviceAvatar(name: String, accent: Color) {
    Surface(Modifier.size(42.dp), shape = RoundedCornerShape(15.dp), color = accent.copy(alpha = 0.16f)) {
        Box(contentAlignment = Alignment.Center) {
            Text(name.firstOrNull()?.uppercase() ?: "R", color = accent, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun RayMascot(accent: Color, message: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(34.dp), shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = 0.16f)) {
            Box(contentAlignment = Alignment.Center) { Text("✦", color = accent, fontWeight = FontWeight.Black) }
        }
        Spacer(Modifier.width(9.dp))
        Text(message, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
    }
}

private fun querySharedFolder(context: android.content.Context, treeUri: Uri): List<MediaItemInfo> {
    val documentId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
    val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
    val projection = arrayOf(
        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        android.provider.DocumentsContract.Document.COLUMN_SIZE
    )
    val results = mutableListOf<MediaItemInfo>()
    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameCol = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeCol = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
        val dateCol = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val sizeCol = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_SIZE)
        while (cursor.moveToNext()) {
            val id = cursor.getString(idCol)
            val mime = cursor.getString(mimeCol) ?: "*/*"
            if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) continue
            val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
            results.add(MediaItemInfo(cursor.getString(nameCol) ?: "file", uri, cursor.getLong(sizeCol), mime, cursor.getLong(dateCol)))
        }
    }
    return results
}

private fun hasMediaPermission(context: android.content.Context, category: String): Boolean {
    val permission = if (android.os.Build.VERSION.SDK_INT >= 33) {
        when (category) {
            "Videos" -> android.Manifest.permission.READ_MEDIA_VIDEO
            "Audio" -> android.Manifest.permission.READ_MEDIA_AUDIO
            else -> android.Manifest.permission.READ_MEDIA_IMAGES
        }
    } else android.Manifest.permission.READ_EXTERNAL_STORAGE
    val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (granted) return true
    if (android.os.Build.VERSION.SDK_INT >= 34 && category != "Audio") {
        return androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    return false
}

private fun queryMediaLibrary(context: android.content.Context, category: String): List<MediaItemInfo> {
    val collection = when (category) {
        "Videos" -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        "Audio" -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }
    val projection = arrayOf(
        android.provider.MediaStore.MediaColumns._ID,
        android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
        android.provider.MediaStore.MediaColumns.SIZE,
        android.provider.MediaStore.MediaColumns.MIME_TYPE,
        android.provider.MediaStore.MediaColumns.DATE_MODIFIED
    ) + if (category == "Videos") arrayOf(android.provider.MediaStore.Video.VideoColumns.DURATION) else emptyArray()
    val results = mutableListOf<MediaItemInfo>()
    context.contentResolver.query(collection, projection, null, null, android.provider.MediaStore.MediaColumns.DATE_MODIFIED + " DESC")?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns._ID)
        val nameCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.SIZE)
        val mimeCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.MIME_TYPE)
        val dateCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns.DATE_MODIFIED)
        val durationCol = if (category == "Videos") cursor.getColumnIndexOrThrow(android.provider.MediaStore.Video.VideoColumns.DURATION) else -1
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val uri = android.content.ContentUris.withAppendedId(collection, id)
            val duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
            results.add(MediaItemInfo(cursor.getString(nameCol) ?: "media_" + id, uri, cursor.getLong(sizeCol), cursor.getString(mimeCol) ?: "*/*", cursor.getLong(dateCol), duration))
        }
    }
    return results
}

private fun loadSavedPeers(prefs: android.content.SharedPreferences, mode: ConnectionMode): List<DiscoveredDevice> {
    val array = try { org.json.JSONArray(prefs.getString("saved_peers", "[]") ?: "[]") } catch (_: Exception) { org.json.JSONArray() }
    return (0 until array.length()).mapNotNull { index ->
        try {
            val item = array.getJSONObject(index)
            DiscoveredDevice(item.optString("name", "NEXORA device"), item.optString("ip"), item.optString("version", "Unknown"), mode, item.optString("nickname", ""), item.optInt("avatarColor", 0))
        } catch (_: Exception) { null }
    }.filter { it.ip.isNotBlank() }
}

private fun updateSavedPeer(prefs: android.content.SharedPreferences, mode: ConnectionMode, peer: DiscoveredDevice): List<DiscoveredDevice> {
    val updated = loadSavedPeers(prefs, mode).map { if (it.ip == peer.ip) peer else it }
    val array = org.json.JSONArray()
    updated.forEach { item ->
        array.put(org.json.JSONObject().put("name", item.name).put("ip", item.ip).put("version", item.version)
            .put("nickname", item.nickname).put("avatarColor", item.avatarColor))
    }
    prefs.edit().putString("saved_peers", array.toString()).apply()
    return updated
}

private fun savePeer(prefs: android.content.SharedPreferences, mode: ConnectionMode, ip: String, name: String): List<DiscoveredDevice> {
    val current = loadSavedPeers(prefs, mode)
    val previous = current.firstOrNull { it.ip == ip }
    val updated = (listOf(DiscoveredDevice(name, ip, BuildConfig.VERSION_NAME, mode, previous?.nickname.orEmpty(), previous?.avatarColor ?: 0)) + current.filterNot { it.ip == ip }).take(30)
    val array = org.json.JSONArray()
    updated.forEach { peer ->
        array.put(org.json.JSONObject().put("name", peer.name).put("ip", peer.ip).put("version", peer.version).put("nickname", peer.nickname).put("avatarColor", peer.avatarColor))
    }
    prefs.edit().putString("saved_peers", array.toString()).apply()
    return updated
}

private fun getUriDisplayName(context: android.content.Context, uri: Uri): String {
    return context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "shared_file"
}

private fun readSentHistory(context: android.content.Context): List<String> {
    return context.getSharedPreferences("rayx_transfer_history", android.content.Context.MODE_PRIVATE)
        .getString("sent", "")?.lines()?.filter { it.isNotBlank() } ?: emptyList()
}

private fun recordSentHistory(context: android.content.Context, entry: String): List<String> {
    val prefs = context.getSharedPreferences("rayx_transfer_history", android.content.Context.MODE_PRIVATE)
    val updated = (listOf(entry) + readSentHistory(context)).take(100)
    prefs.edit().putString("sent", updated.joinToString("\n")).apply()
    RayXTransferHistory.record(context, "sent", entry)
    return updated
}

private fun checkForRayXUpdate(): Pair<RayXUpdate?, String> {
    // Read a tiny public manifest from GitHub's raw-content CDN, not the
    // GitHub REST API. This avoids the unauthenticated API's 60-requests/hour
    // per-IP quota that was causing HTTP 403 update-check failures.
    return try {
        val manifestUrl = "https://raw.githubusercontent.com/muhammadflash2005-beep/Ray-X/main/update.json"
        val connection = (URL(manifestUrl).openConnection() as HttpURLConnection)
        connection.requestMethod = "GET"
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "NEXORA-Android")
        connection.setRequestProperty("Cache-Control", "no-cache")
        try {
            val responseCode = connection.responseCode
            if (responseCode != HttpURLConnection.HTTP_OK) {
                return null to "Update information is temporarily unavailable (HTTP $responseCode). Try again later."
            }
            val manifest = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val tag = manifest.optString("version").removePrefix("v")
            val apkUrl = manifest.optString("apk_url")
            if (tag.isBlank() || apkUrl.isBlank() || !apkUrl.startsWith("https://github.com/")) {
                return null to "The update information is incomplete. Please try again later."
            }
            if (isNewerVersion(tag, BuildConfig.VERSION_NAME)) {
                RayXUpdate(tag, apkUrl) to "Version $tag is available. Download the APK to update NEXORA."
            } else {
                null to "NEXORA is up to date (v${BuildConfig.VERSION_NAME})."
            }
        } finally { connection.disconnect() }
    } catch (_: Exception) {
        null to "Update check failed. Check your internet connection and try again."
    }
}

private fun downloadRayXUpdate(
    context: android.content.Context,
    update: RayXUpdate,
    onProgress: (Long, Long) -> Unit
): Result<File> {
    return try {
        val updatesDir = context.getExternalFilesDir("Updates") ?: File(context.filesDir, "Updates")
        if (!updatesDir.exists() && !updatesDir.mkdirs()) throw IllegalStateException("Could not create the update folder.")
        val finalFile = File(updatesDir, "rayx-update-${update.version}.apk")
        val tempFile = File(updatesDir, "rayx-update-${update.version}.apk.part")
        val connection = (URL(update.apkUrl).openConnection() as HttpURLConnection)
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "NEXORA-Android")
        connection.setRequestProperty("Accept", "application/vnd.android.package-archive")
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IllegalStateException("Download server returned HTTP $code.")
            val total = connection.contentLengthLong
            var downloaded = 0L
            connection.inputStream.use { input ->
                tempFile.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        onProgress(downloaded, total)
                    }
                    output.flush()
                }
            }
            if (downloaded < 1024L * 1024L) throw IllegalStateException("The downloaded APK is incomplete or invalid.")
            if (total > 0L && downloaded != total) throw IllegalStateException("The APK download was incomplete.")
            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) throw IllegalStateException("Could not finalize the downloaded APK.")
            Result.success(finalFile)
        } finally {
            connection.disconnect()
            if (tempFile.exists()) tempFile.delete()
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

private fun installRayXUpdate(context: android.content.Context, apkFile: File) {
    try {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            android.widget.Toast.makeText(context, "Update APK is missing. Download it again.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            android.widget.Toast.makeText(context, "Allow NEXORA to install updates, then return and tap Install.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(apkUri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(installIntent)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Could not start Android installer: ${e.message ?: "unknown error"}", android.widget.Toast.LENGTH_LONG).show()
    }
}

private fun isNewerVersion(latest: String, current: String): Boolean {
    val a = latest.split(".").map { it.toIntOrNull() ?: 0 }
    val b = current.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val left = a.getOrElse(i) { 0 }
        val right = b.getOrElse(i) { 0 }
        if (left != right) return left > right
    }
    return false
}

private fun formatPlayerTime(ms: Long): String { val seconds = ms.coerceAtLeast(0L) / 1000L; return "%d:%02d".format(seconds / 60L, seconds % 60L) }

internal fun sendFile(context: android.content.Context, host: String, uri: Uri, mode: ConnectionMode, shouldStop: () -> String? = { null }, onProgress: (Long, Long) -> Unit): String {
    return try {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "shared_file"
        val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size < 0) return "Could not determine file size for this item."
        // Local Wi-Fi transfers retain the existing approval handshake.
        val targetHost = host.trim().substringBefore('/').trim()
        if (targetHost.isBlank()) return "Enter the recipient's local IP address."
        val bufferSize = 256 * 1024
        val sha256 = java.security.MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.buffered(bufferSize)?.use { digestInput ->
            val digestBuffer = ByteArray(bufferSize)
            while (true) {
                shouldStop()?.let { return if (it == "pause") "Transfer paused." else "Transfer cancelled." }
                val count = digestInput.read(digestBuffer)
                if (count < 0) break
                sha256.update(digestBuffer, 0, count)
            }
        } ?: return "Could not open the selected file."
        val digestHex = sha256.digest().joinToString("") { "%02x".format(it) }
        Socket().use { socket ->
            socket.sendBufferSize = 1024 * 1024
            socket.receiveBufferSize = 1024 * 1024
            socket.connect(InetSocketAddress(targetHost, ReceiveService.PORT), 12_000)
            socket.soTimeout = 30_000
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), bufferSize))
            output.writeUTF("RAYX4")
            output.writeUTF(name)
            output.writeLong(size)
            output.writeUTF(digestHex)
            output.flush()
            val controlInput = java.io.DataInputStream(socket.getInputStream())
            val resumeOffset = controlInput.readLong()
            if (resumeOffset < 0L || resumeOffset > size) return "Receiver requested an invalid resume offset."
            var sent = resumeOffset
            var lastReportedBytes = sent
            var lastReportNanos = System.nanoTime()
            onProgress(sent, size)
            resolver.openInputStream(uri)?.buffered(bufferSize)?.use { input ->
                val buffer = ByteArray(bufferSize)
                var toSkip = resumeOffset
                while (toSkip > 0L) {
                    val skipped = input.skip(toSkip)
                    if (skipped > 0L) toSkip -= skipped
                    else {
                        val discarded = input.read(buffer, 0, minOf(buffer.size.toLong(), toSkip).toInt())
                        if (discarded < 0) throw java.io.EOFException("Selected file changed before resume.")
                        toSkip -= discarded
                    }
                }
                while (true) {
                    shouldStop()?.let { return if (it == "pause") "Transfer paused." else "Transfer cancelled." }
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    sent += count
                    val now = System.nanoTime()
                    if (sent - lastReportedBytes >= 512L * 1024L || now - lastReportNanos >= 250_000_000L) {
                        onProgress(sent, size)
                        lastReportedBytes = sent
                        lastReportNanos = now
                    }
                }
            } ?: return "Could not open the selected file."
            output.flush()
            onProgress(sent, size)
            val ack = controlInput.readUTF()
            if (ack != "OK") return "Receiver could not save the file: $ack"
        }
        "Sent $name successfully. Receiver confirmed it was saved."
    } catch (e: Exception) { "Transfer failed: ${e.message ?: "check the local Wi-Fi connection"}" }
}


private fun appInstallFingerprint(context: android.content.Context, apps: List<android.content.pm.ApplicationInfo>): String {
    // Avoid a PackageInfo binder call for every installed app during the cache check.
    // APK file metadata changes when an installed app is updated or replaced.
    return apps.map { info ->
        val source = info.sourceDir?.let { File(it) }
        val updated = source?.lastModified() ?: 0L
        val size = source?.length() ?: 0L
        "${info.packageName}:${updated}:${size}:${info.splitSourceDirs?.size ?: 0}"
    }.sorted().joinToString("|")
}

private fun cleanupLegacyApkCache(context: android.content.Context) {
    val transferActive = context.getSharedPreferences(
        OutgoingTransferService.PREFS, android.content.Context.MODE_PRIVATE
    ).getBoolean("active", false)
    if (transferActive) return
    val legacyDir = File(context.filesDir, "app_apk_cache")
    legacyDir.listFiles()?.forEach { file ->
        // This directory was created exclusively for NEXORA's copied base APKs.
        // Do not touch non-APK files or any received/user files.
        if (file.isFile && file.extension.equals("apk", ignoreCase = true)) {
            runCatching { file.delete() }
        }
    }
    if (legacyDir.isDirectory && legacyDir.listFiles()?.isEmpty() == true) {
        runCatching { legacyDir.delete() }
    }
}

private fun loadInstalledAppsCached(context: android.content.Context, forceRescan: Boolean): List<InstalledAppItem> {
    val prefs = context.getSharedPreferences("rayx_app_library", android.content.Context.MODE_PRIVATE)
    val pm = context.packageManager
    // Only include user apps and system apps with a real launcher entry.
    // This avoids inspecting/caching Android framework services and hidden vendor components.
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val launchableSystemPackages = pm.queryIntentActivities(launcherIntent, 0)
        .mapNotNull { it.activityInfo?.packageName }
        .toHashSet()
    val installed = pm.getInstalledApplications(android.content.pm.PackageManager.GET_META_DATA)
        .filter { info ->
            val isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            !isSystem || (info.packageName != context.packageName && launchableSystemPackages.contains(info.packageName))
        }
    val fingerprint = appInstallFingerprint(context, installed)
    // Older versions copied every installed APK into filesDir/app_apk_cache.
    // Those duplicate archives could consume several gigabytes. Remove only these
    // app-generated .apk cache files when no outgoing transfer is using them.
    cleanupLegacyApkCache(context)
    val result = installed.mapNotNull { info ->
        try {
            val pkg = pm.getPackageInfo(info.packageName, 0)
            // Installed APKs are readable from their package-manager source path.
            // FileProvider exposes only the /data/app subtree; no second copy is needed.
            val apk = File(info.sourceDir ?: return@mapNotNull null)
            if (!apk.isFile || !apk.canRead()) return@mapNotNull null
            InstalledAppItem(
                pm.getApplicationLabel(info).toString(), info.packageName, pkg.versionName ?: "Unknown",
                pkg.versionCode.toLong(), apk.absolutePath, apk.length(), !info.splitSourceDirs.isNullOrEmpty(),
                (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0,
                pkg.requestedPermissions?.toList() ?: emptyList(), info.loadIcon(pm).toBitmap(64, 64), pkg.lastUpdateTime
            )
        } catch (_: Exception) { null }
    }.sortedBy { it.label.lowercase() }
    prefs.edit().putLong("last_scan_at", System.currentTimeMillis())
        .putString("snapshot", org.json.JSONObject().put("fingerprint", fingerprint).toString()).apply()
    return result
}


private fun loadCachedMediaItems(prefs: android.content.SharedPreferences, key: String): List<MediaItemInfo> {
    val array = try { org.json.JSONArray(prefs.getString(key, "[]") ?: "[]") } catch (_: Exception) { org.json.JSONArray() }
    return (0 until array.length()).mapNotNull { index ->
        try {
            val item = array.getJSONObject(index)
            MediaItemInfo(item.optString("name"), Uri.parse(item.optString("uri")), item.optLong("size"), item.optString("mime"), item.optLong("modified"), item.optLong("duration"))
        } catch (_: Exception) { null }
    }
}

private fun saveCachedMediaItems(prefs: android.content.SharedPreferences, key: String, generationKey: String, items: List<MediaItemInfo>, generation: Long) {
    val array = org.json.JSONArray()
    items.forEach { item ->
        array.put(org.json.JSONObject().put("name", item.name).put("uri", item.uri.toString()).put("size", item.size).put("mime", item.mime).put("modified", item.modified).put("duration", item.durationMs))
    }
    prefs.edit().putString(key, array.toString()).putLong(generationKey, generation).apply()
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}


private fun selectedTransferItemSize(context: android.content.Context, uri: Uri): Long {
    return try {
        val fromQuery = context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.SIZE),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else -1L
            } else -1L
        } ?: -1L
        if (fromQuery >= 0L) fromQuery
        else context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }?.coerceAtLeast(0L) ?: 0L
    } catch (_: Exception) { 0L }
}
