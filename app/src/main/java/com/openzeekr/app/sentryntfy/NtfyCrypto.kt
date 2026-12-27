package com.openzeekr.app.sentryntfy

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end authenticated encryption (AES-256-GCM) for the ZeekrUnleashed <-> ZeekrUnleashed Car
 * ntfy bridge (protocol `ZUE2`).
 *
 * Matches Java `com.kooo.evcam.alarm.ntfy.NtfyCrypto` byte-for-byte:
 * - Master pairing key: 32 random bytes encoded as 43-char URL-safe Base64 without padding.
 * - Domain-separated 256-bit subkeys via `HMAC-SHA256(masterKey, domain)` for
 *   `"zue2:cmd"`, `"zue2:reply"`, and `"zue2:media"`.
 * - Text envelopes: `{"zue":2,"iv":"<b64url 12B>","ct":"<b64url ct+16B tag>"}` with
 *   AAD `"<domain>|<topic>"`.
 * - Binary media (Sentry JPEG / USB photo / WAV): `"ZUE2" (4B) || iv (12B) || ct+16B tag`
 *   with AAD `"zue2:media|<topic>"`.
 */
object NtfyCrypto {

    const val KEY_BYTES = 32
    const val IV_BYTES = 12
    const val GCM_TAG_BITS = 128
    const val GCM_TAG_BYTES = 16

    const val DOMAIN_CMD = "zue2:cmd"
    const val DOMAIN_REPLY = "zue2:reply"
    const val DOMAIN_MEDIA = "zue2:media"

    val MEDIA_MAGIC = byteArrayOf('Z'.code.toByte(), 'U'.code.toByte(), 'E'.code.toByte(), '2'.code.toByte())

    private val random = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    fun generateKey(): String {
        val raw = ByteArray(KEY_BYTES)
        random.nextBytes(raw)
        return b64UrlEncode(raw)
    }

    fun isValidKey(keyB64: String?): Boolean = decodeKey(keyB64) != null

    fun isEncryptedEnvelope(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        if (!t.startsWith("{") || "\"zue\"" !in t) return false
        return runCatching {
            val obj = json.parseToJsonElement(t).jsonObject
            obj["zue"]?.jsonPrimitive?.intOrNull == 2 && obj["iv"] != null && obj["ct"] != null
        }.getOrDefault(false)
    }

    fun isEncryptedMedia(bytes: ByteArray?): Boolean =
        bytes != null && bytes.size >= MEDIA_MAGIC.size + IV_BYTES + GCM_TAG_BYTES &&
            bytes[0] == MEDIA_MAGIC[0] &&
            bytes[1] == MEDIA_MAGIC[1] &&
            bytes[2] == MEDIA_MAGIC[2] &&
            bytes[3] == MEDIA_MAGIC[3]

    fun encryptCommand(keyB64: String?, cmdTopic: String, plainJson: String): String? =
        encryptText(keyB64, DOMAIN_CMD, cmdTopic, plainJson, randomIv())

    fun decryptCommand(keyB64: String?, cmdTopic: String, wireJson: String): String? =
        decryptText(keyB64, DOMAIN_CMD, cmdTopic, wireJson)

    fun encryptReply(keyB64: String?, topic: String, plainText: String): String? =
        encryptText(keyB64, DOMAIN_REPLY, topic, plainText, randomIv())

    fun decryptReply(keyB64: String?, topic: String, wireText: String): String? =
        decryptText(keyB64, DOMAIN_REPLY, topic, wireText)

    fun encryptMedia(keyB64: String?, topic: String, plainBytes: ByteArray): ByteArray? =
        encryptMediaWithIv(keyB64, topic, plainBytes, randomIv())

    fun decryptMedia(keyB64: String?, topic: String, wireBytes: ByteArray?): ByteArray? {
        if (!isEncryptedMedia(wireBytes) || wireBytes == null) return null
        val master = decodeKey(keyB64) ?: return null
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty()) return null
        return runCatching {
            val subkey = deriveSubkey(master, DOMAIN_MEDIA)
            val iv = wireBytes.copyOfRange(MEDIA_MAGIC.size, MEDIA_MAGIC.size + IV_BYTES)
            val ctOffset = MEDIA_MAGIC.size + IV_BYTES
            val ctLen = wireBytes.size - ctOffset
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(subkey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadBytes(DOMAIN_MEDIA, cleanTopic))
            cipher.doFinal(wireBytes, ctOffset, ctLen)
        }.getOrNull()
    }

    /** Deterministic helper exposed for cross-platform (Kotlin <-> Java) test vectors. */
    internal fun encryptTextWithIv(
        keyB64: String?,
        domain: String,
        topic: String,
        plainText: String,
        iv: ByteArray,
    ): String? = encryptText(keyB64, domain, topic, plainText, iv)

    /** Deterministic helper exposed for cross-platform (Kotlin <-> Java) test vectors. */
    internal fun encryptMediaWithIv(
        keyB64: String?,
        topic: String,
        plainBytes: ByteArray,
        iv: ByteArray,
    ): ByteArray? {
        val master = decodeKey(keyB64) ?: return null
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || iv.size != IV_BYTES) return null
        return runCatching {
            val subkey = deriveSubkey(master, DOMAIN_MEDIA)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(subkey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadBytes(DOMAIN_MEDIA, cleanTopic))
            val ct = cipher.doFinal(plainBytes)
            ByteArray(MEDIA_MAGIC.size + IV_BYTES + ct.size).apply {
                System.arraycopy(MEDIA_MAGIC, 0, this, 0, MEDIA_MAGIC.size)
                System.arraycopy(iv, 0, this, MEDIA_MAGIC.size, IV_BYTES)
                System.arraycopy(ct, 0, this, MEDIA_MAGIC.size + IV_BYTES, ct.size)
            }
        }.getOrNull()
    }

    private fun encryptText(
        keyB64: String?,
        domain: String,
        topic: String,
        plainText: String,
        iv: ByteArray,
    ): String? {
        val master = decodeKey(keyB64) ?: return null
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || iv.size != IV_BYTES) return null
        return runCatching {
            val subkey = deriveSubkey(master, domain)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(subkey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadBytes(domain, cleanTopic))
            val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            buildJsonObject {
                put("zue", 2)
                put("iv", b64UrlEncode(iv))
                put("ct", b64UrlEncode(ct))
            }.toString()
        }.getOrNull()
    }

    private fun decryptText(
        keyB64: String?,
        domain: String,
        topic: String,
        wireJson: String?,
    ): String? {
        val master = decodeKey(keyB64) ?: return null
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || wireJson.isNullOrBlank()) return null
        return runCatching {
            val env = json.parseToJsonElement(wireJson.trim()).jsonObject
            if (env["zue"]?.jsonPrimitive?.intOrNull != 2) return null
            val ivStr = env["iv"]?.jsonPrimitive?.contentOrNull ?: return null
            val ctStr = env["ct"]?.jsonPrimitive?.contentOrNull ?: return null
            val iv = b64UrlDecode(ivStr) ?: return null
            val ct = b64UrlDecode(ctStr) ?: return null
            if (iv.size != IV_BYTES || ct.size < GCM_TAG_BYTES) return null

            val subkey = deriveSubkey(master, domain)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(subkey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadBytes(domain, cleanTopic))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun deriveSubkey(masterKey: ByteArray, domain: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
        return mac.doFinal(domain.toByteArray(Charsets.UTF_8))
    }

    private fun aadBytes(domain: String, topic: String): ByteArray =
        "$domain|$topic".toByteArray(Charsets.UTF_8)

    private fun randomIv(): ByteArray = ByteArray(IV_BYTES).also { random.nextBytes(it) }

    private fun decodeKey(keyB64: String?): ByteArray? {
        val trimmed = keyB64?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val raw = b64UrlDecode(trimmed) ?: return null
        return raw.takeIf { it.size == KEY_BYTES }
    }

    private fun b64UrlEncode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun b64UrlDecode(s: String): ByteArray? =
        runCatching { Base64.getUrlDecoder().decode(s) }.getOrNull()
}
