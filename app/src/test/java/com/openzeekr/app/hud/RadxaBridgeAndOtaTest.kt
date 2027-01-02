package com.openzeekr.app.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RadxaBridgeAndOtaTest {

    @Test
    fun parseStatusJsonExtractsMetricsAndTemp() {
        val raw = """
            {
              "ok": true,
              "version": "3.0.0",
              "git_sha": "abc1234",
              "binary_sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "uptime_sec": 742,
              "cpu_temp_c": 49.5,
              "bt_connected": true,
              "stream_active": true,
              "mode": "h264",
              "bitrate_kbps": 350,
              "fps": 14.5,
              "kbps": 318,
              "drops": 1,
              "jpeg_quality": 0,
              "last_ota_status": "ok:01234567"
            }
        """.trimIndent()
        val st = RadxaBridgeClient.parseStatusJson(raw)
        assertEquals("3.0.0", st.version)
        assertEquals("abc1234", st.gitSha)
        assertEquals("01234567", st.shortBinarySha)
        assertEquals(742L, st.uptimeSec)
        assertEquals(49.5, st.cpuTempC!!, 0.01)
        assertTrue(st.btConnected)
        assertEquals("h264", st.mode)
        assertEquals(14.5, st.fps, 0.01)
        assertEquals(318, st.kbps)
        assertEquals("ok:01234567", st.lastOtaStatus)
    }

    @Test
    fun parseSha256SidecarHandlesSha256sumFormat() {
        val hex = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(hex, RadxaOtaManager.parseSha256Sidecar("$hex  radxa-bt-hud-arm64\n"))
        assertEquals(hex, RadxaOtaManager.parseSha256Sidecar(hex.uppercase()))
        assertNull(RadxaOtaManager.parseSha256Sidecar("not-a-sha"))
    }

    @Test
    fun validateAarch64ElfHeaderChecksClassEndianAndMachine() {
        val valid = ByteArray(20).apply {
            this[0] = 0x7F; this[1] = 'E'.code.toByte(); this[2] = 'L'.code.toByte(); this[3] = 'F'.code.toByte()
            this[4] = 2 // 64-bit
            this[5] = 1 // little-endian
            this[18] = (183 and 0xFF).toByte()
            this[19] = 0
        }
        assertTrue(RadxaOtaManager.validateAarch64ElfHeader(valid))

        val x86 = valid.copyOf().apply { this[18] = 62 }
        assertFalse(RadxaOtaManager.validateAarch64ElfHeader(x86))
        assertFalse(RadxaOtaManager.validateAarch64ElfHeader("#!/bin/sh\n".toByteArray()))
    }

    @Test
    fun computeSha256MatchesKnownDigest() {
        val tmp = File.createTempFile("radxa-sha-test", ".bin")
        try {
            tmp.writeBytes("abc".toByteArray(Charsets.UTF_8))
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                RadxaOtaManager.computeSha256(tmp),
            )
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun savedLogsSnapshotRoundTripsCleanly() {
        val tmp = File.createTempFile("radxa-logs-snap", ".json")
        try {
            val st = RadxaBridgeClient.RadxaStatus(
                version = "3.0.0",
                gitSha = "563add5",
                binarySha256 = "a".repeat(64),
                uptimeSec = 321L,
                cpuTempC = 51.2,
                btConnected = true,
                streamActive = true,
                mode = "jpeg",
                bitrateKbps = 450,
                fps = 4.2,
                kbps = 390,
                drops = 0,
                jpegQuality = 72,
                lastOtaStatus = "ok:aaaa",
                usbState = "configured",
            )
            val snap = RadxaBridgeClient.SavedRadxaLogs(
                capturedAtMs = 1_766_600_000_000L,
                status = st,
                rawLogs = "12:00:01 radxa-bt-hud v3.0.0 starting\n12:00:02 BT connected\n",
            )
            RadxaBridgeClient.saveLogsSnapshotToFile(tmp, snap)
            val loaded = RadxaBridgeClient.loadLogsSnapshotFromFile(tmp)!!
            assertEquals(snap.capturedAtMs, loaded.capturedAtMs)
            assertEquals("3.0.0", loaded.status.version)
            assertEquals(51.2, loaded.status.cpuTempC!!, 0.01)
            assertEquals("configured", loaded.status.usbState)
            assertEquals(2, loaded.lineCount)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun isNonRadxaDefaultRoute_skipsHomeWifiAndAllowsRadxaSubnetAndCustomUrls() {
        assertTrue(RadxaBridgeClient.isNonRadxaDefaultRoute(RadxaBridgeClient.DEFAULT_BASE_URL, "wifi:192.168.101.106"))
        assertTrue(RadxaBridgeClient.isNonRadxaDefaultRoute(RadxaBridgeClient.DEFAULT_BASE_URL, "default(no-wifi-ip)"))
        assertFalse(RadxaBridgeClient.isNonRadxaDefaultRoute(RadxaBridgeClient.DEFAULT_BASE_URL, "wifi-net:10.0.0.42"))
        assertFalse(RadxaBridgeClient.isNonRadxaDefaultRoute(RadxaBridgeClient.DEFAULT_BASE_URL, "iface:10.0.0.42"))
        assertFalse(RadxaBridgeClient.isNonRadxaDefaultRoute("http://127.0.0.1:8765", "wifi:192.168.101.106"))
    }

    @Test
    fun parseBtRepairAndExecResponsesExtractFieldsCleanly() {
        val bt = RadxaBridgeClient.parseBtRepairResponseJson(
            """{"ok":true,"status":"bt_repaired","controller_mac":"AA:BB:CC:DD:EE:FF","target_mac":"2C:F8:EC:6F:10:65","paired":true,"output":"Pairing successful"}""",
        )
        assertTrue(bt.ok)
        assertTrue(bt.paired)
        assertEquals("AA:BB:CC:DD:EE:FF", bt.controllerMac)
        assertEquals("2C:F8:EC:6F:10:65", bt.targetMac)
        assertEquals("Pairing successful", bt.output)

        val ex = RadxaBridgeClient.parseExecResponseJson(
            """{"ok":true,"exit_code":0,"timed_out":false,"output":"Device 2C:F8:EC:6F:10:65 ZEEKR"}""",
        )
        assertTrue(ex.ok)
        assertEquals(0, ex.exitCode)
        assertFalse(ex.timedOut)
        assertEquals("Device 2C:F8:EC:6F:10:65 ZEEKR", ex.output)
    }
}
