package com.openzeekr.app.energy

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-key automatic label resolver for Frequent Places (cached once per discovered spot ID in
 * [PREFS_GEOCACHE] so each location is only looked up once):
 *
 *  1. **Curated Real Venue (OpenStreetMap Overpass, ~80 m radius):**
 *     - *Tier A:* malls, department stores, hospitals, universities, cinemas, stadiums, airport terminals.
 *     - *Tier B:* supermarkets, gyms/fitness centres, hotels, museums, restaurants, cafes, parks,
 *       banks, or shops carrying explicit `brand` / `wikidata` / `wikipedia` tags (or `website` +
 *       `opening_hours`) — rejecting unverified/spam pins.
 *  2. **Street & Number Fallback:** Android's built-in Google-backed [Geocoder], falling back to
 *     OpenStreetMap Nominatim reverse geocoding (`road` + `house_number`).
 */
object FrequentPlaceGeocoder {

    const val PREFS_GEOCACHE = "oz_frequent_place_geocache_v1"
    private const val USER_AGENT = "ZeekrUnleashed/1.0 (+https://github.com/danielnzlz01/zeekr-unleashed)"
    private const val MAX_LABEL_LEN = 36
    private const val POI_RADIUS_M = 80

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val _labels = MutableStateFlow<Map<String, String>>(emptyMap())

    @Volatile
    private var loadedFromDisk = false

    val labelsFlow: StateFlow<Map<String, String>> = _labels.asStateFlow()

    fun loadCachedLabels(context: Context): Map<String, String> {
        if (!loadedFromDisk) {
            reload(context)
        }
        return _labels.value
    }

    fun reload(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_GEOCACHE, Context.MODE_PRIVATE)
        val map = LinkedHashMap<String, String>()
        for ((k, v) in prefs.all) {
            val s = (v as? String)?.trim()
            if (!s.isNullOrEmpty() && !s.startsWith("Frequent Spot #")) {
                map[k] = s.take(MAX_LABEL_LEN)
            }
        }
        _labels.value = map
        loadedFromDisk = true
    }

    private fun saveCachedLabel(context: Context, placeId: String, label: String) {
        val clean = label.trim().take(MAX_LABEL_LEN)
        if (clean.isEmpty() || clean.startsWith("Frequent Spot #")) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_GEOCACHE, Context.MODE_PRIVATE)
        prefs.edit().putString(placeId, clean).apply()
        val next = LinkedHashMap(_labels.value)
        next[placeId] = clean
        _labels.value = next
    }

    /**
     * Asynchronously resolves any auto-discovered unnamed places that are not yet cached.
     * Safe to call from Compose `LaunchedEffect` — deduplicates in-flight IDs automatically.
     */
    fun resolveMissingAsync(
        context: Context,
        places: List<DiscoveredPlace>,
        customLabels: Map<String, String> = emptyMap(),
    ) {
        val appCtx = context.applicationContext
        val cached = loadCachedLabels(appCtx)
        val pending = places.filter { p ->
            !p.isTrustedArea &&
                !p.isCustomized &&
                customLabels[p.id].isNullOrBlank() &&
                cached[p.id].isNullOrBlank() &&
                FrequentPlacesEngine.isValidCoord(p.lat, p.lon) &&
                inFlight.add(p.id)
        }
        if (pending.isEmpty()) return

        scope.launch {
            for (p in pending) {
                try {
                    val resolved = resolveOneBlocking(appCtx, p.lat, p.lon)
                    if (!resolved.isNullOrBlank()) {
                        saveCachedLabel(appCtx, p.id, resolved)
                    }
                } catch (_: Throwable) {
                    // Best-effort offline tolerance; stays uncached so it retries next time online.
                } finally {
                    inFlight.remove(p.id)
                }
            }
        }
    }

    private fun resolveOneBlocking(appCtx: Context, lat: Double, lon: Double): String? {
        // 1) Curated OSM real venue / major landmark / established brand (~80 m)
        queryOverpassVenue(lat, lon)?.let { return it }

        // 2) Android Google-backed Geocoder (Street + Number)
        queryAndroidGeocoderStreet(appCtx, lat, lon)?.let { return it }

        // 3) OSM Nominatim reverse geocode fallback (Street + Number)
        return queryNominatimStreet(lat, lon)
    }

    private fun queryOverpassVenue(lat: Double, lon: Double): String? {
        val q = String.format(
            Locale.US,
            "[out:json][timeout:6];(" +
                "nwr(around:%d,%.5f,%.5f)[\"name\"][\"shop\"~\"^(mall|department_store|supermarket)$\"];" +
                "nwr(around:%d,%.5f,%.5f)[\"name\"][\"amenity\"~\"^(hospital|university|cinema|restaurant|cafe|bank)$\"];" +
                "nwr(around:%d,%.5f,%.5f)[\"name\"][\"leisure\"~\"^(stadium|sports_centre|fitness_centre|park)$\"];" +
                "nwr(around:%d,%.5f,%.5f)[\"name\"][\"tourism\"~\"^(hotel|museum)$\"];" +
                "nwr(around:%d,%.5f,%.5f)[\"name\"][\"aeroway\"=\"terminal\"];" +
                "nwr(around:%d,%.5f,%.5f)[\"name\"][\"brand\"];" +
                ");out center tags 20;",
            POI_RADIUS_M, lat, lon,
            POI_RADIUS_M, lat, lon,
            POI_RADIUS_M, lat, lon,
            POI_RADIUS_M, lat, lon,
            POI_RADIUS_M, lat, lon,
            POI_RADIUS_M, lat, lon,
        )
        val urlStr = "https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(q, "UTF-8")
        val body = httpGetText(urlStr, connectMs = 5_000, readMs = 7_000) ?: return null
        return parseBestOsmVenueFromJson(body, lat, lon)
    }

    /** Pure parser & junk-pin filter for OSM Overpass JSON responses (unit-tested). */
    internal fun parseBestOsmVenueFromJson(rawJson: String, targetLat: Double, targetLon: Double): String? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val elements = root["elements"] as? JsonArray ?: return null

        var bestName: String? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (el in elements) {
            val obj = el as? JsonObject ?: continue
            val tags = obj["tags"] as? JsonObject ?: continue
            val name = (tags["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.length >= 2 }
                ?: continue

            val tierScore = venueTierScore(tags) ?: continue
            val elLat = (obj["lat"] as? JsonPrimitive)?.doubleOrNull
                ?: ((obj["center"] as? JsonObject)?.get("lat") as? JsonPrimitive)?.doubleOrNull
            val elLon = (obj["lon"] as? JsonPrimitive)?.doubleOrNull
                ?: ((obj["center"] as? JsonObject)?.get("lon") as? JsonPrimitive)?.doubleOrNull
            val dist = if (elLat != null && elLon != null && FrequentPlacesEngine.isValidCoord(elLat, elLon)) {
                FrequentPlacesEngine.distanceMeters(targetLat, targetLon, elLat, elLon)
            } else {
                POI_RADIUS_M.toDouble()
            }
            if (dist > POI_RADIUS_M + 25.0) continue

            val score = tierScore - dist
            if (score > bestScore) {
                bestScore = score
                bestName = name.take(MAX_LABEL_LEN)
            }
        }
        return bestName
    }

    /**
     * Scores an OSM element's tags to strictly allow only real, notable venues:
     * - Tier A (`200.0`): malls, department stores, hospitals, universities, cinemas, stadiums, airport terminals.
     * - Tier B (`120.0`): established brands (`brand`/`wikidata`/`wikipedia`) or verified businesses
     *   (`website` + `opening_hours`) in curated venue categories.
     * - Returns `null` for unverified/low-signal pins.
     */
    internal fun venueTierScore(tags: JsonObject): Double? {
        fun tag(k: String): String = (tags[k] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase(Locale.ROOT).orEmpty()
        fun has(k: String): Boolean = tag(k).isNotEmpty()

        val shop = tag("shop")
        val amenity = tag("amenity")
        val leisure = tag("leisure")
        val tourism = tag("tourism")
        val aeroway = tag("aeroway")

        val isTierA = shop in setOf("mall", "department_store") ||
            amenity in setOf("hospital", "university", "cinema") ||
            leisure == "stadium" ||
            aeroway == "terminal"
        if (isTierA) return 200.0

        val isCuratedCategory = shop == "supermarket" ||
            amenity in setOf("restaurant", "cafe", "bank") ||
            leisure in setOf("sports_centre", "fitness_centre", "park") ||
            tourism in setOf("hotel", "museum") ||
            has("brand")
        if (!isCuratedCategory) return null

        val isVerifiedNotable = has("brand") ||
            has("brand:wikidata") ||
            has("wikidata") ||
            has("wikipedia") ||
            shop == "supermarket" ||
            (has("website") && has("opening_hours"))
        return if (isVerifiedNotable) 120.0 else null
    }

    @Suppress("DEPRECATION")
    private fun queryAndroidGeocoderStreet(appCtx: Context, lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val addr = Geocoder(appCtx, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()
                ?: return null
            formatStreetAndNumber(
                thoroughfare = addr.thoroughfare,
                subThoroughfare = addr.subThoroughfare,
                subLocality = addr.subLocality,
            )
        }.getOrNull()
    }

    private fun queryNominatimStreet(lat: Double, lon: Double): String? {
        val urlStr = String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.5f&lon=%.5f&zoom=18&addressdetails=1",
            lat,
            lon,
        )
        val body = httpGetText(urlStr, connectMs = 5_000, readMs = 6_000) ?: return null
        return parseNominatimStreet(body)
    }

    /** Pure Nominatim reverse-geocode street + house-number extractor (unit-tested). */
    internal fun parseNominatimStreet(rawJson: String): String? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val addr = root["address"] as? JsonObject ?: return null
        val road = (addr["road"] as? JsonPrimitive)?.contentOrNull
            ?: (addr["pedestrian"] as? JsonPrimitive)?.contentOrNull
            ?: (addr["residential"] as? JsonPrimitive)?.contentOrNull
        val house = (addr["house_number"] as? JsonPrimitive)?.contentOrNull
        val suburb = (addr["suburb"] as? JsonPrimitive)?.contentOrNull
            ?: (addr["neighbourhood"] as? JsonPrimitive)?.contentOrNull
        return formatStreetAndNumber(road, house, suburb)
    }

    /** Formats a clean `Street Name #Number` label (unit-tested). */
    internal fun formatStreetAndNumber(
        thoroughfare: String?,
        subThoroughfare: String?,
        subLocality: String? = null,
    ): String? {
        val street = thoroughfare?.trim().orEmpty()
        val num = subThoroughfare?.trim().orEmpty()
        val formatted = when {
            street.isNotEmpty() && num.isNotEmpty() -> "$street $num"
            street.isNotEmpty() -> street
            else -> subLocality?.trim().orEmpty()
        }
        return formatted.takeIf { it.isNotEmpty() }?.take(MAX_LABEL_LEN)
    }

    private fun httpGetText(urlStr: String, connectMs: Int, readMs: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectMs
                readTimeout = readMs
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
