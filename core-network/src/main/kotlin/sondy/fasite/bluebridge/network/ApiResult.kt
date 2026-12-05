package sondy.fasite.bluebridge.network

import kotlinx.serialization.json.JsonObject
import sondy.fasite.bluebridge.network.dto.ApiErrorCode

sealed interface ApiResult<out T> {
    data class Success<T>(
        val data: T,
        val requestId: String = "",
        val serverTime: String = "",
    ) : ApiResult<T>

    data class Failure(
        val httpStatus: Int,
        val code: ApiErrorCode,
        val rawCode: String,
        val message: String,
        val details: JsonObject = JsonObject(emptyMap()),
        val requestId: String = "",
        val serverTime: String = "",
        val isNetworkError: Boolean = false,
        val cause: Throwable? = null,
    ) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(data), requestId, serverTime)
    is ApiResult.Failure -> this
}

fun ApiResult.Failure.userFacingMessage(): String = when (code) {
    ApiErrorCode.NETWORK_ERROR -> "网络连接不可用，请检查网络后重试"
    ApiErrorCode.AUTH_REQUIRED, ApiErrorCode.SESSION_EXPIRED -> "登录已过期，请重新使用 GitHub 登录"
    ApiErrorCode.ACCOUNT_BANNED -> "当前账户已被限制访问，本地作品仍可继续收听"
    ApiErrorCode.ENTITLEMENT_REQUIRED -> "该功能需要有效付费订阅"
    ApiErrorCode.QUOTE_EXPIRED, ApiErrorCode.QUOTE_STALE, ApiErrorCode.REVISION_CONFLICT -> "价格或订阅状态已更新，请重新确认后再继续"
    ApiErrorCode.IDEMPOTENCY_CONFLICT -> "订单正在处理中，请稍候查看最新状态"
    ApiErrorCode.REDEMPTION_INVALID -> message.ifBlank { "兑换码无效或已被使用" }
    ApiErrorCode.FULFILLMENT_PENDING -> "支付已确认，权益开通中，请稍后刷新查看"
    ApiErrorCode.PLAN_NOT_AVAILABLE -> "当前订阅方案暂不可用"
    ApiErrorCode.QUOTA_EXHAUSTED -> "当前额度已用完，恢复后可手动继续"
    ApiErrorCode.RATE_LIMITED, ApiErrorCode.PROVIDER_RATE_LIMITED -> "操作过于频繁，请稍后再试"
    ApiErrorCode.FEATURE_DISABLED -> "该功能暂未开放"
    ApiErrorCode.MAINTENANCE -> "服务正在维护中，本地作品仍可正常收听"
    else -> "请求暂时未能完成，请稍后重试"
}
