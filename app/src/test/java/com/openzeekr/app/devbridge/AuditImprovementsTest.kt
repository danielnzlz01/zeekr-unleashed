package com.openzeekr.app.devbridge

import com.openzeekr.app.backup.BackupSerializer
import com.openzeekr.app.carbridge.CarBtBridgeClient
import com.openzeekr.app.ui.ParkingSpotMemoStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditImprovementsTest {

    private val strictJson = Json { isLenient = false; ignoreUnknownKeys = true }

    @Test
    fun finiteDoubleOrNullProducesStrictRfc8259Json() {
        val obj = buildJsonObject {
            put("ok", DevBridgeManager.finiteDoubleOrNull(19.4326))
            put("nan", DevBridgeManager.finiteDoubleOrNull(Double.NaN))
            put("posInf", DevBridgeManager.finiteDoubleOrNull(Double.POSITIVE_INFINITY))
            put("negInf", DevBridgeManager.finiteDoubleOrNull(Double.NEGATIVE_INFINITY))
            put("nil", DevBridgeManager.finiteDoubleOrNull(null))
        }
        val raw = strictJson.encodeToString(JsonObject.serializer(), obj)
        assertFalse(raw.contains("NaN"))
        assertFalse(raw.contains("Infinity"))
        val parsed = strictJson.parseToJsonElement(raw).jsonObject
        assertEquals(19.4326, (parsed["ok"] as JsonPrimitive).doubleOrNull!!, 1e-6)
        assertTrue(parsed["nan"] is JsonNull)
        assertTrue(parsed["posInf"] is JsonNull)
        assertTrue(parsed["negInf"] is JsonNull)
        assertTrue(parsed["nil"] is JsonNull)
    }

    @Test
    fun backupSerializerPreservesNewUiPrefsAndCarLogFilesAndRejectsUnknownFiles() {
        val encoded = BackupSerializer.encodePayload(
            prefMaps = mapOf(
                "openzeekr_app_language.prefs" to mapOf("lang" to "en"),
                "openzeekr_ui_collapse_v1" to mapOf("settings_dev_bridge" to true),
                "oz_car_map_style_v1" to mapOf("style" to "dark"),
                "oz_frequent_place_hidden_v1" to mapOf("hidden_json" to "[]"),
                "evil_creds_prefs" to mapOf("password" to "nope"),
            ),
            ntfySection = null,
            exportedAtMs = 1_765_000_000_000L,
            dataFiles = mapOf(
                "oz_trips_v2.json" to """[{"id":1,"distKm":12.5}]""",
                "oz_charges_v2.json" to """[{"id":2,"startSoc":20,"endSoc":80}]""",
                "../evil.json" to "bad",
            ),
        )
        val decoded = BackupSerializer.decodePayload(encoded)
        assertNotNull(decoded)
        decoded!!
        assertEquals("en", decoded.prefs["openzeekr_app_language.prefs"]?.get("lang"))
        assertEquals(true, decoded.prefs["openzeekr_ui_collapse_v1"]?.get("settings_dev_bridge"))
        assertEquals("dark", decoded.prefs["oz_car_map_style_v1"]?.get("style"))
        assertEquals("[]", decoded.prefs["oz_frequent_place_hidden_v1"]?.get("hidden_json"))
        assertFalse(decoded.prefs.containsKey("evil_creds_prefs"))

        assertEquals("""[{"id":1,"distKm":12.5}]""", decoded.files["oz_trips_v2.json"])
        assertEquals("""[{"id":2,"startSoc":20,"endSoc":80}]""", decoded.files["oz_charges_v2.json"])
        assertFalse(decoded.files.containsKey("../evil.json"))
    }

    @Test
    fun backupSerializerPreservesMigrationStoresAndJarvisKey() {
        val encoded = BackupSerializer.encodePayload(
            prefMaps = mapOf(
                "voice_assistant_prefs" to mapOf(
                    "gemini_api_key" to "AIza-test-key",
                    "gemini_model" to "gemini-3.5-flash-lite",
                ),
                "openzeekr_widget_confirm.prefs" to mapOf("pocket_guard" to true),
                "climate_prefs" to mapOf("target_temp_c" to 21.5f),
                "aa_device_selection" to mapOf("selected_mac" to "11:22:33:44:55:66"),
                "known_bt_devices" to mapOf("devices" to setOf("Zeekr 7X")),
                "outside_temp_service" to mapOf("enabled" to true),
                "openzeekr_sentry_events.prefs" to mapOf("events_json_v2" to "[]"),
                "openzeekr_sentry_gallery_export.prefs" to mapOf("exported_keys" to setOf("k1")),
                "oz_parking_spot_memo_v1" to mapOf("note" to "Level B2"),
                "oz_live_drive_trail" to mapOf("points_json" to "[]"),
                "openzeekr_secure_config" to mapOf("password" to "never-export-here"),
            ),
            ntfySection = null,
            exportedAtMs = 1_766_800_000_000L,
            devBridgeSection = buildJsonObject {
                put("githubToken", JsonPrimitive("github_pat_test_123"))
                put("targetRepo", JsonPrimitive("danielnzlz01/zeekr-debug-logs"))
            },
        )
        val decoded = BackupSerializer.decodePayload(encoded)
        assertNotNull(decoded)
        decoded!!
        assertEquals("AIza-test-key", decoded.prefs["voice_assistant_prefs"]?.get("gemini_api_key"))
        assertEquals("gemini-3.5-flash-lite", decoded.prefs["voice_assistant_prefs"]?.get("gemini_model"))
        assertEquals(true, decoded.prefs["openzeekr_widget_confirm.prefs"]?.get("pocket_guard"))
        assertEquals(21.5f, decoded.prefs["climate_prefs"]?.get("target_temp_c"))
        assertEquals("11:22:33:44:55:66", decoded.prefs["aa_device_selection"]?.get("selected_mac"))
        assertEquals(setOf("Zeekr 7X"), decoded.prefs["known_bt_devices"]?.get("devices"))
        assertEquals(true, decoded.prefs["outside_temp_service"]?.get("enabled"))
        assertEquals("[]", decoded.prefs["openzeekr_sentry_events.prefs"]?.get("events_json_v2"))
        assertEquals(setOf("k1"), decoded.prefs["openzeekr_sentry_gallery_export.prefs"]?.get("exported_keys"))
        assertEquals("Level B2", decoded.prefs["oz_parking_spot_memo_v1"]?.get("note"))
        assertEquals("[]", decoded.prefs["oz_live_drive_trail"]?.get("points_json"))
        assertFalse(decoded.prefs.containsKey("openzeekr_secure_config"))
        assertEquals("github_pat_test_123", (decoded.devBridge?.get("githubToken") as? JsonPrimitive)?.content)
        assertEquals("danielnzlz01/zeekr-debug-logs", (decoded.devBridge?.get("targetRepo") as? JsonPrimitive)?.content)
    }

    @Test
    fun backupSerializerRoundTripsTrustedAreasUserPrefsAndNeverLeaksSecrets() {
        val original = com.openzeekr.app.config.SecretsConfig(
            email = "owner@example.com",
            password = "SUPER_SECRET_PASSWORD",
            accessToken = "BEARER_SECRET_TOKEN",
            azureToken = "AZURE_SECRET_TOKEN",
            xchangerToken = "XCHANGER_SECRET_TOKEN",
            hmacSecretKey = "HMAC_SECRET_KEY",
            vin = "L6T79Z7Z1SECRET01",
            sentryExclusionZones = listOf(
                com.openzeekr.app.config.GeoZone("Home", 19.3682, -99.1401, 150.0),
                com.openzeekr.app.config.GeoZone("Office", 19.4326, -99.1332, 200.0),
            ),
            proximityExclusionZones = listOf(
                com.openzeekr.app.config.GeoZone("Garage", 19.3682, -99.1401, 80.0),
            ),
            theme = "studio_dark",
            pressureUnit = "psi",
            tempUnit = "c",
            distanceUnit = "km",
            carNickname = "Black 7X",
            chargeLimitPct = 90,
            autoSentryOnLock = true,
            presenceOffloadEnabled = false,
            proximitySensitivity = "veryclose",
            lockSensitivity = "far",
            calibNearRssi = -58,
            calibFarRssi = -82,
            calibInsideRssi = -49,
            forceUnlockKeyCombo = true,
            devMode = true,
        )

        val userPrefsJson = BackupSerializer.encodeUserPrefs(original)
        val encoded = BackupSerializer.encodePayload(
            prefMaps = emptyMap(),
            ntfySection = null,
            exportedAtMs = 1_798_345_000_000L,
            userPrefsSection = userPrefsJson,
            appLanguage = "en",
        )

        // Security boundary: NO secrets/tokens/VIN may ever appear in the backup JSON
        assertFalse(encoded.contains("SUPER_SECRET_PASSWORD"))
        assertFalse(encoded.contains("BEARER_SECRET_TOKEN"))
        assertFalse(encoded.contains("AZURE_SECRET_TOKEN"))
        assertFalse(encoded.contains("XCHANGER_SECRET_TOKEN"))
        assertFalse(encoded.contains("HMAC_SECRET_KEY"))
        assertFalse(encoded.contains("L6T79Z7Z1SECRET01"))
        assertFalse(encoded.contains("owner@example.com"))

        val decoded = BackupSerializer.decodePayload(encoded)
        assertNotNull(decoded)
        decoded!!
        assertNotNull(decoded.userPrefs)
        assertEquals("en", decoded.appLanguage)

        val fresh = com.openzeekr.app.config.SecretsConfig(
            email = "active@example.com",
            accessToken = "KEEP_EXISTING_TOKEN",
            vin = "KEEP_EXISTING_VIN",
        )
        val merged = BackupSerializer.applyUserPrefs(fresh, decoded.userPrefs!!)
        assertEquals(original.sentryExclusionZones, merged.sentryExclusionZones)
        assertEquals(original.proximityExclusionZones, merged.proximityExclusionZones)
        assertEquals("studio_dark", merged.theme)
        assertEquals("psi", merged.pressureUnit)
        assertEquals("c", merged.tempUnit)
        assertEquals("km", merged.distanceUnit)
        assertEquals("Black 7X", merged.carNickname)
        assertEquals(90, merged.chargeLimitPct)
        assertTrue(merged.autoSentryOnLock)
        assertFalse(merged.presenceOffloadEnabled)
        assertEquals("veryclose", merged.proximitySensitivity)
        assertEquals("far", merged.lockSensitivity)
        assertEquals(-58, merged.calibNearRssi)
        assertEquals(-82, merged.calibFarRssi)
        assertEquals(-49, merged.calibInsideRssi)
        assertTrue(merged.forceUnlockKeyCombo)
        assertTrue(merged.devMode)
        // Existing live credentials must remain intact
        assertEquals("active@example.com", merged.email)
        assertEquals("KEEP_EXISTING_TOKEN", merged.accessToken)
        assertEquals("KEEP_EXISTING_VIN", merged.vin)
    }

    @Test
    fun backupSerializerResolvesAppLanguageFromTopLevelAndLegacyPrefs() {
        val withTopLevel = BackupSerializer.decodePayload(
            BackupSerializer.encodePayload(
                prefMaps = mapOf("openzeekr_app_language.prefs" to mapOf("lang_tag" to "es")),
                ntfySection = null,
                appLanguage = "en-US",
            ),
        )!!
        assertEquals("en", BackupSerializer.resolveRestoredLanguageTag(withTopLevel))

        val legacyOnly = BackupSerializer.decodePayload(
            BackupSerializer.encodePayload(
                prefMaps = mapOf("openzeekr_app_language.prefs" to mapOf("lang_tag" to "en")),
                ntfySection = null,
                appLanguage = null,
            ),
        )!!
        assertEquals("en", BackupSerializer.resolveRestoredLanguageTag(legacyOnly))

        val systemDefault = BackupSerializer.decodePayload(
            BackupSerializer.encodePayload(
                prefMaps = emptyMap(),
                ntfySection = null,
                appLanguage = "",
            ),
        )!!
        assertEquals("", BackupSerializer.resolveRestoredLanguageTag(systemDefault))

        val absent = BackupSerializer.decodePayload(
            BackupSerializer.encodePayload(
                prefMaps = emptyMap(),
                ntfySection = null,
                appLanguage = null,
            ),
        )!!
        assertNull(BackupSerializer.resolveRestoredLanguageTag(absent))
    }

    @Test
    fun carNotifierUsesMidnightElectricTealAccentColor() {
        assertEquals(0xFF0B6E7F.toInt(), com.openzeekr.app.util.CarNotifier.NOTIF_ACCENT_COLOR)
    }


    @Test
    fun parseParkPhotoReplyValidatesImageMagicHeader() {
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        val htmlBytes = "<html>error</html>".toByteArray()

        assertTrue(ParkingSpotMemoStore.isValidImageMagic(jpegBytes))
        assertTrue(ParkingSpotMemoStore.isValidImageMagic(pngBytes))
        assertFalse(ParkingSpotMemoStore.isValidImageMagic(htmlBytes))

        val okJpeg = CarBtBridgeClient.parseParkPhotoReply(
            CarBtBridgeClient.BtReply(
                ok = true,
                reqId = "t1",
                tags = "park_photo,ok",
                title = "",
                message = """{"tsSec":1765000000,"cached":true}""",
                cfgVersion = null,
                binary = jpegBytes,
            ),
        )
        assertNotNull(okJpeg)
        assertEquals(1765000000L, okJpeg!!.capturedAtSec)
        assertTrue(okJpeg.cached)

        val badHtml = CarBtBridgeClient.parseParkPhotoReply(
            CarBtBridgeClient.BtReply(
                ok = true,
                reqId = "t2",
                tags = "park_photo,ok",
                title = "",
                message = """{"tsSec":1765000000}""",
                cfgVersion = null,
                binary = htmlBytes,
            ),
        )
        assertNull(badHtml)
    }

    @Test
    fun selfTestCjkLineCounterDetectsResidualChineseOnly() {
        val clean = "Session: configured 1m ago\nCamera: surround streaming\nSentry: OFF"
        val (cleanCount, cleanSample) = DevBridgeSelfTest.countCjkLines(clean)
        assertEquals(0, cleanCount)
        assertNull(cleanSample)

        val dirty = "OK line\n12-20 15:11 停滞监控: paused\nAnother OK line"
        val (dirtyCount, dirtySample) = DevBridgeSelfTest.countCjkLines(dirty)
        assertEquals(1, dirtyCount)
        assertTrue(dirtySample!!.contains("停滞监控"))
    }

    @Test
    fun uiTokenFormatHumanizesWireTokensAndCarLogsTransports() {
        assertEquals("Precondition Check Failed", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("PRECONDITION_CHECK_FAILED"))
        assertEquals("Error Bind", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("error_bind"))
        assertEquals("Engine Standby", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("ENGINE-STANDBY"))
        assertEquals("—", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("5"))
        assertEquals("—", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("#570491145"))
        assertEquals("—", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("0x22010109"))
        assertEquals("—", com.openzeekr.app.ui.UiTokenFormat.humanizeToken("   "))

        assertEquals("Park snap", com.openzeekr.app.ui.UiTokenFormat.formatCarLogsTransportPure("park_snap"))
        assertEquals("BT", com.openzeekr.app.ui.UiTokenFormat.formatCarLogsTransportPure("bt"))
        assertEquals("ntfy", com.openzeekr.app.ui.UiTokenFormat.formatCarLogsTransportPure("ntfy"))
        assertEquals("Cloud", com.openzeekr.app.ui.UiTokenFormat.formatCarLogsTransportPure("cloud"))
        assertEquals("BT", com.openzeekr.app.ui.UiTokenFormat.formatCarLogsTransportPure(""))
    }

    @Test
    fun carLogsSyncMetadataPreservesNewerTimestampOnPassiveReplay() {
        val t0954 = 1_766_310_840_000L
        val t1032 = 1_766_313_120_000L

        // Initial passive park_snap stamps the car's capture time (09:54)
        val first = com.openzeekr.app.carlogs.CarLogsStore.resolveSyncMetadata(
            prevSyncedAtMs = 0L,
            prevTransport = "",
            incomingSyncedAtMs = t0954,
            incomingTransport = "park_snap",
            preserveNewerTimestamp = true,
        )
        assertEquals(t0954 to "park_snap", first)

        // Older cached park_snap re-polled after a fresher BT sync does NOT overwrite newer timestamp/transport
        val olderReplay = com.openzeekr.app.carlogs.CarLogsStore.resolveSyncMetadata(
            prevSyncedAtMs = t1032,
            prevTransport = "bt",
            incomingSyncedAtMs = t0954,
            incomingTransport = "park_snap",
            preserveNewerTimestamp = true,
        )
        assertEquals(t1032 to "bt", olderReplay)

        // Newer passive park_snap updates timestamp & transport
        val newerParkSnap = com.openzeekr.app.carlogs.CarLogsStore.resolveSyncMetadata(
            prevSyncedAtMs = t0954,
            prevTransport = "bt",
            incomingSyncedAtMs = t1032,
            incomingTransport = "park_snap",
            preserveNewerTimestamp = true,
        )
        assertEquals(t1032 to "park_snap", newerParkSnap)

        // Direct live sync (preserveNewerTimestamp = false) always updates timestamp/transport
        val liveSync = com.openzeekr.app.carlogs.CarLogsStore.resolveSyncMetadata(
            prevSyncedAtMs = t1032,
            prevTransport = "park_snap",
            incomingSyncedAtMs = t1032 + 60_000L,
            incomingTransport = "bt",
            preserveNewerTimestamp = false,
        )
        assertEquals((t1032 + 60_000L) to "bt", liveSync)
    }
}

