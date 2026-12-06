package sondy.fasite.bluebridge.network

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sondy.fasite.bluebridge.network.dto.*
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private class InMemoryTokenStore(initial: StoredTokens? = null) : TokenStore {
    @Volatile
    var current: StoredTokens? = initial
    override suspend fun readTokens(): StoredTokens? = current
    override suspend fun writeTokens(tokens: StoredTokens) {
        current = tokens
    }
    override suspend fun clearTokens() {
        current = null
    }
}

class SondyNetworkContractTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: InMemoryTokenStore
    private lateinit var api: SondyApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokenStore = InMemoryTokenStore()
        api = SondyApiClient(
            baseUrl = server.url("/").toString(),
            tokenStore = tokenStore,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun moneyFormatterUsesExactMinorUnits() {
        assertEquals("¥0", MoneyFormatter.formatMinorCny(0))
        assertEquals("¥5", MoneyFormatter.formatMinorCny(500))
        assertEquals("¥15", MoneyFormatter.formatMinorCny(1500))
        assertEquals("¥25", MoneyFormatter.formatMinorCny(2500))
        assertEquals("¥12.5", MoneyFormatter.formatMinorCny(1250))
        assertEquals("¥12.05", MoneyFormatter.formatMinorCny(1205))
        assertEquals("免费", MoneyFormatter.formatMonthlyCny(0))
        assertEquals("¥15 / 月", MoneyFormatter.formatMonthlyCny(1500))
    }

    @Test
    fun pkceMatchesRfc7636VectorAndValidatesLength() {
        val pair = PkceGenerator.generate()
        assertTrue(pair.codeVerifier.length in 43..128)
        assertEquals(PkceGenerator.computeS256Challenge(pair.codeVerifier), pair.codeChallenge)

        // RFC 7636 Appendix B test vector
        val vector = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            PkceGenerator.computeS256Challenge(vector),
        )
    }

    @Test
    fun appLinkParserStrictlyEnforcesHttpsHostPathAndLoginId() {
        val ok = AppLinkCallbackParser.parse(
            rawUri = "https://sondy.fasite.cc/app/auth/callback?loginId=log_1&handoffCode=ho_abc",
            expectedHost = "sondy.fasite.cc",
            expectedPath = "/app/auth/callback",
            pendingLoginId = "log_1",
        )
        assertEquals(AppLinkCallbackResult.Success("log_1", "ho_abc"), ok)

        val failed = AppLinkCallbackParser.parse(
            rawUri = "https://sondy.fasite.cc/app/auth/callback?sondy_error=oauth_failed",
            expectedHost = "sondy.fasite.cc",
            expectedPath = "/app/auth/callback",
            pendingLoginId = "log_1",
        )
        assertEquals(AppLinkCallbackResult.OAuthFailed("oauth_failed"), failed)

        val customScheme = AppLinkCallbackParser.parse(
            rawUri = "sondy://app/auth/callback?loginId=log_1&handoffCode=ho_abc",
            expectedHost = "sondy.fasite.cc",
            expectedPath = "/app/auth/callback",
            pendingLoginId = "log_1",
        )
        assertTrue(customScheme is AppLinkCallbackResult.Rejected)

        val wrongLogin = AppLinkCallbackParser.parse(
            rawUri = "https://sondy.fasite.cc/app/auth/callback?loginId=other&handoffCode=ho_abc",
            expectedHost = "sondy.fasite.cc",
            expectedPath = "/app/auth/callback",
            pendingLoginId = "log_1",
        )
        assertTrue(wrongLogin is AppLinkCallbackResult.Rejected)

        val wrongHost = AppLinkCallbackParser.parse(
            rawUri = "https://evil.example/app/auth/callback?loginId=log_1&handoffCode=ho_abc",
            expectedHost = "sondy.fasite.cc",
            expectedPath = "/app/auth/callback",
            pendingLoginId = "log_1",
        )
        assertTrue(wrongHost is AppLinkCallbackResult.Rejected)
    }

    @Test
    fun parsesEnvelopeToleratesUnknownFieldsAndDegradesUnknownEnumsSafely() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "plan": "future_ultra",
                    "status": "MYSTERY_STATE",
                    "periodStart": null,
                    "periodEnd": null,
                    "validUntil": null,
                    "revision": 7,
                    "entitlements": {"builtinLlm": true, "builtinTts": false, "customLlm": false, "customTts": false, "extraField": 123},
                    "availableActions": [{"action": "future_action", "targetPlan": "go"}],
                    "unknownTopField": "ignored"
                  },
                  "requestId": "req_123",
                  "serverTime": "2026-12-05T08:30:00.000Z"
                }
                """.trimIndent(),
            ),
        )
        tokenStore.current = StoredTokens("at_1", "rt_1", "2026-12-05T09:00:00Z", "2027-01-05T09:00:00Z", "u_1")
        val res = api.getSubscription()
        assertTrue(res is ApiResult.Success)
        val sub = (res as ApiResult.Success).data
        assertEquals(PlanId.UNKNOWN, sub.parsedPlan)
        assertEquals(SubscriptionStatus.UNKNOWN, sub.parsedStatus)
        assertEquals(SubscriptionActionType.UNKNOWN, sub.availableActions.first().parsedAction)
        assertEquals("req_123", res.requestId)
    }

    @Test
    fun errorEnvelopeParsesAllCodesAndDetails() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(429).setBody(
                """
                {
                  "error": {
                    "code": "QUOTA_EXHAUSTED",
                    "message": "五小时额度已用完",
                    "details": {"blockedWindows": ["rolling_5h"], "nextRecoveryAt": null}
                  },
                  "requestId": "req_err_1",
                  "serverTime": "2026-12-05T08:35:00.000Z"
                }
                """.trimIndent(),
            ),
        )
        tokenStore.current = StoredTokens("at_1", "rt_1", "2026-12-05T09:00:00Z", "2027-01-05T09:00:00Z", "u_1")
        val res = api.getQuota()
        assertTrue(res is ApiResult.Failure)
        val fail = res as ApiResult.Failure
        assertEquals(429, fail.httpStatus)
        assertEquals(ApiErrorCode.QUOTA_EXHAUSTED, fail.code)
        assertEquals("req_err_1", fail.requestId)
    }

    @Test
    fun concurrent401RequestsUseSingleFlightRefreshOnce() = runTest {
        val refreshCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/v1/auth/mobile/refresh" -> {
                        val n = refreshCount.incrementAndGet()
                        Thread.sleep(60)
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "data": {
                                "accessToken": "at_new_$n",
                                "refreshToken": "rt_new_$n",
                                "accessExpiresAt": "2026-12-05T10:00:00Z",
                                "refreshExpiresAt": "2027-01-05T10:00:00Z",
                                "user": {"userId":"u_1","githubId":"100","githubLogin":"alice","avatarUrl":null,"status":"ACTIVE","createdAt":"2026-01-01T00:00:00Z"}
                              },
                              "requestId": "req_ref_$n",
                              "serverTime": "2026-12-05T08:40:00Z"
                            }
                            """.trimIndent(),
                        )
                    }
                    "/v1/me" -> {
                        val auth = request.getHeader("Authorization")
                        if (auth == "Bearer at_old") {
                            MockResponse().setResponseCode(401).setBody(
                                """{"error":{"code":"SESSION_EXPIRED","message":"expired","details":{}},"requestId":"req_401","serverTime":"2026-12-05T08:40:00Z"}""",
                            )
                        } else if (auth == "Bearer at_new_1") {
                            MockResponse().setResponseCode(200).setBody(
                                """{"data":{"userId":"u_1","githubId":"100","githubLogin":"alice","avatarUrl":null,"status":"ACTIVE","createdAt":"2026-01-01T00:00:00Z"},"requestId":"req_ok","serverTime":"2026-12-05T08:40:01Z"}""",
                            )
                        } else {
                            MockResponse().setResponseCode(401).setBody("{}")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        tokenStore.current = StoredTokens("at_old", "rt_old", "2026-12-05T08:00:00Z", "2027-01-05T08:00:00Z", "u_1")

        val results = (1..5).map { async { api.getMe() } }.awaitAll()
        assertEquals(1, refreshCount.get())
        assertTrue(results.all { it is ApiResult.Success && it.data.githubLogin == "alice" })
        assertEquals("rt_new_1", tokenStore.current?.refreshToken)
    }

    @Test
    fun orderWriteEndpointsSendIdempotencyKeyHeader() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(201).setBody(
                """
                {
                  "data": {
                    "orderId": "ord_1",
                    "action": "purchase",
                    "targetPlan": "go",
                    "amountMinor": 500,
                    "currency": "CNY",
                    "status": "PENDING_PAYMENT",
                    "createdAt": "2026-12-05T08:00:00Z",
                    "expiresAt": "2026-12-05T08:10:00Z",
                    "paidAt": null,
                    "completedAt": null,
                    "quoteSnapshot": {},
                    "subscriptionRevision": 1,
                    "paymentMethod": "redemption_code",
                    "fulfillmentErrorCode": null
                  },
                  "requestId": "req_ord",
                  "serverTime": "2026-12-05T08:00:00Z"
                }
                """.trimIndent(),
            ),
        )
        tokenStore.current = StoredTokens("at_1", "rt_1", "2026-12-05T09:00:00Z", "2027-01-05T09:00:00Z", "u_1")
        val res = api.createOrder(quoteId = "q_1", idempotencyKey = "idem-order-12345678")
        assertTrue(res is ApiResult.Success)
        val recorded = server.takeRequest()
        assertEquals("idem-order-12345678", recorded.getHeader("Idempotency-Key"))
        assertEquals("Bearer at_1", recorded.getHeader("Authorization"))
    }

    @Test
    fun customModelTesterBlocksRedirectsAndNonHttpsRemoteUrls() = runTest {
        val tester = CustomModelConnectionTester()
        assertFalse(tester.validateBaseUrl("http://api.example.com/v1") == null)
        assertNull(tester.validateBaseUrl("https://api.example.com/v1"))
        assertNull(tester.validateBaseUrl("http://127.0.0.1:11434/v1"))

        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "https://attacker.example/steal"))
        val redirectRes = tester.testConnection(
            kind = CustomModelKind.LLM,
            baseUrl = server.url("/v1").toString(),
            modelName = "test-model",
            adapter = "openai",
            apiKey = "sk-secret",
            allowHttpOverride = true,
        )
        assertFalse(redirectRes.success)
        assertEquals(302, redirectRes.httpStatus)
    }

    @Test
    fun openapiContractSnapshotContainsAllAppEndpoints() {
        val candidates = listOf(
            File("../contracts/cloud/openapi.json"),
            File("contracts/cloud/openapi.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
        assertTrue("openapi.json contract must exist in repository", file != null)
        val root = Json.parseToJsonElement(file!!.readText()).jsonObject
        val paths = root["paths"]!!.jsonObject.keys
        assertEquals(104, paths.size)

        val requiredAppPaths = listOf(
            "/health/live",
            "/health/ready",
            "/v1/meta",
            "/v1/app/config",
            "/v1/app/releases/latest",
            "/v1/app/announcements",
            "/v1/auth/mobile/start",
            "/v1/auth/github/callback",
            "/v1/auth/mobile/exchange",
            "/v1/auth/mobile/refresh",
            "/v1/auth/logout",
            "/v1/me",
            "/v1/me/subscription",
            "/v1/plans",
            "/v1/me/quota",
            "/v1/voices",
            "/v1/orders/quote",
            "/v1/orders",
            "/v1/orders/{id}",
            "/v1/orders/{id}/pay/redemption",
            "/v1/orders/{id}/cancel",
            "/v1/generation/llm",
            "/v1/generation/tts",
            "/v1/generation/requests/{requestId}",
            "/v1/generation/leases",
            "/v1/generation/leases/{leaseId}",
            "/v1/generation/leases/{leaseId}/settle",
            "/v1/generation/leases/{leaseId}/release",
        )
        requiredAppPaths.forEach { p ->
            assertTrue("Missing contract path $p", paths.contains(p))
        }
    }

    @Test
    fun refreshFailure401ClearsTokensAndTriggersInvalidationCallback() = runTest {
        val invalidated = AtomicInteger(0)
        val client = SondyApiClient(
            baseUrl = server.url("/").toString(),
            tokenStore = tokenStore,
            onSessionInvalidated = { invalidated.incrementAndGet() },
            appVersion = "0.1.0-foundation.2",
        )
        tokenStore.current = StoredTokens("at_stale", "rt_replayed", "2026-12-05T08:00:00Z", "2027-01-05T08:00:00Z", "u_1")
        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """{"error":{"code":"SESSION_EXPIRED","message":"expired","details":{}},"requestId":"req_1","serverTime":"2026-12-05T08:40:00Z"}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """{"error":{"code":"SESSION_EXPIRED","message":"family revoked","details":{}},"requestId":"req_2","serverTime":"2026-12-05T08:40:01Z"}""",
            ),
        )
        val res = client.getMe()
        assertTrue(res is ApiResult.Failure)
        assertNull(tokenStore.current)
        assertEquals(1, invalidated.get())
        val firstReq = server.takeRequest()
        assertEquals("SondyAndroid/0.1.0-foundation.2", firstReq.getHeader("User-Agent"))
    }

    @Test
    fun accountBannedErrorIsParsedDistinctlyWithoutClearingLocalData() = runTest {
        tokenStore.current = StoredTokens("at_1", "rt_1", "2026-12-05T09:00:00Z", "2027-01-05T09:00:00Z", "u_1")
        server.enqueue(
            MockResponse().setResponseCode(403).setBody(
                """{"error":{"code":"ACCOUNT_BANNED","message":"账号已被限制","details":{}},"requestId":"req_ban","serverTime":"2026-12-05T08:45:00Z"}""",
            ),
        )
        val res = api.getMe()
        assertTrue(res is ApiResult.Failure)
        val fail = res as ApiResult.Failure
        assertEquals(403, fail.httpStatus)
        assertEquals(ApiErrorCode.ACCOUNT_BANNED, fail.code)
        assertNotNull(tokenStore.current)
    }

    @Test
    fun payOrderWithRedemptionParsesQuoteStaleAndSendsIdempotencyKey() = runTest {
        tokenStore.current = StoredTokens("at_1", "rt_1", "2026-12-05T09:00:00Z", "2027-01-05T09:00:00Z", "u_1")
        server.enqueue(
            MockResponse().setResponseCode(409).setBody(
                """{"error":{"code":"QUOTE_STALE","message":"订阅状态已变化，请重新报价后再支付","details":{"expectedRevision":1,"actualRevision":2}},"requestId":"req_stale","serverTime":"2026-12-05T12:00:00Z"}""",
            ),
        )
        val res = api.payOrderWithRedemption(
            orderId = "ord_123",
            code = "ABCD-EFGH-1234",
            idempotencyKey = "idem-pay-12345678",
        )
        assertTrue(res is ApiResult.Failure)
        val fail = res as ApiResult.Failure
        assertEquals(409, fail.httpStatus)
        assertEquals(ApiErrorCode.QUOTE_STALE, fail.code)
        val req = server.takeRequest()
        assertEquals("/v1/orders/ord_123/pay/redemption", req.path)
        assertEquals("idem-pay-12345678", req.getHeader("Idempotency-Key"))
    }

    @Test
    fun generationLeaseLifecycleEndpointsSendIdempotencyAndParseEnvelopes() = runTest {
        tokenStore.current = StoredTokens("at_1", "rt_1", "2026-12-06T09:00:00Z", "2027-01-06T09:00:00Z", "u_1")
        server.enqueue(
            MockResponse().setResponseCode(201).setBody(
                """
                {
                  "data": {
                    "leaseId": "lse_abc123",
                    "providerKind": "llm",
                    "provider": "deepseek",
                    "model": "deepseek-flash",
                    "baseUrl": "https://api.deepseek.com/v1/chat/completions",
                    "configVersion": 3,
                    "modelRevision": 2,
                    "meteringVersion": "metering-v1",
                    "priceVersion": "price-v1",
                    "expiresAt": "2026-12-06T10:05:00Z",
                    "reservedUnits": 500,
                    "replay": false,
                    "budget": {"maxUnits": 500, "maxConcurrency": 2, "timeoutMs": 60000},
                    "encryptedEnvelope": {
                      "algorithm": "RSA-OAEP-SHA256+AES-256-GCM",
                      "wrappedKey": "wk",
                      "iv": "iv12",
                      "ciphertext": "ct",
                      "aad": "sondy-lease-v1|u_1|s_1|lse_abc123|llm|2026-12-06T10:05:00Z"
                    }
                  },
                  "requestId": "req_lse",
                  "serverTime": "2026-12-06T10:00:00Z"
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "leaseId": "lse_abc123",
                    "status": "SETTLED",
                    "replay": false,
                    "usageSource": "client_reported",
                    "settledUnits": 380,
                    "releasedUnits": 120,
                    "estimatedCostMicrominor": 12000,
                    "quota": {"plan": "go", "policyVersion": "pv_go_1", "windows": []}
                  },
                  "requestId": "req_settle",
                  "serverTime": "2026-12-06T10:00:05Z"
                }
                """.trimIndent(),
            ),
        )

        val leaseRes = api.requestGenerationLease(
            request = sondy.fasite.bluebridge.network.dto.LeaseRequestDto(
                providerKind = "llm",
                estimatedUnits = 500,
                clientPublicKeySpkiBase64 = "A".repeat(120),
            ),
            idempotencyKey = "idem-lease-12345678",
        )
        assertTrue(leaseRes is ApiResult.Success)
        assertEquals("lse_abc123", (leaseRes as ApiResult.Success).data.leaseId)
        val r1 = server.takeRequest()
        assertEquals("/v1/generation/leases", r1.path)
        assertEquals("idem-lease-12345678", r1.getHeader("Idempotency-Key"))

        val settleRes = api.settleGenerationLease(
            leaseId = "lse_abc123",
            request = sondy.fasite.bluebridge.network.dto.LeaseSettleRequestDto(
                status = "success",
                durationMs = 1200,
                usage = sondy.fasite.bluebridge.network.dto.LeaseUsageReportDto(
                    inputTokens = 200,
                    outputTokens = 60,
                ),
            ),
        )
        assertTrue(settleRes is ApiResult.Success)
        assertEquals(380, (settleRes as ApiResult.Success).data.settledUnits)
    }
}
