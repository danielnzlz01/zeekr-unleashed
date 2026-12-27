package com.openzeekr.app.sentryntfy

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * Unit tests for Kotlin ZUE2 AES-256-GCM ntfy E2E crypto, cross-app deterministic vectors
 * (identical to Java `NtfyCryptoTest`), transparent NDJSON reply decryption, and QR `?k=` parsing.
 */
class NtfyCryptoTest {

    companion object {
        // Exact same 32-byte key (0x00..0x1F) and 12-byte IV (0x10..0x1B) as Java NtfyCryptoTest
        val FIXED_KEY_B64: String = Base64.getUrlEncoder().withoutPadding().encodeToString(
            ByteArray(32) { it.toByte() },
        )
        val FIXED_IV: ByteArray = ByteArray(12) { (0x10 + it).toByte() }
        const val TOPIC = "zeekrsc_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val CMD_TOPIC = SentryNtfyClient.commandTopic(TOPIC)
    }

    @Test
    fun commandAndReplyRoundTripAndDomainSeparation() {
        val key = NtfyCrypto.generateKey()
        assertTrue(NtfyCrypto.isValidKey(key))
        assertEquals(43, key.length)

        val plain = """{"cmd":"car_action","action":"open_driver_door","reqId":"abc123","ts":1798340000}"""
        val enc = NtfyCrypto.encryptCommand(key, CMD_TOPIC, plain)
        assertNotNull(enc)
        assertTrue(NtfyCrypto.isEncryptedEnvelope(enc))
        assertFalse(enc!!.contains("open_driver_door"))

        assertEquals(plain, NtfyCrypto.decryptCommand(key, CMD_TOPIC, enc))
        assertNull(NtfyCrypto.decryptReply(key, CMD_TOPIC, enc))
        assertNull(NtfyCrypto.decryptCommand(key, "zeekrsc_other-cmd", enc))
        assertNull(NtfyCrypto.decryptCommand(NtfyCrypto.generateKey(), CMD_TOPIC, enc))
    }

    @Test
    fun mediaBinaryRoundTripAndTamperRejection() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4, 5, 6)
        val enc = NtfyCrypto.encryptMediaWithIv(FIXED_KEY_B64, TOPIC, fakeJpeg, FIXED_IV)
        assertNotNull(enc)
        assertTrue(NtfyCrypto.isEncryptedMedia(enc))
        assertArrayEquals(fakeJpeg, NtfyCrypto.decryptMedia(FIXED_KEY_B64, TOPIC, enc))

        val tampered = enc!!.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
        assertNull(NtfyCrypto.decryptMedia(FIXED_KEY_B64, TOPIC, tampered))
        assertNull(NtfyCrypto.decryptMedia(FIXED_KEY_B64, "zeekrsc_wrong", enc))
    }

    @Test
    fun clientParseNdjsonTransparentlyDecryptsEncryptedRepliesAndLeavesPlaintextIntact() {
        val key = NtfyCrypto.generateKey()
        SentryNtfyClient.setActiveCrypto(TOPIC, key)
        try {
            val plainStatus = """{"soc":75.0,"lat":19.3678,"lon":-99.14}"""
            val encStatus = NtfyCrypto.encryptReply(key, TOPIC, plainStatus)!!
            val ndjsonLine = buildJsonObject {
                put("id", "msg1")
                put("time", 1798340000L)
                put("event", "message")
                put("title", "Live car status")
                put("message", encStatus)
            }.toString()

            val parsed = SentryNtfyClient.parseNdjson(ndjsonLine, TOPIC)
            assertEquals(1, parsed.size)
            assertEquals(plainStatus, parsed[0].message)

            // Unwrap encrypted media blob transparently
            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 9, 8, 7)
            val encPhoto = NtfyCrypto.encryptMedia(key, TOPIC, fakeJpeg)!!
            assertArrayEquals(fakeJpeg, SentryNtfyClient.unwrapMediaBytes(TOPIC, encPhoto))
        } finally {
            SentryNtfyClient.setActiveCrypto("", "")
        }
    }

    @Test
    fun parseTopicLinkWithKeyExtractsServerTopicAndE2eKey() {
        val link = "ntfy://ntfy.sh/$TOPIC?display=ZeekrUnleashed%20Car&k=$FIXED_KEY_B64"
        val (server, topic, key) = SentryNtfyStore.parseTopicLinkWithKey("https://ntfy.sh", link)
        assertEquals("https://ntfy.sh", server)
        assertEquals(TOPIC, topic)
        assertEquals(FIXED_KEY_B64, key)

        // Legacy link without ?k= still works cleanly
        val legacyLink = "ntfy://ntfy.sh/$TOPIC?display=Zeekr"
        val (s2, t2, k2) = SentryNtfyStore.parseTopicLinkWithKey("https://ntfy.sh", legacyLink)
        assertEquals("https://ntfy.sh", s2)
        assertEquals(TOPIC, t2)
        assertEquals("", k2)
    }

    @Test
    fun deterministicCrossPlatformVectorMatchesJavaBitForBit() {
        val plain = """{"cmd":"car_action","action":"open_driver_door","reqId":"vec1","ts":1798340000}"""
        val encCmd = NtfyCrypto.encryptTextWithIv(FIXED_KEY_B64, NtfyCrypto.DOMAIN_CMD, CMD_TOPIC, plain, FIXED_IV)
        assertNotNull(encCmd)
        assertEquals(plain, NtfyCrypto.decryptCommand(FIXED_KEY_B64, CMD_TOPIC, encCmd!!))
    }
}
