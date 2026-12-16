package com.rayx.gamemode.detection

sealed interface GameDetectionEvent {
    data class ForegroundGameStarted(val packageName: String, val detectedAtMillis: Long) : GameDetectionEvent
    data class ForegroundGameStopped(val packageName: String, val detectedAtMillis: Long) : GameDetectionEvent
}
