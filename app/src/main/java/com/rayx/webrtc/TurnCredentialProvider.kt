package com.rayx.webrtc

import com.rayx.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches short-lived TURN credentials from a user-configured HTTPS endpoint.
 * The endpoint must mint ephemeral credentials; static TURN secrets must never
 * be shipped inside the Android APK.
 *
 * Response:
 * { "iceServers": [{ "urls": ["turn:host:3478?transport=udp"],
 *   "username": "temporary-user", "credential": "temporary-password" }] }
 */
object TurnCredentialProvider {
    suspend fun fetch(): List<PeerConnectionManager.IceServerConfig> = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.NEXORA_TURN_CREDENTIALS_URL.trim()
        if (endpoint.isBlank()) return@withContext emptyList()
        require(endpoint.startsWith("https://", ignoreCase = true)) {
            "TURN credential endpoint must use HTTPS."
        }
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
        }
        try {
            check(connection.responseCode in 200..299) { "TURN credential service returned HTTP " + connection.responseCode }
            val body = connection.inputStream.bufferedReader().use { it.readText().take(64 * 1024) }
            val root = JSONObject(body)
            val servers = root.optJSONArray("iceServers") ?: JSONArray()
            buildList {
                for (index in 0 until servers.length()) {
                    val item = servers.optJSONObject(index) ?: continue
                    val urlsValue = item.opt("urls")
                    val urls = when (urlsValue) {
                        is String -> listOf(urlsValue)
                        is JSONArray -> buildList {
                            for (urlIndex in 0 until urlsValue.length()) {
                                urlsValue.optString(urlIndex).takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                        else -> emptyList()
                    }.filter { it.startsWith("turn:", true) || it.startsWith("turns:", true) }
                    val username = item.optString("username")
                    val credential = item.optString("credential")
                    if (urls.isNotEmpty() && username.isNotBlank() && credential.isNotBlank()) {
                        add(PeerConnectionManager.IceServerConfig(urls, username, credential))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
