package com.openzeekr.app.backup

import android.content.Context
import android.content.SharedPreferences
import com.openzeekr.app.applang.AppLanguageManager
import com.openzeekr.app.autosunshade.AutoSunshadeStore
import com.openzeekr.app.btautosentry.BtAutoSentryStore
import com.openzeekr.app.carbridge.CarBridgeStore
import com.openzeekr.app.carlogs.CarLogsStore
import com.openzeekr.app.config.ConfigStore
import com.openzeekr.app.config.GeoZone
import com.openzeekr.app.config.SecretsConfig
import com.openzeekr.app.foldable.FoldableUiStore
import com.openzeekr.app.overheat.CabinOverheatStore
import com.openzeekr.app.parkeddrain.ParkedDrainStore
import com.openzeekr.app.parkgate.ValetModeStore
import com.openzeekr.app.sentryntfy.SentryNtfyStore
import com.openzeekr.app.smartclimate.SmartClimateStore
import com.openzeekr.app.ui.UiCollapseStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

data class BackupRestoreResult(
    val ok: Boolean,
    val restoredSections: Int = 0,
    val restoredKeys: Int = 0,
    val error: String = "",
)

/**
 * R8-safe manual DOM JSON serializer/deserializer for OpenZeekr user settings, automations,
 * Trusted Areas, trackers (Parked Drain, Trips, Charging + receipts), Jarvis voice assistant
 * config (including user-supplied Gemini API key), Pocket Guard, AA enhancements/BT pairings,
 * Sentry event history, park memo/trail, and `ntfy` bridge config.
 *
 * Security boundary: NEVER exports Zeekr account passwords, Zeekr cloud tokens, or Digital Key
 * private keys, and only restores into explicitly allowlisted SharedPreferences & JSON data files.
 */
object BackupSerializer {

    const val FORMAT_VERSION = 1
    const val DEFAULT_FILE_NAME = "ZeekrUnleashed_Backup.json"
    const val MAX_BACKUP_BYTES = 4 * 1024 * 1024 // 4 MB safety cap

    /** Allowlisted SharedPreferences files owned by fork features + AA prefs. */
    val BACKUP_PREF_NAMES: List<String> = listOf(
        "bt_auto_sentry_prefs",
        "openzeekr_auto_sunshade.prefs",
        "smart_climate_prefs",
        "openzeekr_cabin_overheat.prefs",
        "oz_car_bridge",
        "openzeekr_valet_parkgate.prefs",
        "openzeekr_parked_drain.prefs",
        "oz_car_logs",
        "foldable_ui_prefs",
        "openzeekr_app_language.prefs",
        "openzeekr_ui_collapse_v1",
        "oz_car_map_style_v1",
        "oz_frequent_place_labels_v1",
        "oz_frequent_place_overrides_v1",
        "oz_frequent_place_hidden_v1",
        "oz_frequent_place_grandfathered_v1",
        "oz_frequent_place_geocache_v1",
        "AA_SETTINGS",
        "aa_device_selection",
        "known_bt_devices",
        "outside_temp_service",
        "voice_assistant_prefs",
        "openzeekr_widget_confirm.prefs",
        "climate_prefs",
        "openzeekr_sentry_events.prefs",
        "openzeekr_sentry_gallery_export.prefs",
        "oz_parking_spot_memo_v1",
        "oz_live_drive_trail",
    )

    /** Allowlisted JSON data files in `filesDir` (large trip & charging histories). */
    val BACKUP_FILE_NAMES: List<String> = listOf(
        "oz_trips_v2.json",
        "oz_charges_v2.json",
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Pure encoder for unit tests & live export. */
    internal fun encodePayload(
        prefMaps: Map<String, Map<String, Any?>>,
        ntfySection: JsonObject?,
        exportedAtMs: Long = System.currentTimeMillis(),
        dataFiles: Map<String, String> = emptyMap(),
        devBridgeSection: JsonObject? = null,
        userPrefsSection: JsonObject? = null,
        appLanguage: String? = null,
    ): String = buildJsonObject {
        put("formatVersion", FORMAT_VERSION)
        put("exportedAtMs", exportedAtMs)
        put(
            "prefs",
            buildJsonObject {
                for ((prefName, entries) in prefMaps) {
                    if (prefName !in BACKUP_PREF_NAMES) continue
                    put(
                        prefName,
                        buildJsonObject {
                            for ((k, v) in entries) {
                                encodeEntry(v)?.let { put(k, it) }
                            }
                        },
                    )
                }
            },
        )
        if (dataFiles.isNotEmpty()) {
            put(
                "files",
                buildJsonObject {
                    for ((fileName, content) in dataFiles) {
                        if (fileName !in BACKUP_FILE_NAMES) continue
                        if (content.isNotBlank()) put(fileName, content)
                    }
                },
            )
        }
        if (ntfySection != null) {
            put("sentryNtfy", ntfySection)
        }
        if (devBridgeSection != null) {
            put("devBridge", devBridgeSection)
        }
        if (userPrefsSection != null) {
            put("userPrefs", userPrefsSection)
        }
        if (appLanguage != null) {
            put("appLanguage", appLanguage)
        }
    }.toString()

    /**
     * Pure R8-safe serializer for the allowlisted NON-SECRET user preferences stored inside
     * [SecretsConfig] (Trusted Areas, proximity exclusion zones, theme, units, nickname,
     * charge limit, proximity sensitivity/calibration, and toggles).
     *
     * NEVER includes Zeekr credentials, session tokens, VIN, account identifiers, or BLE keys.
     */
    internal fun encodeUserPrefs(cfg: SecretsConfig): JsonObject = buildJsonObject {
        put("sentryExclusionZones", encodeGeoZones(cfg.sentryExclusionZones))
        put("proximityExclusionZones", encodeGeoZones(cfg.proximityExclusionZones))
        put("theme", cfg.theme)
        put("pressureUnit", cfg.pressureUnit)
        put("tempUnit", cfg.tempUnit)
        put("distanceUnit", cfg.distanceUnit)
        if (cfg.carNickname.isNotBlank()) put("carNickname", cfg.carNickname)
        put("chargeLimitPct", cfg.chargeLimitPct)
        put("autoSentryOnLock", cfg.autoSentryOnLock)
        put("presenceOffloadEnabled", cfg.presenceOffloadEnabled)
        put("proximitySensitivity", cfg.proximitySensitivity)
        put("lockSensitivity", cfg.lockSensitivity)
        put("calibNearRssi", cfg.calibNearRssi)
        put("calibFarRssi", cfg.calibFarRssi)
        put("calibInsideRssi", cfg.calibInsideRssi)
        put("forceUnlockKeyCombo", cfg.forceUnlockKeyCombo)
        put("devMode", cfg.devMode)
    }

    /** Pure R8-safe merger that applies only allowlisted non-secret fields onto [cur]. */
    internal fun applyUserPrefs(cur: SecretsConfig, obj: JsonObject): SecretsConfig {
        val sentryZones = (obj["sentryExclusionZones"] as? JsonArray)?.let(::decodeGeoZones)
            ?: cur.sentryExclusionZones
        val proxZones = (obj["proximityExclusionZones"] as? JsonArray)?.let(::decodeGeoZones)
            ?: cur.proximityExclusionZones
        return cur.copy(
            sentryExclusionZones = sentryZones,
            proximityExclusionZones = proxZones,
            theme = (obj["theme"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.theme,
            pressureUnit = (obj["pressureUnit"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.pressureUnit,
            tempUnit = (obj["tempUnit"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.tempUnit,
            distanceUnit = (obj["distanceUnit"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.distanceUnit,
            carNickname = (obj["carNickname"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.carNickname,
            chargeLimitPct = (obj["chargeLimitPct"] as? JsonPrimitive)?.intOrNull?.coerceIn(50, 100) ?: cur.chargeLimitPct,
            autoSentryOnLock = (obj["autoSentryOnLock"] as? JsonPrimitive)?.booleanOrNull ?: cur.autoSentryOnLock,
            presenceOffloadEnabled = (obj["presenceOffloadEnabled"] as? JsonPrimitive)?.booleanOrNull ?: cur.presenceOffloadEnabled,
            proximitySensitivity = (obj["proximitySensitivity"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.proximitySensitivity,
            lockSensitivity = (obj["lockSensitivity"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.lockSensitivity,
            calibNearRssi = (obj["calibNearRssi"] as? JsonPrimitive)?.intOrNull ?: cur.calibNearRssi,
            calibFarRssi = (obj["calibFarRssi"] as? JsonPrimitive)?.intOrNull ?: cur.calibFarRssi,
            calibInsideRssi = (obj["calibInsideRssi"] as? JsonPrimitive)?.intOrNull ?: cur.calibInsideRssi,
            forceUnlockKeyCombo = (obj["forceUnlockKeyCombo"] as? JsonPrimitive)?.booleanOrNull ?: cur.forceUnlockKeyCombo,
            devMode = (obj["devMode"] as? JsonPrimitive)?.booleanOrNull ?: cur.devMode,
        )
    }

    private fun encodeGeoZones(zones: List<GeoZone>): JsonArray = buildJsonArray {
        for (z in zones) {
            if (!z.lat.isFinite() || !z.lng.isFinite() || !z.radiusMeters.isFinite() || z.radiusMeters <= 0.0) continue
            add(
                buildJsonObject {
                    put("name", z.name)
                    put("lat", z.lat)
                    put("lng", z.lng)
                    put("radiusMeters", z.radiusMeters)
                },
            )
        }
    }

    private fun decodeGeoZones(arr: JsonArray): List<GeoZone> = buildList {
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val lat = (obj["lat"] as? JsonPrimitive)?.doubleOrNull ?: continue
            val lng = (obj["lng"] as? JsonPrimitive)?.doubleOrNull ?: continue
            val radius = (obj["radiusMeters"] as? JsonPrimitive)?.doubleOrNull ?: 150.0
            if (!lat.isFinite() || !lng.isFinite() || !radius.isFinite() || radius <= 0.0) continue
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            add(GeoZone(name = name, lat = lat, lng = lng, radiusMeters = radius))
        }
    }

    /** Resolves restored language tag from top-level `appLanguage` or legacy `openzeekr_app_language.prefs`. */
    internal fun resolveRestoredLanguageTag(decoded: DecodedBackup): String? {
        if (decoded.appLanguage != null) return AppLanguageManager.normalizeTag(decoded.appLanguage)
        val legacy = decoded.prefs["openzeekr_app_language.prefs"]?.get("lang_tag") as? String
        return legacy?.let { AppLanguageManager.normalizeTag(it) }
    }

    internal fun encodeEntry(value: Any?): JsonObject? = when (value) {
        is String -> buildJsonObject { put("t", "s"); put("v", value) }
        is Boolean -> buildJsonObject { put("t", "b"); put("v", value) }
        is Int -> buildJsonObject { put("t", "i"); put("v", value) }
        is Long -> buildJsonObject { put("t", "l"); put("v", value) }
        is Float -> if (value.isFinite()) buildJsonObject { put("t", "f"); put("v", value) } else null
        is Set<*> -> buildJsonObject {
            put("t", "ss")
            put("v", buildJsonArray { value.filterIsInstance<String>().forEach { add(JsonPrimitive(it)) } })
        }
        else -> null
    }

    internal data class DecodedBackup(
        val formatVersion: Int,
        val prefs: Map<String, Map<String, Any>>,
        val sentryNtfy: JsonObject?,
        val files: Map<String, String> = emptyMap(),
        val devBridge: JsonObject? = null,
        val userPrefs: JsonObject? = null,
        val appLanguage: String? = null,
    )

    /** Pure decoder/validator for unit tests & live restore. */
    internal fun decodePayload(rawJson: String): DecodedBackup? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_BACKUP_BYTES || !trimmed.startsWith("{")) return null
        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return null
        val ver = (root["formatVersion"] as? JsonPrimitive)?.intOrNull ?: return null
        if (ver !in 1..FORMAT_VERSION) return null

        val prefsObj = root["prefs"] as? JsonObject ?: return null
        val decodedPrefs = LinkedHashMap<String, Map<String, Any>>()
        for ((prefName, el) in prefsObj) {
            if (prefName !in BACKUP_PREF_NAMES) continue
            val mapObj = el as? JsonObject ?: continue
            val entries = LinkedHashMap<String, Any>()
            for ((k, entryEl) in mapObj) {
                val entryObj = entryEl as? JsonObject ?: continue
                val type = (entryObj["t"] as? JsonPrimitive)?.contentOrNull ?: continue
                val vEl = entryObj["v"] ?: continue
                val parsed: Any? = when (type) {
                    "s" -> (vEl as? JsonPrimitive)?.contentOrNull
                    "b" -> (vEl as? JsonPrimitive)?.booleanOrNull
                    "i" -> (vEl as? JsonPrimitive)?.intOrNull
                    "l" -> (vEl as? JsonPrimitive)?.longOrNull
                    "f" -> (vEl as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() }
                    "ss" -> (vEl as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet()
                    else -> null
                }
                if (parsed != null) entries[k] = parsed
            }
            decodedPrefs[prefName] = entries
        }
        val decodedFiles = LinkedHashMap<String, String>()
        val filesObj = root["files"] as? JsonObject
        if (filesObj != null) {
            for ((fileName, el) in filesObj) {
                if (fileName !in BACKUP_FILE_NAMES) continue
                val content = (el as? JsonPrimitive)?.contentOrNull
                if (!content.isNullOrBlank()) {
                    decodedFiles[fileName] = content
                }
            }
        }
        val ntfyObj = root["sentryNtfy"] as? JsonObject
        val devBridgeObj = root["devBridge"] as? JsonObject
        val userPrefsObj = root["userPrefs"] as? JsonObject
        val appLanguage = (root["appLanguage"] as? JsonPrimitive)?.contentOrNull
        return DecodedBackup(
            formatVersion = ver,
            prefs = decodedPrefs,
            sentryNtfy = ntfyObj,
            files = decodedFiles,
            devBridge = devBridgeObj,
            userPrefs = userPrefsObj,
            appLanguage = appLanguage,
        )
    }

    /** Exports all allowlisted OpenZeekr preferences, histories, `ntfy`, Dev Bridge, non-secret `SecretsConfig` prefs, and app language as JSON. */
    fun exportAll(context: Context): String {
        val appCtx = context.applicationContext
        val prefMaps = LinkedHashMap<String, Map<String, Any?>>()
        for (name in BACKUP_PREF_NAMES) {
            val sp = appCtx.getSharedPreferences(name, Context.MODE_PRIVATE)
            val all = sp.all
            if (all.isNotEmpty()) {
                prefMaps[name] = all
            }
        }
        val dataFiles = LinkedHashMap<String, String>()
        for (fileName in BACKUP_FILE_NAMES) {
            val f = File(appCtx.filesDir, fileName)
            if (f.exists() && f.isFile) {
                val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
                if (!raw.isNullOrBlank()) dataFiles[fileName] = raw
            }
        }
        val ntfyCfg = SentryNtfyStore.get(appCtx).current()
        val ntfySection = buildJsonObject {
            put("enabled", ntfyCfg.enabled)
            put("serverUrl", ntfyCfg.serverUrl)
            put("topic", ntfyCfg.topic)
            if (ntfyCfg.e2eKey.isNotBlank()) put("e2eKey", ntfyCfg.e2eKey)
            put("burstCooldownMin", ntfyCfg.burstCooldownMin)
            put("dailyCapMb", ntfyCfg.dailyCapMb)
            put("saveToGallery", ntfyCfg.saveToGallery)
            put("autoPruneGalleryDays", ntfyCfg.autoPruneGalleryDays)
        }
        val devCfg = com.openzeekr.app.devbridge.DevBridgeStore.get(appCtx).current()
        val devBridgeSection = if (devCfg.githubToken.isNotBlank() || devCfg.targetRepo != com.openzeekr.app.devbridge.DevBridgeStore.DEFAULT_REPO) {
            buildJsonObject {
                put("githubToken", devCfg.githubToken)
                put("targetRepo", devCfg.targetRepo)
            }
        } else null
        val userPrefsSection = runCatching { encodeUserPrefs(ConfigStore.get(appCtx).current()) }.getOrNull()
        val appLanguage = runCatching { AppLanguageManager.getSelectedTag(appCtx) }.getOrNull()
        return encodePayload(
            prefMaps = prefMaps,
            ntfySection = ntfySection,
            dataFiles = dataFiles,
            devBridgeSection = devBridgeSection,
            userPrefsSection = userPrefsSection,
            appLanguage = appLanguage,
        )
    }

    /** Restores a previously exported backup JSON into allowlisted stores + `SentryNtfyStore` + `DevBridgeStore` + non-secret `ConfigStore` prefs + `AppLanguageManager` and reloads live state. */
    fun importAll(context: Context, rawJson: String): BackupRestoreResult {
        val decoded = decodePayload(rawJson)
            ?: return BackupRestoreResult(ok = false, error = "Invalid or unsupported ZeekrUnleashed backup file")
        val appCtx = context.applicationContext
        var sections = 0
        var keys = 0

        for ((prefName, entries) in decoded.prefs) {
            if (entries.isEmpty()) continue
            val sp = appCtx.getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val ed: SharedPreferences.Editor = sp.edit()
            for ((k, v) in entries) {
                when (v) {
                    is String -> ed.putString(k, v)
                    is Boolean -> ed.putBoolean(k, v)
                    is Int -> ed.putInt(k, v)
                    is Long -> ed.putLong(k, v)
                    is Float -> ed.putFloat(k, v)
                    is Set<*> -> ed.putStringSet(k, v.filterIsInstance<String>().toSet())
                }
                keys++
            }
            ed.commit()
            sections++
        }

        for ((fileName, content) in decoded.files) {
            if (fileName !in BACKUP_FILE_NAMES) continue
            val target = File(appCtx.filesDir, fileName)
            val tmp = File(appCtx.filesDir, "$fileName.${System.nanoTime()}.tmp")
            val ok = runCatching {
                tmp.writeText(content, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(content, Charsets.UTF_8)
                    tmp.delete()
                }
                true
            }.getOrDefault(false)
            if (ok) {
                sections++
                keys++
            } else {
                runCatching { tmp.delete() }
            }
        }

        decoded.sentryNtfy?.let { n ->
            SentryNtfyStore.get(appCtx).update { cur ->
                cur.copy(
                    enabled = (n["enabled"] as? JsonPrimitive)?.booleanOrNull ?: cur.enabled,
                    serverUrl = (n["serverUrl"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.serverUrl,
                    topic = (n["topic"] as? JsonPrimitive)?.contentOrNull ?: cur.topic,
                    e2eKey = (n["e2eKey"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.e2eKey,
                    burstCooldownMin = (n["burstCooldownMin"] as? JsonPrimitive)?.intOrNull ?: cur.burstCooldownMin,
                    dailyCapMb = (n["dailyCapMb"] as? JsonPrimitive)?.intOrNull ?: cur.dailyCapMb,
                    saveToGallery = (n["saveToGallery"] as? JsonPrimitive)?.booleanOrNull ?: cur.saveToGallery,
                    autoPruneGalleryDays = (n["autoPruneGalleryDays"] as? JsonPrimitive)?.intOrNull ?: cur.autoPruneGalleryDays,
                )
            }
            sections++
            keys += 8
        }

        decoded.devBridge?.let { d ->
            val store = com.openzeekr.app.devbridge.DevBridgeStore.get(appCtx)
            val cur = store.current()
            val token = (d["githubToken"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.githubToken
            val repo = (d["targetRepo"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: cur.targetRepo
            if (token.isNotBlank() || repo != cur.targetRepo) {
                store.saveTokenAndRepo(token = token, repo = repo)
                sections++
                keys += 2
            }
        }

        decoded.userPrefs?.let { up ->
            runCatching {
                ConfigStore.get(appCtx).update { cur -> applyUserPrefs(cur, up) }
                sections++
                keys += up.size
            }
        }

        // Refresh in-memory StateFlow caches so restored settings & logs take effect immediately.
        reloadSingletonStores(appCtx)

        // Apply per-app language via LocaleManager (Android 13+) / prefs (Android 8-12) so English/Spanish
        // restores immediately instead of reverting to System default.
        resolveRestoredLanguageTag(decoded)?.let { langTag ->
            runCatching {
                AppLanguageManager.applyLanguage(context, langTag)
                sections++
                keys++
            }
        }

        return BackupRestoreResult(ok = true, restoredSections = sections, restoredKeys = keys)
    }

    private fun reloadSingletonStores(appCtx: Context) {
        runCatching { BtAutoSentryStore.get(appCtx).reload() }
        runCatching { AutoSunshadeStore.get(appCtx).reload() }
        runCatching { SmartClimateStore.get(appCtx).reload() }
        runCatching { CabinOverheatStore.get(appCtx).reload() }
        runCatching { CarBridgeStore.get(appCtx).reload() }
        runCatching { ValetModeStore.get(appCtx).reload() }
        runCatching { ParkedDrainStore.get(appCtx).reload() }
        runCatching { CarLogsStore.get(appCtx).reload() }
        runCatching { FoldableUiStore.get(appCtx).reload() }
        runCatching { UiCollapseStore.get(appCtx).reload() }
        runCatching { SentryNtfyStore.get(appCtx).reload() }
        runCatching { com.openzeekr.app.voice.VoiceAssistantStore.get(appCtx).reload() }
        runCatching { com.openzeekr.app.ui.ParkingSpotMemoStore.get(appCtx).reload() }
        runCatching { com.openzeekr.app.ui.LiveDriveTrailStore.get(appCtx).reload() }
        runCatching { com.openzeekr.app.energy.FrequentPlaceGeocoder.reload(appCtx) }
    }
}
