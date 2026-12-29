package com.openzeekr.app.remote

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.openzeekr.app.config.ConfigStore
import com.openzeekr.app.config.SecretsConfig
import com.openzeekr.app.net.ApiClient
import com.openzeekr.app.net.VehicleRequest
import com.openzeekr.app.util.Logx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.bouncycastle.crypto.engines.SM4Engine
import org.bouncycastle.crypto.paddings.PKCS7Padding
import org.bouncycastle.crypto.paddings.PaddedBufferedBlockCipher
import org.bouncycastle.crypto.params.KeyParameter
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.Url
import java.net.URLDecoder
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Validated eSIM Traffic Mall / E-Service Store handoff URL returned by
 * `GET {azureHost}/overseas-app/trafficMall/getJumpInfo?vin={VIN}`.
 */
data class SimStoreJumpInfo(
    val jumpUrl: String,
    val host: String,
    val port: Int,
)

/**
 * One active or pending-activation data package from China Unicom LATAM's H5 store
 * (`POST /online-store/packages/currActive` and `listPackageByState`).
 */
data class SimDataPlan(
    val name: String,
    /** Remaining data in MB (null when unlimited/time-based or absent). */
    val remainMb: Double?,
    /** Used data in MB (null when unlimited/time-based or absent). */
    val usedMb: Double?,
    /** Total data for the current period in MB (null when unlimited/time-based or absent). */
    val totalMb: Double?,
    /** True when `progressBarType == 1` (time-based / unlimited data plan). */
    val unlimited: Boolean,
    /** Expiration date `YYYY-MM-DD`, or null when long-term (`9999-12-31`) / absent. */
    val expiresOn: String? = null,
    /** True when `inactiveTime` is the sentinel long-term date `9999-12-31 ...`. */
    val longTerm: Boolean = false,
    /** Remaining billing cycles (e.g. `28`), or null. */
    val remainingCycles: Int? = null,
    /** Estimated activation date (`YYYY-MM-DD`) for pending packages, or null. */
    val activatesOn: String? = null,
    /** True when the package is queued in `Pending` (`state = 0`). */
    val pending: Boolean = false,
)

/**
 * Live connectivity balance & package list fetched directly from China Unicom LATAM's H5 store.
 */
data class SimStoreBalance(
    val remainMb: Double?,
    val usedMb: Double?,
    val totalMb: Double?,
    val unlimited: Boolean,
    val expiresOn: String?,
    val remainingCycles: Int?,
    val activePlans: List<SimDataPlan>,
    val pendingPlans: List<SimDataPlan>,
    val fetchedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Decrypted China Unicom LATAM H5 session extracted from `jumpUrl`'s `#/home?auth=<hex>` fragment.
 * Credentials remain strictly in memory and are only sent to `*.cu-sc.com` over HTTPS.
 */
internal data class UnicomSession(
    val apiBaseUrl: String,
    val token: String,
    val iccid: String,
    val shopNo: String?,
    val isPreRedirect: Boolean = false,
)

@Serializable
internal data class UnicomCurrActiveReq(val iccid: String)

@Serializable
internal data class UnicomListPackageReq(
    val currPage: Int = 1,
    val pageSize: Int = 50,
    val state: Int,
    val iccid: String,
)

@Serializable
internal data class UnicomEnvelope(
    val code: JsonPrimitive? = null,
    val msg: String? = null,
    val data: JsonElement? = null,
) {
    val codeInt: Int? get() = code?.contentOrNull?.toIntOrNull()
    val isOk: Boolean get() = codeInt == 200
    val isAuthExpired: Boolean get() = codeInt in setOf(401, 32393, 32394, 32396)
}

internal interface UnicomStoreApi {
    @POST
    suspend fun currActive(
        @Url url: String,
        @HeaderMap headers: Map<String, String>,
        @Body body: UnicomCurrActiveReq,
    ): UnicomEnvelope

    @POST
    suspend fun listPackageByState(
        @Url url: String,
        @HeaderMap headers: Map<String, String>,
        @Body body: UnicomListPackageReq,
    ): UnicomEnvelope
}

/**
 * Fetches and caches the signed eSIM portal handoff (`trafficMall/getJumpInfo`) and reads live
 * data balance + active/pending packages from China Unicom LATAM (`tms-latam.cu-sc.com:18100`).
 *
 * Strictly gated to Latin America / Mexico (`LA` + `MX`) so other regions remain untouched.
 */
class SimStoreRepository(
    private val store: ConfigStore,
    private val client: ApiClient,
) {
    private data class CachedJump(
        val vin: String,
        val userId: String,
        val regionCode: String,
        val info: SimStoreJumpInfo,
        val fetchedAtMs: Long,
    )

    private val cacheLock = Any()
    @Volatile private var cachedJump: CachedJump? = null

    private val unicomJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val unicomOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val unicomApi: UnicomStoreApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://tms-latam.cu-sc.com:18100/")
            .client(unicomOkHttp)
            .addConverterFactory(unicomJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(UnicomStoreApi::class.java)
    }

    /**
     * Returns a fresh or recently-cached (< 4 min) authenticated handoff URL for launching the
     * browser immediately with zero perceived lag.
     */
    suspend fun getJumpUrlForBrowser(
        vin: String = store.current().vin,
        allowCache: Boolean = true,
    ): CallResult<SimStoreJumpInfo> {
        val cfg = store.current()
        if (allowCache) {
            val hit = validCachedJump(cfg, vin)
            if (hit != null) {
                val ageSec = ((System.currentTimeMillis() - hit.fetchedAtMs) / 1000L).coerceAtLeast(0L)
                Logx.d("simstore", "jumpUrl cache HIT host=${hit.info.host} port=${hit.info.port} age=${ageSec}s")
                return CallResult.Ok(hit.info)
            }
        }
        return fetchJumpUrl(vin)
    }

    /**
     * Requests a fresh authenticated handoff URL from Zeekr's `/overseas-app/trafficMall/getJumpInfo`
     * gateway and updates the in-memory cache. Never logs tokens, ICCIDs, or query values.
     */
    suspend fun fetchJumpUrl(vin: String = store.current().vin): CallResult<SimStoreJumpInfo> =
        withContext(Dispatchers.IO) {
            val cfg = store.current()
            if (vin.isBlank() || cfg.vin != vin || cfg.accessToken.isBlank()) {
                return@withContext CallResult.Err("Sign in and select your vehicle first.")
            }
            if (!isRechargeSupported(cfg)) {
                return@withContext CallResult.Err("Data recharge portal is currently enabled for Mexico (LA / MX) only.")
            }
            if (!cfg.overseasReady || cfg.azureToken.isBlank()) {
                return@withContext CallResult.Err("Overseas service credentials are unavailable in this session.")
            }

            fun stillSelected(): Boolean = store.current().let {
                it.vin == vin && it.userId == cfg.userId && it.regionCode == cfg.regionCode &&
                    it.accessToken.isNotBlank() && it.azureToken.isNotBlank()
            }

            try {
                val endpoint = (cfg.appServerUrl + "trafficMall/getJumpInfo").toHttpUrlOrNull()
                    ?.takeIf { it.isHttps }
                    ?: return@withContext CallResult.Err("SIM store service URL is invalid.")

                val resp = withTimeoutOrNull(10_000L) {
                    client.api.simStoreJumpInfo(endpoint.toString(), vin, VehicleRequest(vin))
                } ?: return@withContext CallResult.Err("SIM store request timed out. Try again.")

                if (!stillSelected()) return@withContext CallResult.Err("Selected vehicle changed.")

                if (!resp.success) {
                    val detail = resp.msg?.takeIf { it.isNotBlank() }
                        ?: resp.message?.takeIf { it.isNotBlank() }
                        ?: resp.code?.let { "code $it" }
                        ?: "rejected by server"
                    Logx.w("simstore", "getJumpInfo rejected: code=${resp.code} msg=${resp.msg ?: resp.message}")
                    return@withContext CallResult.Err("Couldn't open data recharge portal ($detail).")
                }

                val rawUrl = extractJumpUrl(resp.data)
                if (rawUrl.isNullOrBlank()) {
                    val keys = (resp.data as? JsonObject)?.keys?.sorted()?.joinToString(",") ?: resp.data?.javaClass?.simpleName
                    Logx.w("simstore", "getJumpInfo missing jumpUrl (dataKeys=$keys)")
                    return@withContext CallResult.Err("Zeekr didn't return a data recharge link for this vehicle.")
                }

                val info = validateJumpUrl(rawUrl)
                if (info == null) {
                    val scheme = rawUrl.substringBefore(":", missingDelimiterValue = "unknown")
                    Logx.w("simstore", "getJumpInfo returned unsupported URL (scheme=$scheme)")
                    return@withContext CallResult.Err("Zeekr returned an unsupported recharge URL.")
                }

                synchronized(cacheLock) {
                    cachedJump = CachedJump(
                        vin = vin,
                        userId = cfg.userId,
                        regionCode = cfg.regionCode,
                        info = info,
                        fetchedAtMs = System.currentTimeMillis(),
                    )
                }

                val parsed = info.jumpUrl.toHttpUrlOrNull()
                val queryKeys = parsed?.queryParameterNames?.sorted()?.joinToString(",").orEmpty()
                Logx.d(
                    "simstore",
                    "getJumpInfo ok host=${info.host} port=${info.port} path=${parsed?.encodedPath ?: "/"} queryKeys=[$queryKeys]",
                )
                CallResult.Ok(info)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (http: HttpException) {
                Logx.w("simstore", "getJumpInfo HTTP ${http.code()}")
                CallResult.Err(
                    if (http.code() == 401 || http.code() == 403) {
                        "Session rejected by Zeekr (${http.code()}). Try signing in again."
                    } else {
                        "Data recharge portal unavailable (HTTP ${http.code()})."
                    },
                )
            } catch (e: Exception) {
                Logx.w("simstore", "getJumpInfo error: ${e.javaClass.simpleName}: ${e.message}")
                CallResult.Err("Couldn't reach the data recharge portal. Try again.")
            }
        }

    /**
     * Reads live connectivity balance + active & pending data packs directly from China Unicom
     * LATAM's H5 backend. Also warms the cached `jumpUrl` so tapping Recharge opens instantly.
     */
    suspend fun fetchBalance(
        vin: String = store.current().vin,
        forceRefresh: Boolean = false,
    ): CallResult<SimStoreBalance> = withContext(Dispatchers.IO) {
        val cfg = store.current()
        if (!isRechargeSupported(cfg)) {
            return@withContext CallResult.Err("Live SIM store balance is enabled for Mexico (LA / MX) only.")
        }
        if (vin.isBlank() || cfg.vin != vin || cfg.accessToken.isBlank() || !cfg.overseasReady || cfg.azureToken.isBlank()) {
            return@withContext CallResult.Err("Overseas service credentials are unavailable in this session.")
        }

        val usedCache = !forceRefresh && validCachedJump(cfg, vin) != null
        val jumpRes = if (usedCache) getJumpUrlForBrowser(vin, allowCache = true) else fetchJumpUrl(vin)
        val jump = when (jumpRes) {
            is CallResult.Ok -> jumpRes.value
            is CallResult.Err -> return@withContext jumpRes
        }

        val firstAttempt = queryUnicomBalance(jump)
        if (firstAttempt is UnicomQueryOutcome.AuthExpired && usedCache) {
            invalidateCache()
            val freshJump = when (val r = fetchJumpUrl(vin)) {
                is CallResult.Ok -> r.value
                is CallResult.Err -> return@withContext r
            }
            return@withContext when (val retry = queryUnicomBalance(freshJump)) {
                is UnicomQueryOutcome.Ok -> CallResult.Ok(retry.balance)
                is UnicomQueryOutcome.AuthExpired -> CallResult.Err("SIM store session expired. Try refreshing again.")
                is UnicomQueryOutcome.Err -> CallResult.Err(retry.message)
            }
        }

        when (firstAttempt) {
            is UnicomQueryOutcome.Ok -> CallResult.Ok(firstAttempt.balance)
            is UnicomQueryOutcome.AuthExpired -> {
                invalidateCache()
                CallResult.Err("SIM store session expired. Try refreshing again.")
            }
            is UnicomQueryOutcome.Err -> CallResult.Err(firstAttempt.message)
        }
    }

    fun invalidateCache() {
        synchronized(cacheLock) { cachedJump = null }
    }

    private sealed interface UnicomQueryOutcome {
        data class Ok(val balance: SimStoreBalance) : UnicomQueryOutcome
        data object AuthExpired : UnicomQueryOutcome
        data class Err(val message: String) : UnicomQueryOutcome
    }

    private suspend fun queryUnicomBalance(jump: SimStoreJumpInfo): UnicomQueryOutcome {
        val initial = parseUnicomSession(jump.jumpUrl)
        if (initial != null) {
            val direct = queryWithSession(initial, tag = if (initial.isPreRedirect) "direct" else "auth")
            if (direct is UnicomQueryOutcome.Ok || !initial.isPreRedirect) {
                return direct
            }
            Logx.d("simstore", "direct pre-redirect query did not succeed; resolving redirect hop")
        }

        val resolvedUrl = resolveUnicomRedirectUrl(jump.jumpUrl)
            ?: return UnicomQueryOutcome.Err("Unsupported SIM store session format.")
        val redirectedSession = parseUnicomSession(resolvedUrl)
            ?: return UnicomQueryOutcome.Err("Unsupported SIM store session format.")

        // Upgrade cachedJump to the resolved post-redirect URL so Recharge skips the 302 hop too.
        validateJumpUrl(resolvedUrl)?.let { resolvedInfo ->
            synchronized(cacheLock) {
                val cur = cachedJump
                if (cur != null && cur.info.jumpUrl == jump.jumpUrl) {
                    cachedJump = cur.copy(info = resolvedInfo)
                }
            }
        }

        return queryWithSession(redirectedSession, tag = "redirect")
    }

    private fun resolveUnicomRedirectUrl(jumpUrl: String): String? {
        val parsed = jumpUrl.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || !isUnicomHost(parsed.host)) return null
        return try {
            val req = okhttp3.Request.Builder()
                .url(parsed)
                .get()
                .header("Accept", "text/html,application/xhtml+xml,*/*")
                .build()
            unicomOkHttp.newCall(req).execute().use { resp ->
                val loc = resp.header("Location")?.trim()?.takeIf { it.isNotEmpty() }
                if (loc != null) {
                    val resolved = parsed.resolve(loc)?.toString() ?: loc
                    val rUrl = resolved.toHttpUrlOrNull()
                    Logx.d(
                        "simstore",
                        "redirect http=${resp.code} locHost=${rUrl?.host} locPath=${rUrl?.encodedPath} hasAuth=${extractAuthParam(rUrl?.queryParameter("auth"), rUrl?.fragment) != null}",
                    )
                    if (rUrl != null && rUrl.isHttps && isUnicomHost(rUrl.host)) resolved else null
                } else {
                    val body = runCatching { resp.body?.string()?.take(8192) }.getOrNull().orEmpty()
                    val match = AUTH_LINK_REGEX.find(body)?.value
                    Logx.d("simstore", "redirect http=${resp.code} no Location header (bodyAuthMatch=${match != null})")
                    match?.let { parsed.resolve(it)?.toString() }
                        ?.takeIf { u -> u.toHttpUrlOrNull()?.let { it.isHttps && isUnicomHost(it.host) } == true }
                }
            }
        } catch (e: Exception) {
            Logx.w("simstore", "redirect resolve error: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    private suspend fun queryWithSession(session: UnicomSession, tag: String): UnicomQueryOutcome {
        return try {
            val base = session.apiBaseUrl
            val currHeaders = unicomHeaders(session.token)
            val effHeaders = unicomHeaders(session.token)
            val pendHeaders = unicomHeaders(session.token)

            val (currEnv, effEnv, pendEnv) = coroutineScope {
                val curr = async {
                    withTimeoutOrNull(10_000L) {
                        unicomApi.currActive(
                            url = "${base}online-store/packages/currActive",
                            headers = currHeaders,
                            body = UnicomCurrActiveReq(iccid = session.iccid),
                        )
                    }
                }
                val eff = async {
                    withTimeoutOrNull(10_000L) {
                        unicomApi.listPackageByState(
                            url = "${base}online-store/packages/listPackageByState",
                            headers = effHeaders,
                            body = UnicomListPackageReq(state = 1, iccid = session.iccid),
                        )
                    }
                }
                val pend = async {
                    withTimeoutOrNull(8_000L) {
                        runCatching {
                            unicomApi.listPackageByState(
                                url = "${base}online-store/packages/listPackageByState",
                                headers = pendHeaders,
                                body = UnicomListPackageReq(state = 0, iccid = session.iccid),
                            )
                        }.getOrNull()
                    }
                }
                Triple(curr.await(), eff.await(), pend.await())
            }

            if (currEnv?.isAuthExpired == true || effEnv?.isAuthExpired == true) {
                Logx.w("simstore", "unicom[$tag] auth expired (curr=${currEnv?.codeInt} eff=${effEnv?.codeInt})")
                return UnicomQueryOutcome.AuthExpired
            }

            val currPlans = if (currEnv?.isOk == true) parseUnicomPlanList(currEnv.data, pending = false) else emptyList()
            val effPlans = if (effEnv?.isOk == true) parseUnicomPlanList(effEnv.data, pending = false) else emptyList()
            val pendPlans = if (pendEnv?.isOk == true) parseUnicomPlanList(pendEnv.data, pending = true) else emptyList()

            if (currEnv == null && effEnv == null) {
                Logx.w("simstore", "unicom[$tag] timed out")
                return UnicomQueryOutcome.Err("SIM store timed out.")
            }
            if (currEnv != null && !currEnv.isOk && effEnv != null && !effEnv.isOk) {
                Logx.w("simstore", "unicom[$tag] rejected curr=${currEnv.codeInt} eff=${effEnv.codeInt}")
                return UnicomQueryOutcome.Err("Couldn't read SIM store balance.")
            }

            val balance = buildBalance(currPlans, effPlans, pendPlans)
            Logx.d(
                "simstore",
                "balance[$tag] ok active=${balance.activePlans.size} pending=${balance.pendingPlans.size} " +
                    "remainMb=${balance.remainMb?.toInt()} totalMb=${balance.totalMb?.toInt()} unlimited=${balance.unlimited}",
            )
            UnicomQueryOutcome.Ok(balance)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: HttpException) {
            Logx.w("simstore", "unicom[$tag] HTTP ${http.code()}")
            if (http.code() == 401 || http.code() == 403) UnicomQueryOutcome.AuthExpired
            else UnicomQueryOutcome.Err("SIM store unavailable (HTTP ${http.code()}).")
        } catch (e: Exception) {
            Logx.w("simstore", "unicom[$tag] error: ${e.javaClass.simpleName}: ${e.message}")
            UnicomQueryOutcome.Err("Couldn't refresh SIM store balance.")
        }
    }

    private fun validCachedJump(cfg: SecretsConfig, vin: String): CachedJump? {
        val snap = synchronized(cacheLock) { cachedJump } ?: return null
        val ageMs = System.currentTimeMillis() - snap.fetchedAtMs
        if (ageMs !in 0L..JUMP_CACHE_TTL_MS) return null
        if (snap.vin != vin || snap.userId != cfg.userId || snap.regionCode != cfg.regionCode) return null
        return snap
    }

    companion object {
        private const val JUMP_CACHE_TTL_MS = 4 * 60_000L
        private const val UNICOM_APP_ID = "2880b89e1e914a27a3c1957522ee9827"
        private const val UNICOM_REQUEST_FROM = "zeekr-online-store-h5"
        private const val UNICOM_SM4_KEY_HEX = "283f3cf2a8f94a62ae88ed5132497766"
        private const val UNICOM_STORE_PATH = "/zeekr-online-store-h5/"
        private const val LONG_TERM_SENTINEL = "9999-12-31"

        private val SIZE_REGEX = Regex("""^\s*([0-9]+(?:\.[0-9]+)?)\s*(TB|GB|MB|KB|B)?\s*$""", RegexOption.IGNORE_CASE)
        private val AUTH_LINK_REGEX = Regex("""(?:https://[A-Za-z0-9.-]+(?::\d+)?)?/zeekr-online-store-h5/#/home\?auth=[0-9a-fA-F]+""")

        internal fun isUnicomHost(host: String): Boolean =
            host.equals("cu-sc.com", ignoreCase = true) || host.endsWith(".cu-sc.com", ignoreCase = true)

        /** True only for Latin America / Mexico accounts (`LA` + `MX`). */
        fun isRechargeSupported(regionCode: String, countryCode: String): Boolean =
            regionCode.trim().equals("LA", ignoreCase = true) &&
                countryCode.trim().equals("MX", ignoreCase = true)

        fun isRechargeSupported(cfg: SecretsConfig): Boolean =
            isRechargeSupported(cfg.regionCode, cfg.countryCode)

        /**
         * Adaptive connectivity data formatter:
         * - Strictly `< 1 GB` (`< 1024 MB`) → formatted in **MB** (e.g. `289.7 MB`, `307.2 MB`, `0 MB`).
         * - `>= 1 GB` → formatted in **GB** with up to 2 decimal places (e.g. `2.72 GB`, `3 GB`).
         */
        fun formatDataAmountMb(mb: Double): String {
            val safe = if (mb.isFinite() && mb >= 0.0) mb else 0.0
            val symbols = DecimalFormatSymbols(Locale.US)
            return if (safe < 1024.0) {
                val df = DecimalFormat("0.#", symbols)
                "${df.format(safe)} MB"
            } else {
                val df = DecimalFormat("0.##", symbols)
                "${df.format(safe / 1024.0)} GB"
            }
        }

        /** Parses strings like `"289.69MB"`, `"2.72GB"`, `"3GB"`, `"512KB"` into megabytes. */
        internal fun parseDataSizeMb(raw: String?): Double? {
            if (raw.isNullOrBlank()) return null
            val match = SIZE_REGEX.matchEntire(raw) ?: return null
            val num = match.groupValues[1].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
            return when (match.groupValues[2].uppercase(Locale.US)) {
                "TB" -> num * 1024.0 * 1024.0
                "GB" -> num * 1024.0
                "MB", "" -> num
                "KB" -> num / 1024.0
                "B" -> num / (1024.0 * 1024.0)
                else -> null
            }
        }

        /**
         * Extracts the portal URL from `trafficMall/getJumpInfo` `data`, tolerating both the
         * standard object shape (`{"jumpUrl": "..."}`, or `url` / `h5Url`) and a bare string.
         */
        internal fun extractJumpUrl(data: JsonElement?): String? = when (data) {
            is JsonPrimitive -> data.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            is JsonObject -> listOf("jumpUrl", "url", "h5Url", "redirectUrl")
                .firstNotNullOfOrNull { key ->
                    (data[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                }
            else -> null
        }

        /**
         * Validates that the handoff URL is strictly `https://` with no embedded credentials.
         * Explicitly allows non-443 HTTPS ports (e.g. China Unicom LATAM `:18100`).
         */
        internal fun validateJumpUrl(raw: String): SimStoreJumpInfo? {
            val url = raw.trim().toHttpUrlOrNull() ?: return null
            if (!url.isHttps) return null
            if (url.host.isBlank()) return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            return SimStoreJumpInfo(
                jumpUrl = url.toString(),
                host = url.host,
                port = url.port,
            )
        }

        /**
         * Parses a China Unicom LATAM `jumpUrl` (strictly HTTPS on a `cu-sc.com` host):
         * 1. Post-redirect H5 URL (`.../zeekr-online-store-h5/#/home?auth=<SM4_HEX>`) — decrypts
         *    `auth` via SM4-ECB (`isPreRedirect = false`).
         * 2. Pre-redirect handoff URL (`.../oversea-online-store-h5/index?iccid=...&shopNo=...&token=...`)
         *    — extracts plaintext `token` & `iccid` directly (`isPreRedirect = true`).
         */
        internal fun parseUnicomSession(jumpUrl: String): UnicomSession? {
            val url = jumpUrl.trim().toHttpUrlOrNull() ?: return null
            if (!url.isHttps || !isUnicomHost(url.host)) return null

            val portPart = if (url.port == 443) "" else ":${url.port}"

            // Case 1: post-redirect SM4-encrypted auth parameter (in fragment or query).
            val authHex = extractAuthParam(url.queryParameter("auth"), url.fragment)
            if (authHex != null) {
                val decrypted = decryptSm4EcbHex(authHex, UNICOM_SM4_KEY_HEX) ?: return null
                val decoded = runCatching { URLDecoder.decode(decrypted, "UTF-8") }.getOrDefault(decrypted)
                val params = decoded.split("&").mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) null
                    else pair.substring(0, idx) to pair.substring(idx + 1)
                }.toMap()
                val token = params["token"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val iccid = params["iccid"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val shopNo = params["shopNo"]?.trim()?.takeIf { it.isNotEmpty() }
                val basePath = url.encodedPath.let { p -> if (p.endsWith("/")) p else "$p/" }
                val apiBase = "https://${url.host}$portPart${basePath}api/"
                return UnicomSession(
                    apiBaseUrl = apiBase,
                    token = token,
                    iccid = iccid,
                    shopNo = shopNo,
                    isPreRedirect = false,
                )
            }

            // Case 2: pre-redirect handoff URL carrying plaintext token + iccid query params.
            val directToken = url.queryParameter("token")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val directIccid = url.queryParameter("iccid")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val directShopNo = url.queryParameter("shopNo")?.trim()?.takeIf { it.isNotEmpty() }
            val apiBase = "https://${url.host}$portPart${UNICOM_STORE_PATH}api/"
            return UnicomSession(
                apiBaseUrl = apiBase,
                token = directToken,
                iccid = directIccid,
                shopNo = directShopNo,
                isPreRedirect = true,
            )
        }

        internal fun extractAuthParam(queryAuth: String?, fragment: String?): String? {
            if (!queryAuth.isNullOrBlank()) return queryAuth.trim()
            val fragQuery = fragment?.substringAfter("?", missingDelimiterValue = "") ?: return null
            if (fragQuery.isBlank()) return null
            return fragQuery.split("&").firstNotNullOfOrNull { part ->
                val idx = part.indexOf('=')
                if (idx > 0 && part.substring(0, idx) == "auth") {
                    part.substring(idx + 1).trim().takeIf { it.isNotEmpty() }
                } else null
            }
        }

        /** Decrypts a hex-encoded SM4-ECB (PKCS7-padded) payload using BouncyCastle's [SM4Engine]. */
        internal fun decryptSm4EcbHex(cipherHex: String, keyHex: String): String? {
            val cipherBytes = hexToBytes(cipherHex) ?: return null
            val keyBytes = hexToBytes(keyHex) ?: return null
            if (keyBytes.size != 16 || cipherBytes.isEmpty() || cipherBytes.size % 16 != 0) return null
            return runCatching {
                val cipher = PaddedBufferedBlockCipher(SM4Engine(), PKCS7Padding())
                cipher.init(false, KeyParameter(keyBytes))
                val out = ByteArray(cipher.getOutputSize(cipherBytes.size))
                val n1 = cipher.processBytes(cipherBytes, 0, cipherBytes.size, out, 0)
                val n2 = cipher.doFinal(out, n1)
                String(out, 0, n1 + n2, Charsets.UTF_8)
            }.getOrNull()
        }

        internal fun encryptSm4EcbHex(plaintext: String, keyHex: String): String? {
            val keyBytes = hexToBytes(keyHex) ?: return null
            if (keyBytes.size != 16) return null
            val plainBytes = plaintext.toByteArray(Charsets.UTF_8)
            return runCatching {
                val cipher = PaddedBufferedBlockCipher(SM4Engine(), PKCS7Padding())
                cipher.init(true, KeyParameter(keyBytes))
                val out = ByteArray(cipher.getOutputSize(plainBytes.size))
                val n1 = cipher.processBytes(plainBytes, 0, plainBytes.size, out, 0)
                val n2 = cipher.doFinal(out, n1)
                out.copyOf(n1 + n2).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }

        private fun hexToBytes(hex: String): ByteArray? {
            val clean = hex.trim()
            if (clean.length % 2 != 0) return null
            return runCatching {
                ByteArray(clean.length / 2) { i ->
                    clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
            }.getOrNull()
        }

        private fun unicomHeaders(token: String): Map<String, String> = mapOf(
            "X-Requested-With" to "XMLHttpRequest",
            "O-App-Id" to UNICOM_APP_ID,
            "O-Request-From" to UNICOM_REQUEST_FROM,
            "O-Request-Id" to UUID.randomUUID().toString(),
            "token" to token,
        )

        internal fun parseUnicomPlanList(data: JsonElement?, pending: Boolean): List<SimDataPlan> {
            val list = when (data) {
                is JsonArray -> data
                is JsonObject -> (data["list"] as? JsonArray) ?: return emptyList()
                else -> return emptyList()
            }
            return list.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val name = obj.str("goodsName")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val unlimited = obj.intVal("progressBarType") == 1
                val rawInactive = obj.str("inactiveTime")?.trim().orEmpty()
                val longTerm = rawInactive.startsWith(LONG_TERM_SENTINEL)
                val expiresOn = if (longTerm || rawInactive.length < 10) null else rawInactive.take(10)
                val rawActive = obj.str("activeTime")?.trim().orEmpty()
                val activatesOn = if (rawActive.startsWith(LONG_TERM_SENTINEL) || rawActive.length < 10) null else rawActive.take(10)
                val cycles = obj.intVal("remainPeriod")?.takeIf { it > 0 }
                val remainMb = if (unlimited) null else parseDataSizeMb(obj.str("periodDataRemain"))
                val usedMb = if (unlimited) null else parseDataSizeMb(obj.str("periodDataUsed"))
                val totalMb = if (unlimited) null else parseDataSizeMb(obj.str("periodTotalData"))
                SimDataPlan(
                    name = name,
                    remainMb = remainMb,
                    usedMb = usedMb,
                    totalMb = totalMb,
                    unlimited = unlimited,
                    expiresOn = expiresOn,
                    longTerm = longTerm,
                    remainingCycles = cycles,
                    activatesOn = activatesOn,
                    pending = pending,
                )
            }
        }

        internal fun buildBalance(
            currActive: List<SimDataPlan>,
            effective: List<SimDataPlan>,
            pending: List<SimDataPlan>,
        ): SimStoreBalance {
            // Effective (state=1) carries full metadata (inactiveTime + remainPeriod); fall back to
            // currActive or merge any currActive plan not listed in Effective.
            val mergedActive = when {
                effective.isEmpty() -> currActive
                currActive.isEmpty() -> effective
                else -> {
                    val effByName = effective.associateBy { it.name.lowercase(Locale.US) }
                    val extras = currActive.filter { it.name.lowercase(Locale.US) !in effByName }
                    effective.map { eff ->
                        val cur = currActive.firstOrNull { it.name.equals(eff.name, ignoreCase = true) }
                        if (cur != null) {
                            eff.copy(
                                remainMb = eff.remainMb ?: cur.remainMb,
                                usedMb = eff.usedMb ?: cur.usedMb,
                                totalMb = eff.totalMb ?: cur.totalMb,
                            )
                        } else eff
                    } + extras
                }
            }

            val unlimited = mergedActive.any { it.unlimited }
            val dataPlans = mergedActive.filter { !it.unlimited }
            val remainMb = dataPlans.mapNotNull { it.remainMb }.takeIf { it.isNotEmpty() }?.sum()
            val usedMb = dataPlans.mapNotNull { it.usedMb }.takeIf { it.isNotEmpty() }?.sum()
            val totalMb = dataPlans.mapNotNull { it.totalMb }.takeIf { it.isNotEmpty() }?.sum()
            val expiresOn = mergedActive.mapNotNull { it.expiresOn }.minOrNull()
            val remainingCycles = mergedActive.singleOrNull()?.remainingCycles

            return SimStoreBalance(
                remainMb = remainMb,
                usedMb = usedMb,
                totalMb = totalMb,
                unlimited = unlimited,
                expiresOn = expiresOn,
                remainingCycles = remainingCycles,
                activePlans = mergedActive,
                pendingPlans = pending,
            )
        }

        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.intVal(key: String): Int? =
            (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }
    }
}
