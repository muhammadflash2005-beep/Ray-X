package com.rayx.webrtc

import android.content.Context
import android.net.Uri
import org.webrtc.DataChannel
import org.webrtc.PeerConnection

/**
 * Application-facing coordinator joining Firebase signaling, WebRTC and streaming files.
 * UI code supplies user approval through acceptIncoming/rejectIncoming.
 */
class WebRtcTransferClient(
    context: Context,
    private val callbacks: Callbacks
) : AutoCloseable {
    interface Callbacks : WebRtcFileTransfer.Callbacks {
        fun onConnected()
        fun onConnectionState(state: PeerConnection.IceConnectionState)
        fun onFailure(message: String)
    }

    private val resolver = context.applicationContext.contentResolver
    private var transfer: WebRtcFileTransfer? = null
    private val session = WebRtcSession(
        context = context,
        onChannelReady = { channel ->
            runCatching {
                transfer?.close()
                transfer = WebRtcFileTransfer(channel, resolver, callbacks)
                callbacks.onConnected()
            }.onFailure { callbacks.onFailure(it.message ?: "Could not start file transfer") }
        },
        onDataMessage = { message ->
            val handler = transfer
            if (handler == null) callbacks.onFailure("Transfer channel is not initialized")
            else handler.onMessage(message)
        },
        onConnectionState = callbacks::onConnectionState,
        onFailure = callbacks::onFailure
    )

    fun connectAsSender(code: String, turnServers: List<PeerConnectionManager.IceServerConfig> = emptyList(), onRoomReady: () -> Unit = {}) =
        session.startSender(code, turnServers, onRoomReady)

    fun connectAsReceiver(code: String, turnServers: List<PeerConnectionManager.IceServerConfig> = emptyList()) =
        session.startReceiver(code, turnServers)

    fun offerFile(uri: Uri, displayName: String? = null, mimeType: String? = null) {
        checkNotNull(transfer) { "Connect to the receiving device first" }.offer(uri, displayName, mimeType)
    }

    fun acceptIncoming(destination: Uri) =
        checkNotNull(transfer) { "Transfer channel is not ready" }.acceptIncoming(destination)

    fun rejectIncoming(reason: String = "Receiver declined") =
        checkNotNull(transfer) { "Transfer channel is not ready" }.rejectIncoming(reason)

    fun cancelTransfer() = transfer?.cancel()

    override fun close() {
        transfer?.close()
        transfer = null
        session.close()
    }
}
