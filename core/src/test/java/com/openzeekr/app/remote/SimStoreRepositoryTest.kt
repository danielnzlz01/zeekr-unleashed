package com.openzeekr.app.remote

import com.openzeekr.app.net.HttpLog
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimStoreRepositoryTest {
    @Test
    fun rechargeIsGatedStrictlyToLaMexico() {
        assertTrue(SimStoreRepository.isRechargeSupported("LA", "MX"))
        assertTrue(SimStoreRepository.isRechargeSupported("la", " mx "))
        assertFalse(SimStoreRepository.isRechargeSupported("LA", "BR"))
        assertFalse(SimStoreRepository.isRechargeSupported("EU", "SE"))
        assertFalse(SimStoreRepository.isRechargeSupported("EU", "MX"))
        assertFalse(SimStoreRepository.isRechargeSupported("SEA", "SG"))
        assertFalse(SimStoreRepository.isRechargeSupported("ME", "AE"))
        assertFalse(SimStoreRepository.isRechargeSupported("", ""))
    }

    @Test
    fun validateJumpUrlAllowsHttpsWithCustomPortsAndRejectsUnsafeSchemes() {
        val mx = SimStoreRepository.validateJumpUrl("https://tms-latam.cu-sc.com:18100/home?iccid=123&token=abc")
        assertNotNull(mx)
        assertEquals("tms-latam.cu-sc.com", mx?.host)
        assertEquals(18100, mx?.port)

        val sg = SimStoreRepository.validateJumpUrl("https://rf-mall-h5.sf-universe.com/?token=abc")
        assertNotNull(sg)
        assertEquals("rf-mall-h5.sf-universe.com", sg?.host)
        assertEquals(443, sg?.port)

        assertNull(SimStoreRepository.validateJumpUrl("http://tms-latam.cu-sc.com:18100/"))
        assertNull(SimStoreRepository.validateJumpUrl("javascript:alert(1)"))
        assertNull(SimStoreRepository.validateJumpUrl("https://user:pass@tms-latam.cu-sc.com:18100/"))
        assertNull(SimStoreRepository.validateJumpUrl("   "))
    }

    @Test
    fun extractJumpUrlHandlesObjectKeysAndDirectString() {
        val obj = Json.parseToJsonElement("""{"jumpUrl":"https://tms-latam.cu-sc.com:18100/?token=t"}""")
        assertEquals("https://tms-latam.cu-sc.com:18100/?token=t", SimStoreRepository.extractJumpUrl(obj))

        val alt = Json.parseToJsonElement("""{"h5Url":"https://tms-latam.cu-sc.com:18100/h5"}""")
        assertEquals("https://tms-latam.cu-sc.com:18100/h5", SimStoreRepository.extractJumpUrl(alt))

        val bare = Json.parseToJsonElement(""""https://tms-latam.cu-sc.com:18100/direct"""")
        assertEquals("https://tms-latam.cu-sc.com:18100/direct", SimStoreRepository.extractJumpUrl(bare))

        assertNull(SimStoreRepository.extractJumpUrl(Json.parseToJsonElement("""{"other":"x"}""")))
        assertNull(SimStoreRepository.extractJumpUrl(null))
    }

    @Test
    fun httpLogScrubsIccidAndJumpUrl() {
        val raw = """{"jumpUrl":"https://tms-latam.cu-sc.com:18100/?iccid=895200012345&token=secret123"}"""
        val scrubbed = HttpLog.scrub(raw)
        assertFalse(scrubbed.contains("895200012345"))
        assertFalse(scrubbed.contains("secret123"))
        assertTrue(scrubbed.contains("\"jumpUrl\":\"***\""))

        val query = "GET /test?iccid=895200012345&token=secret123 HTTP/1.1"
        val scrubbedQuery = HttpLog.scrub(query)
        assertFalse(scrubbedQuery.contains("895200012345"))
        assertFalse(scrubbedQuery.contains("secret123"))
    }
}
