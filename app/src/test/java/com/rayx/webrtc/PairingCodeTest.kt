package com.rayx.webrtc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {
    @Test
    fun generatedCodesUseEightUnambiguousCharacters() {
        repeat(500) {
            val code = PairingCode.create()
            assertEquals(PairingCode.LENGTH, code.length)
            assertTrue(PairingCode.isValid(code))
            assertFalse(code.any { it in "01ILO" })
        }
    }

    @Test
    fun pairingExpiryUsesTenMinuteWindowAndToleratesSmallClockSkew() {
        val createdAt = 1_000_000L
        assertFalse(PairingCode.isExpired(createdAt, createdAt))
        assertFalse(PairingCode.isExpired(createdAt, createdAt + PairingCode.VALIDITY_MS))
        assertTrue(PairingCode.isExpired(createdAt, createdAt + PairingCode.VALIDITY_MS + 1L))
        assertFalse(PairingCode.isExpired(createdAt, createdAt - 60_000L))
        assertTrue(PairingCode.isExpired(createdAt, createdAt - 120_001L))
    }

    @Test
    fun invalidAndAmbiguousCodesAreRejected() {
        assertFalse(PairingCode.isValid("ABCDEFG"))
        assertFalse(PairingCode.isValid("ABCDEFGH1"))
        assertFalse(PairingCode.isValid("ABCD0FGH"))
        assertFalse(PairingCode.isValid("ABCDLFGH"))
        assertFalse(PairingCode.isValid("ABCDOFGH"))
    }
}
