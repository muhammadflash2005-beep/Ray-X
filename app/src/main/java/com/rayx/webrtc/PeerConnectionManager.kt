package com.rayx.webrtc

import android.content.Context
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SessionDescription
import org.webrtc.SdpObserver
import org.webrtc.VideoDecoderFactory
import org.webrtc.VideoEncoderFactory
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Data-channel-only peer connection. No audio/video tracks or capture permissions are used.
 * TURN URLs and credentials are supplied at runtime; never embed TURN credentials in the APK.
 */
class PeerConnectionManager(
    context: Context,
    private val onLocalCandidate: (IceCandidate) -> Unit,
    private val onDataChannel: (DataChannel) -> Unit,
    private val onState: (PeerConnection.IceConnectionState) -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val closed = AtomicBoolean(false)
    private var peer: PeerConnection? = null
    private var channel: DataChannel? = null
    private val candidateLock = Any()
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    @Volatile private var remoteDescriptionSet = false

    init {
        initializeFactory(appContext)
    }

    fun create(iceServers: List<IceServerConfig> = defaultStunServers()): Boolean {
        check(!closed.get()) { "Peer connection manager is closed" }
        if (peer != null) return true
        val servers = iceServers.mapNotNull { config ->
            if (config.urls.isEmpty()) null else PeerConnection.IceServer.builder(config.urls)
                .setUsername(config.username)
                .setPassword(config.credential)
                .createIceServer()
        }
        val configuration = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        peer = checkNotNull(factory) { "WebRTC factory is not initialized" }.createPeerConnection(configuration, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = onState(state)
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
            override fun onIceCandidate(candidate: IceCandidate) = onLocalCandidate(candidate)
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
            override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
            override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit
            override fun onDataChannel(dataChannel: DataChannel) {
                channel = dataChannel
                onDataChannel(dataChannel)
            }
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(
                receiver: org.webrtc.RtpReceiver,
                streams: Array<out org.webrtc.MediaStream>
            ) = Unit
            override fun onTrack(transceiver: org.webrtc.RtpTransceiver) = Unit
        })
        if (peer == null) onError("Could not create WebRTC peer connection")
        return peer != null
    }

    fun createReliableDataChannel(): DataChannel {
        val connection = checkNotNull(peer) { "Create the peer connection first" }
        val init = DataChannel.Init().apply {
            ordered = true
            negotiated = false
        }
        return checkNotNull(connection.createDataChannel("nexora-transfer", init)) {
            "Could not create transfer data channel"
        }.also { channel = it; onDataChannel(it) }
    }

    fun createOffer(onCreated: (SessionDescription) -> Unit) {
        val connection = checkNotNull(peer)
        connection.createOffer(object : SdpObserver {
            override fun onCreateSuccess(description: SessionDescription) {
                connection.setLocalDescription(object : SdpObserver {
                    override fun onSetSuccess() = onCreated(description)
                    override fun onSetFailure(error: String) = onError("Set local offer failed: $error")
                    override fun onCreateSuccess(sdp: SessionDescription) = Unit
                    override fun onCreateFailure(error: String) = onError(error)
                }, description)
            }
            override fun onSetSuccess() = Unit
            override fun onCreateFailure(error: String) = onError("Create offer failed: $error")
            override fun onSetFailure(error: String) = onError(error)
        }, MediaConstraints())
    }

    fun createAnswer(onCreated: (SessionDescription) -> Unit) {
        val connection = checkNotNull(peer)
        connection.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(description: SessionDescription) {
                connection.setLocalDescription(object : SdpObserver {
                    override fun onSetSuccess() = onCreated(description)
                    override fun onSetFailure(error: String) = onError("Set local answer failed: $error")
                    override fun onCreateSuccess(sdp: SessionDescription) = Unit
                    override fun onCreateFailure(error: String) = onError(error)
                }, description)
            }
            override fun onSetSuccess() = Unit
            override fun onCreateFailure(error: String) = onError("Create answer failed: $error")
            override fun onSetFailure(error: String) = onError(error)
        }, MediaConstraints())
    }

    fun setRemoteDescription(description: SessionDescription, onReady: () -> Unit) {
        checkNotNull(peer).setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                val queued = synchronized(candidateLock) {
                    remoteDescriptionSet = true
                    pendingRemoteCandidates.toList().also { pendingRemoteCandidates.clear() }
                }
                queued.forEach { candidate ->
                    if (!checkNotNull(peer).addIceCandidate(candidate)) onError("Could not apply a queued ICE candidate")
                }
                onReady()
            }
            override fun onSetFailure(error: String) = onError("Set remote description failed: $error")
            override fun onCreateSuccess(sdp: SessionDescription) = Unit
            override fun onCreateFailure(error: String) = onError(error)
        }, description)
    }

    fun addRemoteCandidate(candidate: IceCandidate): Boolean {
        val connection = checkNotNull(peer)
        synchronized(candidateLock) {
            if (!remoteDescriptionSet) {
                pendingRemoteCandidates += candidate
                return true
            }
        }
        return connection.addIceCandidate(candidate)
    }

    fun send(bytes: ByteArray): Boolean {
        val data = channel ?: return false
        if (data.state() != DataChannel.State.OPEN) return false
        return data.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), true))
    }

    fun currentChannel(): DataChannel? = channel

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try { channel?.close() } catch (_: Exception) {}
        try { channel?.dispose() } catch (_: Exception) {}
        try { peer?.close() } catch (_: Exception) {}
        try { peer?.dispose() } catch (_: Exception) {}
        channel = null
        peer = null
        synchronized(candidateLock) { pendingRemoteCandidates.clear(); remoteDescriptionSet = false }
    }

    data class IceServerConfig(
        val urls: List<String>,
        val username: String = "",
        val credential: String = ""
    )

    companion object {
        private val initialized = AtomicBoolean(false)
        @Volatile private var factory: PeerConnectionFactory? = null

        private fun initializeFactory(context: Context) {
            if (factory == null) synchronized(this) {
                if (factory != null) return
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions()
                )
                factory = PeerConnectionFactory.builder()
                    .setOptions(PeerConnectionFactory.Options())
                    .createPeerConnectionFactory()
            }
        }

        private fun defaultStunServers() = listOf(
            IceServerConfig(listOf("stun:stun.l.google.com:19302"))
        )
    }
}
