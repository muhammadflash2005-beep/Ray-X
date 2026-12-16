package com.rayx.gamemode.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.rayx.gamemode.detection.GameDetectionManager
import com.rayx.gamemode.detection.GameDetectionService
import com.rayx.gamemode.monitor.SessionRecorder
import com.rayx.gamemode.profile.GameProfileRepository

class GameModeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val detector = GameDetectionManager(this)
        val repository = GameProfileRepository(this)
        val recorder = SessionRecorder(this)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val saved = remember { getSharedPreferences(GameDetectionService.PREFS, MODE_PRIVATE) }
                    var games by remember { mutableStateOf(detector.installedGames()) }
                    var selected by remember { mutableStateOf(saved.getStringSet(GameDetectionService.KEY_SELECTED_GAMES, emptySet()).orEmpty().toSet()) }
                    var usageGranted by remember { mutableStateOf(detector.hasUsageAccess()) }
                    var profileChoice by remember { mutableStateOf("balanced") }
                    val profiles = remember { repository.allProfiles() }
                    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("GAMEMODE", style = MaterialTheme.typography.headlineMedium)
                        Text("Choose which games NEXORA should detect. Monitoring runs only while you enable it.")
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (usageGranted) "Usage access: enabled" else "Usage access: required")
                                Button(onClick = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) { Text("OPEN USAGE ACCESS SETTINGS") }
                                Text("Floating overlay is optional. Automatic detection requires Usage Access.")
                                Button(onClick = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }) { Text("OVERLAY PERMISSION") }
                            }
                        }
                        Text("YOUR GAMES (\${games.size})", style = MaterialTheme.typography.titleMedium)
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(games, key = { it.packageName }) { app ->
                                val label = app.loadLabel(packageManager).toString()
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = app.packageName in selected, onCheckedChange = { checked ->
                                        selected = if (checked) selected + app.packageName else selected - app.packageName
                                        saved.edit().putStringSet(GameDetectionService.KEY_SELECTED_GAMES, selected).apply()
                                        repository.assignGame(app.packageName, profileChoice)
                                    })
                                    Column(Modifier.weight(1f)) {
                                        Text(label)
                                        Text(app.packageName, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        Text("Default profile")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("performance", "balanced", "battery").forEach { id ->
                                Button(onClick = {
                                    profileChoice = id
                                    selected.forEach { repository.assignGame(it, id) }
                                }) { Text(profiles.firstOrNull { it.id == id }?.displayName ?: id) }
                            }
                        }
                        Text("Active session: \${recorder.activeSession()?.packageName ?: "none"}")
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
                            }) { Text("STOP") }
                        }
                        Text("Recent sessions", style = MaterialTheme.typography.titleMedium)
                        recorder.history().take(5).forEach { session ->
                            Text("\${session.packageName} • \${if (session.endedAtMillis == null) "Active" else "Completed"}")
                        }
                    }
                }
            }
        }
    }
}
