package com.rayx.webrtc

import org.json.JSONObject
import java.nio.ByteBuffer

/**
 * Wire framing for Nexora's reliable ordered DataChannel.
 * Text frames are JSON control messages; binary frames are raw file chunks.
 */
object TransferProtocol {
    const val CHANNEL_LABEL = "nexora-transfer"
    const val MAX_CHUNK_BYTES = 16 * 1024
    const val HIGH_WATER_MARK_BYTES = 1024L * 1024L

    enum class MessageType {
        OFFER, ACCEPT, REJECT, FILE_START, FILE_END, TRANSFER_COMPLETE, CANCEL, ERROR, PAUSE, RESUME
    }

    data class ControlMessage(val type: MessageType, val payload: JSONObject = JSONObject()) {
        fun encode(): ByteArray = JSONObject()
            .put("type", type.name)
            .put("payload", payload)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    fun decodeControl(bytes: ByteArray): ControlMessage {
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        val type = MessageType.valueOf(root.getString("type"))
        return ControlMessage(type, root.optJSONObject("payload") ?: JSONObject())
    }

    fun binaryChunk(bytes: ByteArray, offset: Int, length: Int): ByteBuffer {
        require(length in 1..MAX_CHUNK_BYTES)
        require(offset >= 0 && offset + length <= bytes.size)
        return ByteBuffer.wrap(bytes, offset, length).slice()
    }

    fun isBinary(buffer: ByteBuffer): Boolean = buffer.remaining() > 0
}
