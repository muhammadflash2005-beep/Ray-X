package com.rayx.webrtc

import java.security.SecureRandom

/**
 * One-time pairing codes. The alphabet deliberately omits visually ambiguous characters.
 */
object PairingCode {
    const val LENGTH = 8
    const val VALIDITY_MS = 10 * 60 * 1000L
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun create(): String = buildString(LENGTH) {
        repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
    }

    fun isValid(value: String): Boolean =
        value.length == LENGTH && value.all { it in ALPHABET }

    fun isExpired(createdAt: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (createdAt <= 0L) return true
        val age = now - createdAt
        return age >= VALIDITY_MS || age < -120_000L
    }
}
