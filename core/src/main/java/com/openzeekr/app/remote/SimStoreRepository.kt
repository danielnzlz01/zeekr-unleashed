package com.openzeekr.app.remote

import com.openzeekr.app.config.ConfigStore
import com.openzeekr.app.config.SecretsConfig
import com.openzeekr.app.net.ApiClient
import com.openzeekr.app.net.VehicleRequest
import com.openzeekr.app.util.Logx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import retrofit2.HttpException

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
 * Fetches a fresh, signed eSIM data-recharge portal URL (`trafficMall/getJumpInfo`) for opening
 * in the phone's default browser.
 *
 * Currently gated to Latin America / Mexico (`LA` + `MX`, China Unicom LATAM portal
 * `https://tms-latam.cu-sc.com:18100/`) so untested regions are not exposed to region-specific
 * store flows.
 */
class SimStoreRepository(
    private val store: ConfigStore,
    private val client: ApiClient,
) {
    /**
     * Requests a fresh authenticated handoff URL from Zeekr's `/overseas-app/trafficMall/getJumpInfo`
     * gateway. Never logs tokens, ICCIDs, or query values — only stripped `host`, `port`, `path`,
     * and query key names for diagnostics.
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

    companion object {
        /** True only for Latin America / Mexico accounts (`LA` + `MX`). */
        fun isRechargeSupported(regionCode: String, countryCode: String): Boolean =
            regionCode.trim().equals("LA", ignoreCase = true) &&
                countryCode.trim().equals("MX", ignoreCase = true)

        fun isRechargeSupported(cfg: SecretsConfig): Boolean =
            isRechargeSupported(cfg.regionCode, cfg.countryCode)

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
    }
}
