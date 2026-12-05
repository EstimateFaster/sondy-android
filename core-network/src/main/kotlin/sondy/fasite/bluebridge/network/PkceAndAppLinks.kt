package sondy.fasite.bluebridge.network

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkcePair(
    val codeVerifier: String,
    val codeChallenge: String,
)

object PkceGenerator {
    private val secureRandom = SecureRandom()

    fun generate(): PkcePair {
        val bytes = ByteArray(64)
        secureRandom.nextBytes(bytes)
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        return PkcePair(
            codeVerifier = verifier,
            codeChallenge = computeS256Challenge(verifier),
        )
    }

    fun computeS256Challenge(codeVerifier: String): String {
        require(codeVerifier.length in 43..128) { "PKCE verifier length must be 43..128" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }
}

sealed interface AppLinkCallbackResult {
    data class Success(val loginId: String, val handoffCode: String) : AppLinkCallbackResult
    data class OAuthFailed(val errorCode: String) : AppLinkCallbackResult
    data class Rejected(val reason: String) : AppLinkCallbackResult
}

/**
 * Strictly validates Sondy Verified App Link callbacks.
 * Accepts ONLY exact HTTPS host + path, rejects custom schemes, foreign origins,
 * mismatched loginIds, or malformed parameters.
 */
object AppLinkCallbackParser {

    fun parse(
        rawUri: String,
        expectedHost: String,
        expectedPath: String,
        pendingLoginId: String?,
        allowHttpForLocalTest: Boolean = false,
    ): AppLinkCallbackResult {
        val uri = runCatching { URI(rawUri) }.getOrNull()
            ?: return AppLinkCallbackResult.Rejected("无效的回调链接")

        val scheme = uri.scheme?.lowercase()
        val validScheme = scheme == "https" || (allowHttpForLocalTest && scheme == "http")
        if (!validScheme) {
            return AppLinkCallbackResult.Rejected("仅接受受信任的 HTTPS App Link 回调")
        }

        if (!uri.host.equals(expectedHost, ignoreCase = true)) {
            return AppLinkCallbackResult.Rejected("回调域名不匹配")
        }

        val normalizedPath = (uri.path ?: "").trimEnd('/')
        val normalizedExpected = expectedPath.trimEnd('/')
        if (normalizedPath != normalizedExpected) {
            return AppLinkCallbackResult.Rejected("回调路径不匹配")
        }

        val params = parseQuery(uri.rawQuery)

        val sondyError = params["sondy_error"]
        if (!sondyError.isNullOrBlank()) {
            return AppLinkCallbackResult.OAuthFailed(sondyError)
        }

        val loginId = params["loginId"]
        val handoffCode = params["handoffCode"]
        if (loginId.isNullOrBlank() || handoffCode.isNullOrBlank()) {
            return AppLinkCallbackResult.Rejected("回调缺少必要登录参数")
        }

        if (pendingLoginId.isNullOrBlank()) {
            return AppLinkCallbackResult.Rejected("本地不存在待完成的登录请求")
        }

        if (loginId != pendingLoginId) {
            return AppLinkCallbackResult.Rejected("登录会话标识不匹配，已拒绝回调")
        }

        return AppLinkCallbackResult.Success(loginId = loginId, handoffCode = handoffCode)
    }

    fun isTrustedAuthorizationUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "github.com" || host.endsWith(".github.com") ||
            host == "sondy.fasite.cc" || host == "sondy-staging.fasite.cc"
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8)
            val value = URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8)
            key to value
        }.toMap()
    }
}
