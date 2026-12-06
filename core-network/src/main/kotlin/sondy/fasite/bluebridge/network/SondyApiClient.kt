package sondy.fasite.bluebridge.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import sondy.fasite.bluebridge.network.dto.*
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class StoredTokens(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: String,
    val refreshExpiresAt: String,
    val userId: String,
)

interface TokenStore {
    suspend fun readTokens(): StoredTokens?
    suspend fun writeTokens(tokens: StoredTokens)
    suspend fun clearTokens()
}

/**
 * Official Sondy Cloud API v1 HTTP client.
 * - Single-flight CAS refresh rotation via Mutex (never replays consumed refresh tokens)
 * - Strict base-origin Bearer scoping (never sends Sondy token to third-party hosts)
 * - Enforces Idempotency-Key header on transactional writes
 * - Zero logging of Authorization, refreshToken, handoffCode, redemption code, or novel text
 */
class SondyApiClient(
    baseUrl: String,
    private val tokenStore: TokenStore,
    val serverClock: ServerClock = ServerClock(),
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val onSessionInvalidated: suspend () -> Unit = {},
    appVersion: String = DEFAULT_APP_VERSION,
) {
    private val userAgent = "SondyAndroid/$appVersion"
    private val normalizedBaseUrl = baseUrl.trimEnd('/')
    private val baseHttpUrl = normalizedBaseUrl.toHttpUrl()
    private val refreshMutex = Mutex()

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
        coerceInputValues = true
    }

    // --- Health & Public Endpoints ---

    suspend fun healthLive(): ApiResult<HealthLiveDto> =
        executeRawGet("/health/live", HealthLiveDto.serializer())

    suspend fun healthReady(): ApiResult<HealthReadyDto> =
        executeRawGet("/health/ready", HealthReadyDto.serializer())

    suspend fun getMeta(): ApiResult<MetaDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/meta",
            requiresAuth = false,
            serializer = MetaDto.serializer(),
        )

    suspend fun getAppConfig(versionCode: Int): ApiResult<AppConfigDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/app/config",
            query = mapOf("versionCode" to versionCode.toString()),
            requiresAuth = false,
            serializer = AppConfigDto.serializer(),
        )

    suspend fun getLatestRelease(versionCode: Int): ApiResult<LatestReleaseResponseDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/app/releases/latest",
            query = mapOf("versionCode" to versionCode.toString()),
            requiresAuth = false,
            serializer = LatestReleaseResponseDto.serializer(),
        )

    suspend fun getVoices(cursor: String? = null, limit: Int = 50): ApiResult<ListDataDto<VoiceDto>> =
        executeEnvelope(
            method = "GET",
            path = "/v1/voices",
            query = buildMap {
                put("limit", limit.coerceIn(1, 100).toString())
                if (!cursor.isNullOrBlank()) put("cursor", cursor)
            },
            requiresAuth = false,
            serializer = ListDataDto.serializer(VoiceDto.serializer()),
        )

    // --- Mobile OAuth & Session ---

    suspend fun startMobileLogin(codeChallenge: String): ApiResult<MobileLoginStartDto> =
        executeEnvelope(
            method = "POST",
            path = "/v1/auth/mobile/start",
            bodyJson = json.encodeToString(MobileLoginStartRequest(codeChallenge)),
            requiresAuth = false,
            serializer = MobileLoginStartDto.serializer(),
        )

    suspend fun exchangeMobileLogin(
        loginId: String,
        handoffCode: String,
        codeVerifier: String,
    ): ApiResult<AuthTokenDto> {
        val result = executeEnvelope(
            method = "POST",
            path = "/v1/auth/mobile/exchange",
            bodyJson = json.encodeToString(
                MobileExchangeRequest(
                    loginId = loginId,
                    handoffCode = handoffCode,
                    codeVerifier = codeVerifier,
                ),
            ),
            requiresAuth = false,
            serializer = AuthTokenDto.serializer(),
        )
        if (result is ApiResult.Success) {
            tokenStore.writeTokens(result.data.toStoredTokens())
        }
        return result
    }

    suspend fun logout(): ApiResult<LogoutResponseDto> {
        val result = executeEnvelope(
            method = "POST",
            path = "/v1/auth/logout",
            bodyJson = "{}",
            requiresAuth = true,
            allowRefreshRetry = false,
            serializer = LogoutResponseDto.serializer(),
        )
        tokenStore.clearTokens()
        return result
    }

    // --- Authenticated Account, Subscription, Quota, Announcements, Orders ---

    suspend fun getMe(): ApiResult<UserDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/me",
            requiresAuth = true,
            serializer = UserDto.serializer(),
        )

    suspend fun getAnnouncements(): ApiResult<ListDataDto<AnnouncementDto>> =
        executeEnvelope(
            method = "GET",
            path = "/v1/app/announcements",
            requiresAuth = true,
            serializer = ListDataDto.serializer(AnnouncementDto.serializer()),
        )

    suspend fun getSubscription(): ApiResult<SubscriptionDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/me/subscription",
            requiresAuth = true,
            serializer = SubscriptionDto.serializer(),
        )

    suspend fun getPlans(): ApiResult<ListDataDto<PlanOfferDto>> =
        executeEnvelope(
            method = "GET",
            path = "/v1/plans",
            requiresAuth = true,
            serializer = ListDataDto.serializer(PlanOfferDto.serializer()),
        )

    suspend fun getQuota(nextRequestUnits: Int? = null): ApiResult<QuotaDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/me/quota",
            query = buildMap {
                if (nextRequestUnits != null) put("nextRequestUnits", nextRequestUnits.toString())
            },
            requiresAuth = true,
            serializer = QuotaDto.serializer(),
        )

    suspend fun quoteOrder(
        action: SubscriptionActionType,
        targetPlan: PlanId,
    ): ApiResult<QuoteDto> =
        executeEnvelope(
            method = "POST",
            path = "/v1/orders/quote",
            bodyJson = json.encodeToString(
                QuoteRequest(action = action.apiValue, targetPlan = targetPlan.apiValue),
            ),
            requiresAuth = true,
            serializer = QuoteDto.serializer(),
        )

    suspend fun createOrder(
        quoteId: String,
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): ApiResult<OrderDto> {
        require(idempotencyKey.length in 8..200) { "Idempotency-Key must be 8..200 chars" }
        return executeEnvelope(
            method = "POST",
            path = "/v1/orders",
            bodyJson = json.encodeToString(CreateOrderRequest(quoteId)),
            requiresAuth = true,
            idempotencyKey = idempotencyKey,
            serializer = OrderDto.serializer(),
        )
    }

    suspend fun listOrders(
        status: AppOrderStatus? = null,
        limit: Int = 25,
        cursor: String? = null,
    ): ApiResult<ListDataDto<OrderDto>> =
        executeEnvelope(
            method = "GET",
            path = "/v1/orders",
            query = buildMap {
                put("limit", limit.coerceIn(1, 100).toString())
                if (status != null && status != AppOrderStatus.UNKNOWN) put("status", status.name)
                if (!cursor.isNullOrBlank()) put("cursor", cursor)
            },
            requiresAuth = true,
            serializer = ListDataDto.serializer(OrderDto.serializer()),
        )

    suspend fun getOrder(orderId: String): ApiResult<OrderDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/orders/$orderId",
            requiresAuth = true,
            serializer = OrderDto.serializer(),
        )

    suspend fun payOrderWithRedemption(
        orderId: String,
        code: String,
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): ApiResult<OrderDto> {
        require(idempotencyKey.length in 8..200) { "Idempotency-Key must be 8..200 chars" }
        return executeEnvelope(
            method = "POST",
            path = "/v1/orders/$orderId/pay/redemption",
            bodyJson = json.encodeToString(PayRedemptionRequest(code.trim())),
            requiresAuth = true,
            idempotencyKey = idempotencyKey,
            serializer = OrderDto.serializer(),
        )
    }

    suspend fun cancelOrder(
        orderId: String,
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): ApiResult<OrderDto> {
        require(idempotencyKey.length in 8..200) { "Idempotency-Key must be 8..200 chars" }
        return executeEnvelope(
            method = "POST",
            path = "/v1/orders/$orderId/cancel",
            bodyJson = "{}",
            requiresAuth = true,
            idempotencyKey = idempotencyKey,
            serializer = OrderDto.serializer(),
        )
    }

    // --- Direct-Generation Credential Leases (Content-Free Control Plane) ---

    suspend fun requestGenerationLease(
        request: LeaseRequestDto,
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): ApiResult<GenerationLeaseDto> {
        require(idempotencyKey.length in 8..200) { "Idempotency-Key must be 8..200 chars" }
        return executeEnvelope(
            method = "POST",
            path = "/v1/generation/leases",
            bodyJson = json.encodeToString(LeaseRequestDto.serializer(), request),
            requiresAuth = true,
            idempotencyKey = idempotencyKey,
            serializer = GenerationLeaseDto.serializer(),
        )
    }

    suspend fun settleGenerationLease(
        leaseId: String,
        request: LeaseSettleRequestDto,
    ): ApiResult<GenerationLeaseSettleDto> =
        executeEnvelope(
            method = "POST",
            path = "/v1/generation/leases/$leaseId/settle",
            bodyJson = json.encodeToString(LeaseSettleRequestDto.serializer(), request),
            requiresAuth = true,
            serializer = GenerationLeaseSettleDto.serializer(),
        )

    suspend fun releaseGenerationLease(
        leaseId: String,
        reason: String? = null,
    ): ApiResult<GenerationLeaseReleaseDto> =
        executeEnvelope(
            method = "POST",
            path = "/v1/generation/leases/$leaseId/release",
            bodyJson = json.encodeToString(LeaseReleaseRequestDto.serializer(), LeaseReleaseRequestDto(reason)),
            requiresAuth = true,
            serializer = GenerationLeaseReleaseDto.serializer(),
        )

    suspend fun getGenerationLease(leaseId: String): ApiResult<GenerationLeaseStatusDto> =
        executeEnvelope(
            method = "GET",
            path = "/v1/generation/leases/$leaseId",
            requiresAuth = true,
            serializer = GenerationLeaseStatusDto.serializer(),
        )

    // --- Single-flight Token Refresh ---

    suspend fun refreshSessionSingleFlight(failedAccessToken: String?): Boolean =
        refreshMutex.withLock {
            val current = tokenStore.readTokens() ?: return@withLock false
            // Another coroutine already rotated the token while we waited for the lock.
            if (failedAccessToken != null && current.accessToken != failedAccessToken) {
                return@withLock true
            }
            val refreshResult = executeEnvelope(
                method = "POST",
                path = "/v1/auth/mobile/refresh",
                bodyJson = json.encodeToString(MobileRefreshRequest(current.refreshToken)),
                requiresAuth = false,
                allowRefreshRetry = false,
                serializer = AuthTokenDto.serializer(),
            )
            when (refreshResult) {
                is ApiResult.Success -> {
                    tokenStore.writeTokens(refreshResult.data.toStoredTokens())
                    true
                }
                is ApiResult.Failure -> {
                    if (refreshResult.httpStatus == 401 || refreshResult.code == ApiErrorCode.SESSION_EXPIRED ||
                        refreshResult.code == ApiErrorCode.AUTH_REQUIRED || refreshResult.code == ApiErrorCode.ACCOUNT_BANNED
                    ) {
                        tokenStore.clearTokens()
                        onSessionInvalidated()
                    }
                    false
                }
            }
        }

    // --- Internal HTTP Execution ---

    private suspend fun <T> executeRawGet(
        path: String,
        serializer: KSerializer<T>,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        val url = buildUrl(path, emptyMap())
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val parsed = json.decodeFromString(serializer, bodyStr)
                    ApiResult.Success(parsed)
                } else {
                    parseErrorResponse(response.code, bodyStr)
                }
            }
        } catch (e: IOException) {
            ApiResult.Failure(
                httpStatus = 0,
                code = ApiErrorCode.NETWORK_ERROR,
                rawCode = "NETWORK_ERROR",
                message = "网络连接不可用",
                isNetworkError = true,
                cause = e,
            )
        } catch (e: Exception) {
            ApiResult.Failure(
                httpStatus = 0,
                code = ApiErrorCode.UNKNOWN,
                rawCode = "PARSE_ERROR",
                message = "响应解析失败",
                cause = e,
            )
        }
    }

    private suspend fun <T> executeEnvelope(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        bodyJson: String? = null,
        requiresAuth: Boolean,
        idempotencyKey: String? = null,
        allowRefreshRetry: Boolean = true,
        serializer: KSerializer<T>,
    ): ApiResult<T> {
        val tokensBefore = if (requiresAuth) tokenStore.readTokens() else null
        if (requiresAuth && tokensBefore == null) {
            return ApiResult.Failure(
                httpStatus = 401,
                code = ApiErrorCode.AUTH_REQUIRED,
                rawCode = "AUTH_REQUIRED",
                message = "尚未登录",
            )
        }

        val firstAttempt = executeSingleEnvelopeCall(
            method = method,
            path = path,
            query = query,
            bodyJson = bodyJson,
            accessToken = tokensBefore?.accessToken,
            idempotencyKey = idempotencyKey,
            serializer = serializer,
        )

        if (requiresAuth && allowRefreshRetry && firstAttempt is ApiResult.Failure &&
            firstAttempt.httpStatus == 401 &&
            (firstAttempt.code == ApiErrorCode.SESSION_EXPIRED || firstAttempt.code == ApiErrorCode.AUTH_REQUIRED)
        ) {
            val refreshed = refreshSessionSingleFlight(tokensBefore?.accessToken)
            if (refreshed) {
                val updated = tokenStore.readTokens()
                if (updated != null) {
                    return executeSingleEnvelopeCall(
                        method = method,
                        path = path,
                        query = query,
                        bodyJson = bodyJson,
                        accessToken = updated.accessToken,
                        idempotencyKey = idempotencyKey,
                        serializer = serializer,
                    )
                }
            }
        }

        return firstAttempt
    }

    private suspend fun <T> executeSingleEnvelopeCall(
        method: String,
        path: String,
        query: Map<String, String>,
        bodyJson: String?,
        accessToken: String?,
        idempotencyKey: String?,
        serializer: KSerializer<T>,
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        val url = buildUrl(path, query)
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)

        // Strict origin check: never attach Sondy Bearer token to any foreign host
        if (!accessToken.isNullOrBlank() &&
            url.host.equals(baseHttpUrl.host, ignoreCase = true) &&
            url.scheme == baseHttpUrl.scheme &&
            url.port == baseHttpUrl.port
        ) {
            builder.header("Authorization", "Bearer $accessToken")
        }

        if (!idempotencyKey.isNullOrBlank()) {
            builder.header("Idempotency-Key", idempotencyKey)
        }

        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post((bodyJson ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
            else -> throw IllegalArgumentException("Unsupported method $method")
        }

        try {
            okHttpClient.newCall(builder.build()).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val envelope = json.decodeFromString(
                        SuccessEnvelope.serializer(serializer),
                        bodyStr,
                    )
                    serverClock.syncFromIso(envelope.serverTime)
                    ApiResult.Success(
                        data = envelope.data,
                        requestId = envelope.requestId,
                        serverTime = envelope.serverTime,
                    )
                } else {
                    parseErrorResponse(response.code, bodyStr)
                }
            }
        } catch (e: IOException) {
            ApiResult.Failure(
                httpStatus = 0,
                code = ApiErrorCode.NETWORK_ERROR,
                rawCode = "NETWORK_ERROR",
                message = "网络连接不可用",
                isNetworkError = true,
                cause = e,
            )
        } catch (e: Exception) {
            ApiResult.Failure(
                httpStatus = 0,
                code = ApiErrorCode.UNKNOWN,
                rawCode = "PARSE_ERROR",
                message = "数据加载失败，请稍后重试",
                cause = e,
            )
        }
    }

    private fun parseErrorResponse(httpCode: Int, bodyStr: String): ApiResult.Failure {
        val parsed = runCatching {
            json.decodeFromString(ErrorEnvelope.serializer(), bodyStr)
        }.getOrNull()
        if (parsed != null) {
            serverClock.syncFromIso(parsed.serverTime)
            return ApiResult.Failure(
                httpStatus = httpCode,
                code = ApiErrorCode.fromRaw(parsed.error.code),
                rawCode = parsed.error.code,
                message = parsed.error.message,
                details = parsed.error.details,
                requestId = parsed.requestId,
                serverTime = parsed.serverTime,
            )
        }
        return ApiResult.Failure(
            httpStatus = httpCode,
            code = ApiErrorCode.UNKNOWN,
            rawCode = "HTTP_$httpCode",
            message = "服务暂时不可用，请稍后重试",
            details = JsonObject(emptyMap()),
        )
    }

    private fun buildUrl(path: String, query: Map<String, String>) =
        (normalizedBaseUrl + path).toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()

    private fun AuthTokenDto.toStoredTokens(): StoredTokens = StoredTokens(
        accessToken = accessToken,
        refreshToken = refreshToken,
        accessExpiresAt = accessExpiresAt,
        refreshExpiresAt = refreshExpiresAt,
        userId = user.userId,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DEFAULT_APP_VERSION = "0.1.0-foundation.2"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
