package com.rayx.gamemode.ui

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import com.rayx.gamemode.detection.GameDetectionManager
import com.rayx.gamemode.detection.GameDetectionService
import com.rayx.gamemode.monitor.BatteryMonitor
import com.rayx.gamemode.monitor.PerformanceMonitor
import com.rayx.gamemode.monitor.DisplayModeAdvisor
import com.rayx.gamemode.monitor.SessionRecorder
import com.rayx.gamemode.monitor.ThermalMonitor
import com.rayx.gamemode.network.NetworkMonitor
import com.rayx.gamemode.profile.GameProfile
import com.rayx.gamemode.profile.GameProfileMode
import com.rayx.gamemode.profile.GameProfileRepository
import com.rayx.RayXThemeTokens
import com.rayx.buildRayXPalette
import com.rayx.LocalRayXPalette
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider

class GameModeActivity : ComponentActivity() {
    private var refreshPermissionState: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        refreshPermissionState?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val detector = GameDetectionManager(this)
        val repository = GameProfileRepository(this)
        val recorder = SessionRecorder(this)
        val batteryMonitor = BatteryMonitor(this)
        val thermalMonitor = ThermalMonitor(this)
        val performanceMonitor = PerformanceMonitor(this)
        val networkMonitor = NetworkMonitor(this)
        val displayAdvisor = DisplayModeAdvisor(this)

        val themePrefs = getSharedPreferences("rayx_theme", MODE_PRIVATE)
        val storedBackground = themePrefs.getInt("background_rgb", RayXThemeTokens.DarkThemes.first().background)
        val storedAccent = themePrefs.getInt("accent_rgb", RayXThemeTokens.DarkThemes.first().accent)
        val appPalette = buildRayXPalette(storedBackground, storedAccent)
        setContent {
            CompositionLocalProvider(LocalRayXPalette provides appPalette) {
                val scheme = if (appPalette.isDark) darkColorScheme(primary = appPalette.accent, background = appPalette.background, surface = appPalette.panel, onBackground = appPalette.text, onSurface = appPalette.text) else lightColorScheme(primary = appPalette.accent, background = appPalette.background, surface = appPalette.panel, onBackground = appPalette.text, onSurface = appPalette.text)
                MaterialTheme(colorScheme = scheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val saved = remember { getSharedPreferences(GameDetectionService.PREFS, MODE_PRIVATE) }
                    var selected by remember {
                        mutableStateOf(saved.getStringSet(GameDetectionService.KEY_SELECTED_GAMES, emptySet()).orEmpty().toSet())
                    }
                    var usageGranted by remember { mutableStateOf(detector.hasUsageAccess()) }
                    var profileChoice by remember { mutableStateOf(saved.getString("default_profile", "balanced") ?: "balanced") }
                    var searchQuery by remember { mutableStateOf("") }
                    var customProfileName by remember { mutableStateOf("") }
                    val assignments = remember { mutableStateMapOf<String, String>().apply { putAll(repository.assignedGames()) } }
                    var suppressNotifications by remember { mutableStateOf(saved.getBoolean("suppress_notifications", false)) }
                    var notificationPolicyGranted by remember {
                        mutableStateOf(getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
                    }
                    var activeSession by remember { mutableStateOf(recorder.activeSession()) }
                    var recentSessions by remember { mutableStateOf(recorder.history().take(5)) }
                    var batteryReading by remember { mutableStateOf(batteryMonitor.read()) }
                    var thermalReading by remember { mutableStateOf(thermalMonitor.read()) }
                    var performanceReading by remember { mutableStateOf(performanceMonitor.read()) }
                    var networkReading by remember { mutableStateOf(networkMonitor.read()) }
                    val displayModes = remember { displayAdvisor.supportedModes() }
                    val currentRefreshRate = remember { displayAdvisor.currentRefreshRateHz() }
                    val profiles = remember { mutableStateListOf<GameProfile>().apply { addAll(repository.allProfiles()) } }
                    SideEffect {
                        refreshPermissionState = {
                            usageGranted = detector.hasUsageAccess()
                            notificationPolicyGranted = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
                            batteryReading = batteryMonitor.read()
                            thermalReading = thermalMonitor.read()
                            performanceReading = performanceMonitor.read()
                            networkReading = networkMonitor.read()
                            activeSession = recorder.activeSession()
                            recentSessions = recorder.history().take(5)
                        }
                    }
                    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
                        if (uri != null) {
                            val result = runCatching {
                                val csv = buildString {
                                    appendLine("package,profile,started_at,ended_at,duration_seconds,peak_battery_temperature_c,highest_thermal_status")
                                    recorder.history().forEach { session ->
                                        val duration = session.durationMillis ?: (System.currentTimeMillis() - session.startedAtMillis).coerceAtLeast(0L)
                                        val values = listOf(
                                            session.packageName, session.profileId,
                                            session.startedAtMillis.toString(), session.endedAtMillis?.toString().orEmpty(),
                                            (duration / 1000L).toString(),
                                            session.peakBatteryTemperatureCelsius?.toString().orEmpty(),
                                            session.highestThermalStatus?.toString().orEmpty()
                                        )
                                        appendLine(values.joinToString(",") { value -> "\"" + value.replace("\"", "\"\"") + "\"" })
                                    }
                                }
                                contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
                                    ?: error("Could not open the selected file.")
                            }
                            Toast.makeText(
                                this@GameModeActivity,
                                if (result.isSuccess) "Session CSV exported." else "CSV export failed.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }

                    val games = remember { detector.installedGames() }
                    val visibleGames = games.filter { it.loadLabel(packageManager).toString().contains(searchQuery, ignoreCase = true) }

                    LaunchedEffect(Unit) {
                        while (true) {
                            delay(1_000L)
                            batteryReading = batteryMonitor.read()
                            thermalReading = thermalMonitor.read()
                            performanceReading = performanceMonitor.read()
                            networkReading = networkMonitor.read()
                            activeSession = recorder.activeSession()
                            recentSessions = recorder.history().take(5)
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            GameModeHeroHeader(gameCount = games.size, selectedCount = selected.size)
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(if (usageGranted) "Usage access: enabled" else "Usage access: required")
                                    Button(onClick = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) {
                                        Text("OPEN USAGE ACCESS SETTINGS")
                                    }
                                    Text("Floating overlay is optional. Automatic detection requires Usage Access.")
                                    Button(onClick = {
                                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                    }) { Text("OVERLAY PERMISSION") }
                                }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text("DEVICE STATUS", style = MaterialTheme.typography.titleMedium)
                                    Text("Battery: ${batteryReading.percent?.let { "$it%" } ?: "Unavailable"} • ${if (batteryReading.isCharging == true) "Charging" else if (batteryReading.isCharging == false) "On battery" else "Power state unavailable"}")
                                    Text("Battery temperature: ${batteryReading.temperatureCelsius?.let { String.format("%.1f°C", it) } ?: "Unavailable"}")
                                    Text("Thermal state: ${thermalReading.statusLabel}")
                                    Text("App memory: ${performanceReading.processMemoryBytes?.let { "${it / (1024L * 1024L)} MB" } ?: "Unavailable"}")
                                    Text("Network: ${networkReading.networkType ?: "Offline / unavailable"} • RX ${networkReading.rxBytesPerSecond?.let { "${it / 1024L} KB/s" } ?: "Sampling"} • TX ${networkReading.txBytesPerSecond?.let { "${it / 1024L} KB/s" } ?: "Sampling"}")
                                    Text("Display refresh: ${currentRefreshRate?.let { String.format("%.0f Hz", it) } ?: "Unavailable"} • Supported: ${displayModes.map { it.refreshRateHz.toInt() }.distinct().joinToString(", ").ifBlank { "Unavailable" }} Hz", style = MaterialTheme.typography.bodySmall)
                                    Text("Refresh-rate information is advisory; GameMode does not force display modes. Game FPS is not exposed by standard Android APIs here, so no estimated FPS is shown.", style = MaterialTheme.typography.bodySmall)
                                    Button(onClick = {
                                        batteryReading = batteryMonitor.read()
                                        thermalReading = thermalMonitor.read()
                                        performanceReading = performanceMonitor.read()
                                        networkReading = networkMonitor.read()
                                        activeSession = recorder.activeSession()
                                        recentSessions = recorder.history().take(5)
                                        usageGranted = detector.hasUsageAccess()
                                        notificationPolicyGranted = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
                                    }) { Text("REFRESH STATUS") }
                                }
                            }
                        }
                        item {
                            Text("YOUR GAMES (${games.size})", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Search installed apps") },
                                singleLine = true
                            )
                        }
                        items(visibleGames, key = { it.packageName }) { app ->
                            val label = app.loadLabel(packageManager).toString()
                            GameCardSurface {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                val gameIcon = remember(app.packageName) { app.loadIcon(packageManager).toBitmap().asImageBitmap() }
                                Image(
                                    bitmap = gameIcon,
                                    contentDescription = "$label icon",
                                    modifier = Modifier.padding(end = 10.dp).size(42.dp),
                                    contentScale = ContentScale.Fit
                                )
                                Checkbox(checked = app.packageName in selected, onCheckedChange = { checked ->
                                    selected = if (checked) selected + app.packageName else selected - app.packageName
                                    saved.edit().putStringSet(GameDetectionService.KEY_SELECTED_GAMES, selected).apply()
                                    val assigned = if (suppressNotifications) "focus" else assignments[app.packageName] ?: profileChoice
                                    if (suppressNotifications) {
                                        repository.saveCustomProfile(GameProfile(
                                            id = "focus", displayName = "Focus", mode = GameProfileMode.CUSTOM,
                                            keepScreenOn = true, suppressNotifications = true
                                        ))
                                    }
                                    assignments[app.packageName] = assigned
                                    repository.assignGame(app.packageName, assigned)
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(label)
                                    Text(app.packageName, style = MaterialTheme.typography.labelSmall)
                                    var profileMenuOpen by remember(app.packageName) { mutableStateOf(false) }
                                    val assignedId = assignments[app.packageName] ?: "balanced"
                                    TextButton(onClick = { profileMenuOpen = true }) {
                                        Text("Profile: ${if (assignedId == "focus") "Focus" else profiles.firstOrNull { it.id == assignedId }?.displayName ?: "Balanced"}")
                                    }
                                    DropdownMenu(expanded = profileMenuOpen, onDismissRequest = { profileMenuOpen = false }) {
                                        (profiles.map { it.id } + "focus").distinct().forEach { id ->
                                            DropdownMenuItem(
                                                text = { Text(when (id) { "focus" -> "Focus (DND)"; else -> profiles.firstOrNull { it.id == id }?.displayName ?: "Balanced" }) },
                                                onClick = {
                                                    if (id == "focus") repository.saveCustomProfile(GameProfile(
                                                        id = "focus", displayName = "Focus", mode = GameProfileMode.CUSTOM,
                                                        keepScreenOn = true, suppressNotifications = true
                                                    ))
                                                    assignments[app.packageName] = id
                                                    repository.assignGame(app.packageName, id)
                                                    profileMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                                TextButton(onClick = {
                                    val launchIntent = packageManager.getLaunchIntentForPackage(app.packageName)
                                    if (launchIntent != null) startActivity(launchIntent)
                                    else Toast.makeText(this@GameModeActivity, "This game cannot be launched from NEXORA.", Toast.LENGTH_SHORT).show()
                                }) { Text("PLAY") }
                            }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("CREATE CUSTOM PROFILE", style = MaterialTheme.typography.titleMedium)
                                    OutlinedTextField(
                                        value = customProfileName,
                                        onValueChange = { customProfileName = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Profile name") },
                                        singleLine = true
                                    )
                                    Button(onClick = {
                                        val name = customProfileName.trim()
                                        if (name.isNotEmpty()) {
                                            val id = "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                                            val profile = GameProfile(
                                                id = id, displayName = name, mode = GameProfileMode.CUSTOM,
                                                keepScreenOn = true, suppressNotifications = false
                                            )
                                            repository.saveCustomProfile(profile)
                                            profiles.removeAll { it.id == id }
                                            profiles.add(profile)
                                            customProfileName = ""
                                            Toast.makeText(this@GameModeActivity, "Custom profile saved.", Toast.LENGTH_SHORT).show()
                                        }
                                    }, enabled = customProfileName.isNotBlank()) { Text("SAVE PROFILE") }
                                    Text("Custom profiles are stored locally on this device.", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        item {
                            Text("Default profile")
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("performance", "balanced", "battery").forEach { id ->
                                    Button(onClick = {
                                        profileChoice = id
                                        saved.edit().putString("default_profile", id).apply()

                                    }) { Text(profiles.firstOrNull { it.id == id }?.displayName ?: id) }
                                }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("FOCUS / DND")
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Suppress notifications during selected games", modifier = Modifier.weight(1f))
                                        Switch(checked = suppressNotifications, onCheckedChange = { enabled ->
                                            suppressNotifications = enabled
                                            saved.edit().putBoolean("suppress_notifications", enabled).apply()
                                            if (enabled) {
                                                repository.saveCustomProfile(GameProfile(
                                                    id = "focus", displayName = "Focus", mode = GameProfileMode.CUSTOM,
                                                    keepScreenOn = true, suppressNotifications = true
                                                ))
                                            }
                                            selected.forEach { packageName ->
                                                val id = if (enabled) "focus" else profileChoice
                                                assignments[packageName] = id
                                                repository.assignGame(packageName, id)
                                            }
                                        })
                                    }
                                    Text(if (notificationPolicyGranted) "Notification policy access: enabled" else "Notification policy access: required only for DND")
                                    Button(onClick = {
                                        startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                    }) { Text("DND PERMISSION SETTINGS") }
                                    Text("GameMode changes notification interruption only. It does not lower media, ringtone or alarm volume.", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        item {
                            Text("Active session: ${activeSession?.packageName ?: "none"}")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(modifier = Modifier.weight(1f), onClick = {
                                    usageGranted = detector.hasUsageAccess()
                                    if (!usageGranted) {
                                        Toast.makeText(this@GameModeActivity, "Enable Usage Access first.", Toast.LENGTH_LONG).show()
                                    } else if (selected.isEmpty()) {
                                        Toast.makeText(this@GameModeActivity, "Select at least one game.", Toast.LENGTH_LONG).show()
                                    } else {
                                        saved.edit().putStringSet(GameDetectionService.KEY_SELECTED_GAMES, selected).apply()
                                        ContextCompat.startForegroundService(this@GameModeActivity, Intent(this@GameModeActivity, GameDetectionService::class.java))
                                        Toast.makeText(this@GameModeActivity, "Game detection started.", Toast.LENGTH_SHORT).show()
                                    }
                                }) { Text("START DETECTION") }
                                Button(modifier = Modifier.weight(1f), onClick = {
                                    startService(Intent(this@GameModeActivity, GameDetectionService::class.java).setAction(GameDetectionService.ACTION_STOP))
                                    activeSession = recorder.activeSession()
                                    recentSessions = recorder.history().take(5)
                                }) { Text("STOP") }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Recent sessions", style = MaterialTheme.typography.titleMedium)
                                Button(onClick = { exportLauncher.launch("nexora-gamemode-sessions.csv") }) { Text("EXPORT CSV") }
                            }
                        }
                        items(recentSessions, key = { it.id }) { session ->
                            Text("${session.packageName} • ${if (session.endedAtMillis == null) "Active" else "Completed"}")
                        }
                    }
                }
                }
            }
        }
    }
}
