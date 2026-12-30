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
        val mx = SimStoreRepository.validateJumpUrl("https://tms-latam.cu-sc.com:18100/zeekr-online-store-h5/#/home?auth=abc")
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
    fun parseUnicomSessionDecryptsOpenSslSm4EcbAuthFragment() {
        // Real OpenSSL sm4-ecb vector for:
        // "token=tok123&shopNo=S01&iccid=89520001234567890&callbackUrl=https%3A%2F%2Fzeekr"
        val authHex =
            "29649a4d4589ac423f25aeb2080f66f5e5365042b05dc9f630930405cde7a74a" +
                "89fd6744201fc86c5c6afb0e40d0e019ab4361920444294128c91a537698dec5" +
                "4cdad669619b7ea4615ed7726f38fc54"
        val url = "https://tms-latam.cu-sc.com:18100/zeekr-online-store-h5/#/home?auth=$authHex"
        val session = SimStoreRepository.parseUnicomSession(url)
        assertNotNull(session)
        assertEquals("tok123", session?.token)
        assertEquals("S01", session?.shopNo)
        assertEquals("89520001234567890", session?.iccid)
        assertEquals("https://tms-latam.cu-sc.com:18100/zeekr-online-store-h5/api/", session?.apiBaseUrl)
        assertFalse(session?.isPreRedirect ?: true)

        // Rejects non-Unicom hosts even with valid auth ciphertext.
        assertNull(SimStoreRepository.parseUnicomSession("https://evil.example.com/zeekr-online-store-h5/#/home?auth=$authHex"))
    }

    @Test
    fun parseUnicomSessionSupportsPreRedirectPlaintextQuery() {
        val url = "https://tms-latam.cu-sc.com:18100/oversea-online-store-h5/index" +
            "?callbackUrl=https%3A%2F%2Fzeekr&iccid=89520001234567890&lang=en&shopNo=S01&token=plainTok99"
        val session = SimStoreRepository.parseUnicomSession(url)
        assertNotNull(session)
        assertEquals("plainTok99", session?.token)
        assertEquals("89520001234567890", session?.iccid)
        assertEquals("S01", session?.shopNo)
        assertEquals("https://tms-latam.cu-sc.com:18100/zeekr-online-store-h5/api/", session?.apiBaseUrl)
        assertTrue(session?.isPreRedirect ?: false)
    }

    @Test
    fun adaptiveMbGbFormatterSwitchesAt1GbBoundary() {
        assertEquals("0 MB", SimStoreRepository.formatDataAmountMb(0.0))
        assertEquals("289.7 MB", SimStoreRepository.formatDataAmountMb(289.69))
        assertEquals("307.2 MB", SimStoreRepository.formatDataAmountMb(0.3 * 1024.0))
        assertEquals("1023.9 MB", SimStoreRepository.formatDataAmountMb(1023.9))
        assertEquals("1 GB", SimStoreRepository.formatDataAmountMb(1024.0))
        assertEquals("2.72 GB", SimStoreRepository.formatDataAmountMb(2.72 * 1024.0))
        assertEquals("3 GB", SimStoreRepository.formatDataAmountMb(3.0 * 1024.0))
    }

    @Test
    fun parseUnicomPlansAndBuildCombinedBalance() {
        val effJson = Json.parseToJsonElement(
            """{
                "list": [
                    {
                        "goodsName": "Monthly Free Package-3GB",
                        "progressBarType": 0,
                        "periodDataUsed": "2.72GB",
                        "periodDataRemain": "289.69MB",
                        "periodTotalData": "3GB",
                        "inactiveTime": "2029-05-01 23:59:59",
                        "remainPeriod": 28
                    },
                    {
                        "goodsName": "Car Monthly Add-on Service Package",
                        "progressBarType": 0,
                        "periodDataUsed": "512MB",
                        "periodDataRemain": "9.5GB",
                        "periodTotalData": "10GB",
                        "inactiveTime": "2027-01-31 23:59:59",
                        "remainPeriod": 1
                    }
                ]
            }""",
        )
        val pendJson = Json.parseToJsonElement(
            """{
                "list": [
                    {
                        "goodsName": "Car Yearly Service Package",
                        "progressBarType": 0,
                        "activeTime": "2027-02-01 00:00:00",
                        "inactiveTime": "2028-02-01 23:59:59"
                    }
                ]
            }""",
        )
        val effective = SimStoreRepository.parseUnicomPlanList(effJson, pending = false)
        val pending = SimStoreRepository.parseUnicomPlanList(pendJson, pending = true)
        val balance = SimStoreRepository.buildBalance(currActive = emptyList(), effective = effective, pending = pending)

        assertFalse(balance.unlimited)
        assertEquals(2, balance.activePlans.size)
        assertEquals(1, balance.pendingPlans.size)
        assertEquals(289.69 + 9.5 * 1024.0, requireNotNull(balance.remainMb), 0.05)
        assertEquals(2.72 * 1024.0 + 512.0, requireNotNull(balance.usedMb), 0.05)
        assertEquals(13.0 * 1024.0, requireNotNull(balance.totalMb), 0.05)
        assertEquals("2027-01-31", balance.expiresOn)
        assertEquals("2027-02-01", balance.pendingPlans.first().activatesOn)
        assertTrue(balance.pendingPlans.first().pending)
    }

    @Test
    fun parseUnlimitedLongTermPlan() {
        val json = Json.parseToJsonElement(
            """{"list":[{"goodsName":"Unlimited Data","progressBarType":1,"inactiveTime":"9999-12-31 23:59:59"}]}""",
        )
        val plans = SimStoreRepository.parseUnicomPlanList(json, pending = false)
        val balance = SimStoreRepository.buildBalance(plans, plans, emptyList())
        assertTrue(balance.unlimited)
        assertTrue(balance.activePlans.first().longTerm)
        assertNull(balance.activePlans.first().expiresOn)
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
