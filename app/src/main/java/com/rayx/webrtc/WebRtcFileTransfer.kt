package com.rayx.webrtc

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.webrtc.DataChannel
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streaming file protocol for the Nexora DataChannel.
 * Files are never loaded wholly into memory. The receiver chooses a destination URI
 * before ACCEPT is sent, so incoming content is not written before explicit approval.
 */
class WebRtcFileTransfer(
    private val channel: DataChannel,
    private val resolver: ContentResolver,
    private val callbacks: Callbacks
) : AutoCloseable {
    interface Callbacks {
        fun onIncomingFile(name: String, size: Long, mimeType: String)
        fun onProgress(sent: Long, total: Long, receiving: Boolean)
        fun onComplete(name: String, size: Long, sha256: String)
        fun onError(message: String)
        fun onCancelled()
        fun onSaved(uri: Uri) = Unit
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closed = AtomicBoolean(false)
    private var pendingName: String? = null
    private var pendingSize = 0L
    private var pendingMime = "application/octet-stream"
    private var output: BufferedOutputStream? = null
    private var receiveDigest: MessageDigest? = null
    private var received = 0L
    private var expectedHash: String? = null
    private var incomingUri: Uri? = null
    private var sending = false
    private var receiving = false
    private var completionAck: CompletableDeferred<String>? = null
    private var deletePartialDestination = false

    fun onMessage(buffer: DataChannel.Buffer) {
        if (closed.get()) return
        try {
            val bytes = ByteArray(buffer.data.remaining())
            buffer.data.get(bytes)
            if (buffer.binary) handleBinary(bytes) else handleControl(TransferProtocol.decodeControl(bytes))
        } catch (error: Exception) {
            fail(error.message ?: "Invalid transfer message")
        }
    }

    init {
        require(channel.state() == DataChannel.State.OPEN) { "DataChannel is not open" }
    }

    fun offer(uri: Uri, displayName: String? = null, mimeType: String? = null) {
        check(!sending && !receiving) { "A file transfer is already active" }
        val metadata = queryMetadata(uri)
        val name = (displayName ?: metadata.first).take(240).ifBlank { "file" }
        val size = metadata.second
        require(size >= 0L) { "The selected file size is unavailable" }
        pendingName = name
        pendingSize = size
        pendingMime = mimeType ?: resolver.getType(uri) ?: "application/octet-stream"
        incomingUri = uri
        sendControl(TransferProtocol.MessageType.OFFER, JSONObject()
            .put("name", name).put("size", size).put("mime", pendingMime))
    }

    /** Call only after the user approves the incoming file and selects a destination. */
    fun acceptIncoming(destination: Uri) {
        check(pendingName != null && !receiving) { "There is no pending incoming file" }
        resolver.openOutputStream(destination, "wt")?.close()
            ?: throw IllegalStateException("Cannot write to the selected destination")
        incomingUri = destination
        deletePartialDestination = true
        receiveDigest = MessageDigest.getInstance("SHA-256")
        received = 0L
        receiving = true
        sendControl(TransferProtocol.MessageType.ACCEPT)
    }

    fun rejectIncoming(reason: String = "Receiver declined") {
        sendControl(TransferProtocol.MessageType.REJECT, JSONObject().put("reason", reason))
        clearPending()
    }

    fun cancel() {
        runCatching { sendControl(TransferProtocol.MessageType.CANCEL) }
        cleanupOutput()
        clearPending()
        sending = false
        receiving = false
        completionAck?.cancel()
        completionAck = null
        callbacks.onCancelled()
    }

    private fun handleControl(message: TransferProtocol.ControlMessage) {
        when (message.type) {
            TransferProtocol.MessageType.OFFER -> {
                pendingName = message.payload.optString("name", "file")
                pendingSize = message.payload.optLong("size", -1L)
                pendingMime = message.payload.optString("mime", "application/octet-stream")
                if (pendingSize < 0L) throw IllegalArgumentException("Invalid incoming file size")
                callbacks.onIncomingFile(pendingName!!, pendingSize, pendingMime)
            }
            TransferProtocol.MessageType.ACCEPT -> {
                val uri = incomingUri ?: throw IllegalStateException("Sender file URI is missing")
                if (sending) return
                sending = true
                scope.launch { sendFile(uri) }
            }
            TransferProtocol.MessageType.REJECT -> {
                sending = false
                callbacks.onError(message.payload.optString("reason", "Receiver declined"))
            }
            TransferProtocol.MessageType.FILE_START -> {
                if (!receiving) throw IllegalStateException("File data arrived before approval")
                expectedHash = message.payload.optString("sha256", "")
                if (expectedHash?.matches(Regex("[0-9a-f]{64}")) != true) throw IllegalArgumentException("Invalid file checksum")
                output = resolver.openOutputStream(checkNotNull(incomingUri), "wt")?.buffered(64 * 1024)
                    ?: throw IllegalStateException("Could not open destination")
            }
            TransferProtocol.MessageType.FILE_END -> finishReceive()
            TransferProtocol.MessageType.CANCEL -> {
                cleanupOutput(); clearPending(); sending = false; receiving = false
                completionAck?.cancel()
                completionAck = null
                callbacks.onCancelled()
            }
            TransferProtocol.MessageType.ERROR -> fail(message.payload.optString("message", "Remote transfer error"))
            TransferProtocol.MessageType.PAUSE, TransferProtocol.MessageType.RESUME -> Unit
            TransferProtocol.MessageType.TRANSFER_COMPLETE -> completionAck?.complete(message.payload.optString("sha256", ""))
        }
    }

    private suspend fun sendFile(uri: Uri) {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = resolver.openInputStream(uri)?.buffered(64 * 1024)
                ?: throw IllegalStateException("Cannot read selected file")
            input.use { stream ->
                val total = pendingSize
                val name = pendingName ?: "file"
                val hashPass = MessageDigest.getInstance("SHA-256")
                val hashBuffer = ByteArray(64 * 1024)
                while (true) {
                    val n = stream.read(hashBuffer)
                    if (n < 0) break
                    hashPass.update(hashBuffer, 0, n)
                }
                val hash = hashPass.digest().joinToString("") { "%02x".format(it) }
                completionAck = CompletableDeferred()
                sendControl(TransferProtocol.MessageType.FILE_START, JSONObject().put("sha256", hash))
                val dataInput = resolver.openInputStream(uri)?.buffered(64 * 1024)
                    ?: throw IllegalStateException("Cannot reopen selected file")
                dataInput.use { data ->
                    val buffer = ByteArray(TransferProtocol.MAX_CHUNK_BYTES)
                    var sent = 0L
                    while (true) {
                        val count = data.read(buffer)
                        if (count < 0) break
                        waitForBufferCapacity()
                        val chunk = buffer.copyOf(count)
                        if (!channel.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(chunk), true))) {
                            throw IllegalStateException("DataChannel rejected a file chunk")
                        }
                        digest.update(chunk)
                        sent += count
                        callbacks.onProgress(sent, total, false)
                    }
                    if (sent != total) throw IllegalStateException("File size changed during transfer")
                }
                val streamedHash = digest.digest().joinToString("") { "%02x".format(it) }
                check(streamedHash == hash) { "Selected file changed while it was being sent" }
                sendControl(TransferProtocol.MessageType.FILE_END)
                val receiverHash = withTimeout(120_000L) { checkNotNull(completionAck).await() }
                check(receiverHash == hash) { "Receiver checksum acknowledgement did not match" }
                completionAck = null
                sending = false
                callbacks.onComplete(name, total, hash)
            }
        } catch (error: Exception) {
            sending = false
            fail(error.message ?: "File sending failed")
        }
    }

    private suspend fun waitForBufferCapacity() {
        while (!closed.get() && channel.state() == DataChannel.State.OPEN &&
            channel.bufferedAmount() > TransferProtocol.HIGH_WATER_MARK_BYTES) delay(20)
        check(!closed.get() && channel.state() == DataChannel.State.OPEN) { "Transfer connection closed" }
    }

    private fun handleBinary(bytes: ByteArray) {
        if (!receiving || output == null) throw IllegalStateException("Unexpected file data")
        if (bytes.isEmpty() || bytes.size > TransferProtocol.MAX_CHUNK_BYTES) throw IllegalArgumentException("Invalid file chunk")
        val next = received + bytes.size
        if (next > pendingSize) throw IllegalArgumentException("Received more data than declared")
        output!!.write(bytes)
        receiveDigest!!.update(bytes)
        received = next
        callbacks.onProgress(received, pendingSize, true)
    }

    private fun finishReceive() {
        output?.flush()
        output?.close()
        output = null
        val actual = receiveDigest?.digest()?.joinToString("") { "%02x".format(it) } ?: ""
        if (received != pendingSize || actual != expectedHash) {
            receiving = false
            throw IllegalStateException("File size or SHA-256 verification failed")
        }
        val name = pendingName ?: "file"
        val size = received
        receiving = false
        deletePartialDestination = false
        val savedUri = incomingUri
        sendControl(TransferProtocol.MessageType.TRANSFER_COMPLETE, JSONObject().put("sha256", actual))
        if (savedUri != null) callbacks.onSaved(savedUri)
        callbacks.onComplete(name, size, actual)
        clearPending()
    }

    private fun queryMetadata(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        return name to size
    }

    private fun sendControl(type: TransferProtocol.MessageType, payload: JSONObject = JSONObject()) {
        check(channel.state() == DataChannel.State.OPEN) { "Transfer connection is not open" }
        val bytes = TransferProtocol.ControlMessage(type, payload).encode()
        check(channel.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(bytes), false))) { "Could not send transfer control message" }
    }

    private fun cleanupOutput() {
        runCatching { output?.close() }
        output = null
        if (deletePartialDestination) {
            incomingUri?.let { uri ->
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                    .onFailure { runCatching { resolver.delete(uri, null, null) } }
            }
            deletePartialDestination = false
        }
    }

    private fun clearPending() {
        cleanupOutput()
        pendingName = null
        pendingSize = 0L
        expectedHash = null
        receiveDigest = null
        incomingUri = null
        received = 0L
    }

    private fun fail(message: String) {
        cleanupOutput()
        clearPending()
        sending = false
        receiving = false
        completionAck?.completeExceptionally(IllegalStateException(message))
        completionAck = null
        callbacks.onError(message)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        cleanupOutput()
        scope.cancel()
        runCatching { channel.unregisterObserver() }
    }
}
