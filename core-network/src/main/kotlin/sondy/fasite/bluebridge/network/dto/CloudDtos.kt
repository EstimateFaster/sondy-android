package sondy.fasite.bluebridge.network.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class SuccessEnvelope<T>(
    val data: T,
    val requestId: String = "",
    val serverTime: String = "",
)

@Serializable
data class ErrorEnvelope(
    val error: ApiErrorBody,
    val requestId: String = "",
    val serverTime: String = "",
)

@Serializable
data class ApiErrorBody(
    val code: String = "UNKNOWN",
    val message: String = "",
    val details: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class ListDataDto<T>(
    val items: List<T> = emptyList(),
    val nextCursor: String? = null,
)

enum class ApiErrorCode {
    VALIDATION_ERROR,
    AUTH_REQUIRED,
    SESSION_EXPIRED,
    FORBIDDEN,
    OWNER_REQUIRED,
    ACCOUNT_BANNED,
    ENTITLEMENT_REQUIRED,
    NOT_FOUND,
    REVISION_CONFLICT,
    IDEMPOTENCY_CONFLICT,
    INVALID_ORDER_STATE,
    QUOTE_EXPIRED,
    QUOTE_STALE,
    PLAN_NOT_AVAILABLE,
    REDEMPTION_INVALID,
    FULFILLMENT_PENDING,
    QUOTA_EXHAUSTED,
    PROVIDER_RATE_LIMITED,
    RATE_LIMITED,
    FEATURE_DISABLED,
    MAINTENANCE,
    PROVIDER_ERROR,
    SERVICE_UNAVAILABLE,
    INTERNAL_ERROR,
    NETWORK_ERROR,
    UNKNOWN,
    ;

    companion object {
        fun fromRaw(raw: String?): ApiErrorCode =
            entries.firstOrNull { it.name == raw } ?: UNKNOWN
    }
}

enum class PlanId(val apiValue: String, val displayName: String, val rank: Int) {
    FREE("free", "Free", 0),
    GO("go", "Go", 1),
    PLUS("plus", "Plus", 2),
    PRO("pro", "Pro", 3),
    UNKNOWN("unknown", "未知", -1),
    ;

    companion object {
        fun fromApi(raw: String?): PlanId =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class SubscriptionStatus {
    FREE,
    ACTIVE,
    REVOKED,
    UNKNOWN,
    ;

    companion object {
        fun fromApi(raw: String?): SubscriptionStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class SubscriptionActionType(val apiValue: String, val displayLabel: String) {
    PURCHASE("purchase", "订阅"),
    RENEW("renew", "续费"),
    UPGRADE("upgrade", "升级"),
    UNKNOWN("unknown", "未知"),
    ;

    companion object {
        fun fromApi(raw: String?): SubscriptionActionType =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class AppOrderStatus(val displayLabel: String) {
    PENDING_PAYMENT("待支付"),
    PAYMENT_VERIFYING("支付确认中"),
    PAID_PENDING_FULFILLMENT("权益开通中"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    EXPIRED("已过期"),
    FULFILLMENT_ERROR("开通异常"),
    UNKNOWN("状态未知"),
    ;

    companion object {
        fun fromApi(raw: String?): AppOrderStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class QuotaWindowKind(val apiValue: String, val displayLabel: String) {
    ROLLING_5H("rolling_5h", "五小时"),
    WEEK("week", "每周"),
    MONTH("month", "每月"),
    UNKNOWN("unknown", "使用"),
    ;

    companion object {
        fun fromApi(raw: String?): QuotaWindowKind =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class UserStatus {
    ACTIVE,
    BANNED,
    UNKNOWN,
    ;

    companion object {
        fun fromApi(raw: String?): UserStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

@Serializable
data class HealthLiveDto(
    val status: String = "",
    val serviceVersion: String = "",
    val environment: String = "",
    val serverTime: String = "",
)

@Serializable
data class HealthReadyDto(
    val status: String = "",
    val environment: String = "",
    val serviceVersion: String = "",
    val checks: Map<String, String> = emptyMap(),
)

@Serializable
data class MetaFeaturesDto(
    val commerceEnabled: Boolean = false,
    val builtinGenerationEnabled: Boolean = false,
    val customLlmEnabled: Boolean = false,
    val customTtsEnabled: Boolean = false,
    val ownerAuthConfigured: Boolean = false,
)

@Serializable
data class MetaDto(
    val apiVersion: String = "v1",
    val serviceVersion: String = "",
    val environment: String = "",
    val serverTime: String = "",
    val features: MetaFeaturesDto = MetaFeaturesDto(),
)

@Serializable
data class MaintenanceDto(
    val global: Boolean = false,
    val llm: Boolean = false,
    val tts: Boolean = false,
    val purchase: Boolean = false,
    val note: String = "",
)

@Serializable
data class DefaultModelsDto(
    val llm: String = "",
    val tts: String = "",
)

@Serializable
data class AppConfigDto(
    val configVersion: Int = 0,
    val features: Map<String, JsonPrimitive> = emptyMap(),
    val maintenance: MaintenanceDto = MaintenanceDto(),
    val defaultModels: DefaultModelsDto = DefaultModelsDto(),
    val defaultVoicePolicy: String = "auto_match",
    val maintenanceNotice: String = "",
) {
    fun featureBool(key: String, default: Boolean = false): Boolean =
        features[key]?.booleanOrNull ?: default

    fun featureInt(key: String, default: Int = 0): Int =
        features[key]?.intOrNull ?: default
}

@Serializable
data class ReleaseDto(
    val versionName: String,
    val versionCode: Int,
    val minSupportedVersionCode: Int,
    val downloadUrl: String,
    val releaseNotes: List<String> = emptyList(),
    val publishedAt: String = "",
)

@Serializable
data class LatestReleaseResponseDto(
    val release: ReleaseDto? = null,
    val updateRequired: Boolean = false,
)

@Serializable
data class AnnouncementDto(
    val id: String,
    val title: String,
    val body: String,
    val startAt: String = "",
    val endAt: String = "",
    val targetPlans: JsonElement? = null,
) {
    fun appliesToAll(): Boolean =
        targetPlans is JsonPrimitive && targetPlans.contentOrNull == "all"

    fun targetPlanIds(): List<PlanId> = when (targetPlans) {
        is JsonArray -> targetPlans.map { PlanId.fromApi(it.jsonPrimitive.contentOrNull) }
        else -> emptyList()
    }
}

@Serializable
data class MobileLoginStartRequest(
    val codeChallenge: String,
)

@Serializable
data class MobileLoginStartDto(
    val loginId: String,
    val authorizationUrl: String,
    val expiresAt: String,
)

@Serializable
data class MobileExchangeRequest(
    val loginId: String,
    val handoffCode: String,
    val codeVerifier: String,
)

@Serializable
data class MobileRefreshRequest(
    val refreshToken: String,
)

@Serializable
data class UserDto(
    val userId: String,
    val githubId: String,
    val githubLogin: String,
    val avatarUrl: String? = null,
    val status: String = "UNKNOWN",
    val createdAt: String = "",
) {
    val parsedStatus: UserStatus get() = UserStatus.fromApi(status)
}

@Serializable
data class AuthTokenDto(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: String,
    val refreshExpiresAt: String,
    val user: UserDto,
)

@Serializable
data class LogoutResponseDto(
    val revoked: Boolean = false,
)

@Serializable
data class EntitlementsDto(
    val builtinLlm: Boolean = false,
    val builtinTts: Boolean = false,
    val customLlm: Boolean = false,
    val customTts: Boolean = false,
) {
    val canUseCustomModels: Boolean get() = customLlm || customTts
}

@Serializable
data class AvailableActionDto(
    val action: String,
    val targetPlan: String,
) {
    val parsedAction: SubscriptionActionType get() = SubscriptionActionType.fromApi(action)
    val parsedTargetPlan: PlanId get() = PlanId.fromApi(targetPlan)
}

@Serializable
data class SubscriptionDto(
    val plan: String = "free",
    val status: String = "UNKNOWN",
    val periodStart: String? = null,
    val periodEnd: String? = null,
    val validUntil: String? = null,
    val revision: Int = 0,
    val entitlements: EntitlementsDto = EntitlementsDto(),
    val availableActions: List<AvailableActionDto> = emptyList(),
) {
    val parsedPlan: PlanId get() = PlanId.fromApi(plan)
    val parsedStatus: SubscriptionStatus get() = SubscriptionStatus.fromApi(status)
}

@Serializable
data class PlanOfferDto(
    val plan: String,
    val action: String,
    val monthlyPriceMinor: Long,
    val currency: String = "CNY",
    val entitlementSummary: EntitlementsDto = EntitlementsDto(),
    val planVersion: String = "",
) {
    val parsedPlan: PlanId get() = PlanId.fromApi(plan)
    val parsedAction: SubscriptionActionType get() = SubscriptionActionType.fromApi(action)
}

@Serializable
data class QuoteRequest(
    val action: String,
    val targetPlan: String,
)

@Serializable
data class QuoteDto(
    val quoteId: String,
    val action: String,
    val targetPlan: String,
    val fromPlan: String,
    val amountMinor: Long,
    val currency: String = "CNY",
    val planVersion: String = "",
    val subscriptionRevision: Int = 0,
    val periodStart: String = "",
    val periodEnd: String = "",
    val expiresAt: String = "",
) {
    val parsedAction: SubscriptionActionType get() = SubscriptionActionType.fromApi(action)
    val parsedTargetPlan: PlanId get() = PlanId.fromApi(targetPlan)
    val parsedFromPlan: PlanId get() = PlanId.fromApi(fromPlan)
}

@Serializable
data class CreateOrderRequest(
    val quoteId: String,
)

@Serializable
data class PayRedemptionRequest(
    val code: String,
)

@Serializable
data class OrderDto(
    val orderId: String,
    val action: String,
    val targetPlan: String,
    val amountMinor: Long,
    val currency: String = "CNY",
    val status: String = "UNKNOWN",
    val createdAt: String = "",
    val expiresAt: String = "",
    val paidAt: String? = null,
    val completedAt: String? = null,
    val quoteSnapshot: JsonObject = JsonObject(emptyMap()),
    val subscriptionRevision: Int = 0,
    val paymentMethod: String = "redemption_code",
    val fulfillmentErrorCode: String? = null,
) {
    val parsedAction: SubscriptionActionType get() = SubscriptionActionType.fromApi(action)
    val parsedTargetPlan: PlanId get() = PlanId.fromApi(targetPlan)
    val parsedStatus: AppOrderStatus get() = AppOrderStatus.fromApi(status)
}

@Serializable
data class QuotaWindowDto(
    val kind: String,
    val usedPercent: Double = 0.0,
    val remainingPercent: Double = 0.0,
    val windowStart: String = "",
    val windowEnd: String = "",
    val nextRecoveryAt: String? = null,
    val eligibleAt: String? = null,
    val blocked: Boolean = false,
) {
    val parsedKind: QuotaWindowKind get() = QuotaWindowKind.fromApi(kind)
    val remainingIntPercent: Int get() = kotlin.math.round(remainingPercent).toInt().coerceIn(0, 100)
}

@Serializable
data class QuotaDto(
    val plan: String = "free",
    val policyVersion: String = "",
    val windows: List<QuotaWindowDto> = emptyList(),
) {
    val parsedPlan: PlanId get() = PlanId.fromApi(plan)
}

@Serializable
data class VoiceDto(
    val voiceId: String,
    val name: String,
    val provider: String = "",
    val providerVoiceId: String = "",
    val locale: String = "zh-CN",
    val tags: List<String> = emptyList(),
    val previewUrl: String? = null,
    val narratorEligible: Boolean = false,
    val autoMatchEligible: Boolean = false,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
)

// --- E04 Direct-Generation Credential Lease Control Plane DTOs ---

@Serializable
data class LeaseRequestDto(
    val providerKind: String, // "llm" | "tts"
    val estimatedUnits: Int,
    val estimatedChars: Int? = null,
    val clientPublicKeySpkiBase64: String,
    val deviceId: String? = null,
    val clientVersion: String? = null,
)

@Serializable
data class EncryptedLeaseEnvelopeDto(
    val algorithm: String,
    val wrappedKey: String,
    val iv: String,
    val ciphertext: String,
    val aad: String,
)

@Serializable
data class LeaseBudgetDto(
    val maxUnits: Int = 0,
    val maxConcurrency: Int = 2,
    val timeoutMs: Int = 60_000,
)

@Serializable
data class GenerationLeaseDto(
    val leaseId: String,
    val providerKind: String,
    val provider: String,
    val model: String,
    val baseUrl: String,
    val configVersion: Int = 0,
    val modelRevision: Int = 0,
    val meteringVersion: String = "metering-v1",
    val priceVersion: String = "price-v1",
    val expiresAt: String,
    val reservedUnits: Int = 0,
    val replay: Boolean = false,
    val budget: LeaseBudgetDto = LeaseBudgetDto(),
    val encryptedEnvelope: EncryptedLeaseEnvelopeDto,
)

@Serializable
data class LeaseUsageReportDto(
    val inputTokens: Int? = null,
    val cachedInputTokens: Int? = null,
    val outputTokens: Int? = null,
    val ttsUtf8Bytes: Int? = null,
    val ttsChars: Int? = null,
    val requestCount: Int? = null,
)

@Serializable
data class LeaseSettleRequestDto(
    val status: String, // "success" | "failed" | "rate_limited"
    val durationMs: Int? = null,
    val errorCode: String? = null,
    val providerRequestId: String? = null,
    val usage: LeaseUsageReportDto,
)

@Serializable
data class GenerationLeaseSettleDto(
    val leaseId: String,
    val status: String = "SETTLED",
    val replay: Boolean = false,
    val usageSource: String = "client_reported",
    val settledUnits: Int = 0,
    val releasedUnits: Int = 0,
    val estimatedCostMicrominor: Long? = null,
    val quota: QuotaDto? = null,
)

@Serializable
data class LeaseReleaseRequestDto(
    val reason: String? = null,
)

@Serializable
data class GenerationLeaseReleaseDto(
    val leaseId: String,
    val status: String = "RELEASED",
    val replay: Boolean = false,
    val releasedUnits: Int = 0,
    val quota: QuotaDto? = null,
)

@Serializable
data class GenerationLeaseStatusDto(
    val leaseId: String,
    val status: String,
    val providerKind: String,
    val provider: String = "",
    val model: String = "",
    val reservedUnits: Int = 0,
    val settledUnits: Int? = null,
    val releasedUnits: Int? = null,
    val createdAt: String = "",
    val expiresAt: String = "",
    val resolvedAt: String? = null,
    val errorCode: String? = null,
)
