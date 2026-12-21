package com.rayx.webrtc

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates the offerer/answerer handshake. The Firebase room carries signaling only;
 * the transfer itself is sent through the peer-to-peer DataChannel.
 */
class WebRtcSession(
    context: Context,
    private val signaling: SignalingClient = SignalingClient(context),
    private val onChannelReady: (DataChannel) -> Unit,
    private val onDataMessage: (DataChannel.Buffer) -> Unit = {},
    private val onConnectionState: (PeerConnection.IceConnectionState) -> Unit,
    private val onFailure: (String) -> Unit
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closed = AtomicBoolean(false)
    private val manager = PeerConnectionManager(
        context = context,
        onLocalCandidate = { candidate ->
            activeCode?.let { code ->
                val side = activeSide ?: return@let
                scope.launch {
                    runCatching { signaling.publishCandidate(code, side, candidate) }
                        .onFailure { onFailure(it.message ?: "Could not publish ICE candidate") }
                }
            }
        },
        onDataChannel = { channel ->
            channel.registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit
                override fun onStateChange() {
                    if (channel.state() == DataChannel.State.OPEN) markChannelReady(channel)
                }
                override fun onMessage(buffer: DataChannel.Buffer) = onDataMessage(buffer)
            })
            if (channel.state() == DataChannel.State.OPEN) markChannelReady(channel)
        },
        onState = onConnectionState,
        onError = onFailure
    )
    private var activeCode: String? = null
    private var activeSide: SignalingClient.Side? = null
    private val listeners = mutableListOf<AutoCloseable>()
    private val channelReady = AtomicBoolean(false)

    private fun markChannelReady(channel: DataChannel) {
        if (!channelReady.compareAndSet(false, true)) return
        onChannelReady(channel)
        val code = activeCode
        if (code != null && activeSide == SignalingClient.Side.SENDER) {
            scope.launch { runCatching { signaling.deleteRoom(code) } }
        }
    }

    fun startSender(code: String, turnServers: List<PeerConnectionManager.IceServerConfig> = emptyList(), onRoomReady: () -> Unit = {}) {
        require(PairingCode.isValid(code)) { "Enter a valid 8-character pairing code" }
        check(activeCode == null) { "A WebRTC session is already active" }
        activeCode = code
        activeSide = SignalingClient.Side.SENDER
        scope.launch {
            try {
                signaling.createRoom(code)
                onRoomReady()
                check(manager.create(serversWithStun(turnServers))) { "Could not create peer connection" }
                manager.createReliableDataChannel()
                listeners += signaling.observeCandidates(code, SignalingClient.Side.SENDER, manager::addRemoteCandidate, onFailure)
                listeners += signaling.observeDescription(code, "answer", { answer ->
                    manager.setRemoteDescription(answer) { }
                }, onFailure)
                manager.createOffer { offer ->
                    scope.launch { runCatching { signaling.publishDescription(code, SignalingClient.Side.SENDER, offer) }
                        .onFailure { onFailure(it.message ?: "Could not publish offer") } }
                }
                withTimeout(PairingCode.VALIDITY_MS) { while (!closed.get() && manager.currentChannel()?.state() != DataChannel.State.OPEN) kotlinx.coroutines.delay(250) }
            } catch (error: Exception) {
                if (activeSide == SignalingClient.Side.SENDER) runCatching { signaling.deleteRoom(code) }
                if (!closed.get()) onFailure(error.message ?: "WebRTC connection failed")
            }
        }
    }

    fun startReceiver(code: String, turnServers: List<PeerConnectionManager.IceServerConfig> = emptyList()) {
        require(PairingCode.isValid(code)) { "Enter a valid 8-character pairing code" }
        check(activeCode == null) { "A WebRTC session is already active" }
        activeCode = code
        activeSide = SignalingClient.Side.RECEIVER
        scope.launch {
            try {
                signaling.claimRoom(code)
                check(manager.create(serversWithStun(turnServers))) { "Could not create peer connection" }
                listeners += signaling.observeCandidates(code, SignalingClient.Side.RECEIVER, manager::addRemoteCandidate, onFailure)
                listeners += signaling.observeDescription(code, "offer", { offer ->
                    manager.setRemoteDescription(offer) {
                        manager.createAnswer { answer ->
                            scope.launch { runCatching { signaling.publishDescription(code, SignalingClient.Side.RECEIVER, answer) }
                                .onFailure { onFailure(it.message ?: "Could not publish answer") } }
                        }
                    }
                }, onFailure)
                withTimeout(30_000) { while (!closed.get() && manager.currentChannel()?.state() != DataChannel.State.OPEN) kotlinx.coroutines.delay(250) }
            } catch (error: Exception) {
                if (!closed.get()) onFailure(error.message ?: "WebRTC connection failed")
            }
        }
    }

    private fun serversWithStun(turn: List<PeerConnectionManager.IceServerConfig>) =
        listOf(PeerConnectionManager.IceServerConfig(listOf("stun:stun.l.google.com:19302"))) + turn

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        listeners.forEach { runCatching { it.close() } }
        listeners.clear()
        manager.close()
        val code = activeCode
        if (code != null && activeSide == SignalingClient.Side.SENDER) {
            scope.launch {
                runCatching { signaling.deleteRoom(code) }
                scope.cancel()
            }
        } else {
            scope.cancel()
        }
    }
}
