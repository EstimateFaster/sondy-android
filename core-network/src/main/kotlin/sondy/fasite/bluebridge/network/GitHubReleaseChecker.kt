package sondy.fasite.bluebridge.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url")
    val htmlUrl: String = "",
    @SerialName("published_at")
    val publishedAt: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList(),
)

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: List<String>,
    val downloadUrl: String,
    val releasePageUrl: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val hasUpdate: Boolean,
)

sealed interface UpdateCheckResult {
    data class Success(val info: AppUpdateInfo?) : UpdateCheckResult
    data class Failure(val message: String) : UpdateCheckResult
}

/**
 * Checks for Android app updates directly from GitHub Releases.
 *
 * Reliability strategy:
 * 1. Primary: GitHub Releases JSON API (`/releases?per_page=10`) with ETag caching (`If-None-Match`)
 *    so repeated checks return `304 Not Modified` without consuming the 60/hr unauthenticated IP quota.
 * 2. Automatic Fallback: GitHub Releases Atom XML feed (`https://github.com/<owner>/<repo>/releases.atom`)
 *    served from github.com's web CDN with zero REST API rate limit — automatically used whenever
 *    `api.github.com` returns 403/429/5xx or fails to connect.
 */
class GitHubReleaseChecker(
    private val releasesApiUrl: String = DEFAULT_RELEASES_API_URL,
    private val releasesAtomUrl: String = DEFAULT_RELEASES_ATOM_URL,
    private val appVersion: String = "0.3.1",
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Volatile
    private var cachedEtag: String? = null

    @Volatile
    private var cachedReleases: List<GitHubReleaseDto>? = null

    suspend fun checkForUpdate(currentVersionName: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        // Attempt 1: GitHub Releases JSON API
        val apiResult = fetchFromReleasesApi(currentVersionName)
        if (apiResult is UpdateCheckResult.Success) {
            return@withContext apiResult
        }

        // Attempt 2: Official GitHub Releases Atom XML feed (no 60/hr REST API rate limit)
        val atomResult = fetchFromReleasesAtom(currentVersionName)
        if (atomResult is UpdateCheckResult.Success) {
            return@withContext atomResult
        }

        // Return the more specific failure message
        apiResult
    }

    private fun fetchFromReleasesApi(currentVersionName: String): UpdateCheckResult {
        val reqBuilder = Request.Builder()
            .url(releasesApiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "SondyAndroid/$appVersion")
        cachedEtag?.let { etag -> reqBuilder.header("If-None-Match", etag) }
        val request = reqBuilder.get().build()

        return try {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 304) {
                    val cached = cachedReleases
                    if (cached != null) {
                        return UpdateCheckResult.Success(selectLatestRelease(cached, currentVersionName))
                    }
                }
                if (!resp.isSuccessful) {
                    return UpdateCheckResult.Failure("暂时无法获取版本信息，请稍后再试")
                }
                val rawBody = resp.body?.string().orEmpty()
                if (rawBody.isBlank()) {
                    return UpdateCheckResult.Success(null)
                }
                val releases = runCatching {
                    json.decodeFromString(ListSerializer(GitHubReleaseDto.serializer()), rawBody)
                }.getOrElse {
                    return UpdateCheckResult.Failure("版本信息解析失败，请稍后再试")
                }
                resp.header("ETag")?.takeIf { it.isNotBlank() }?.let { etag ->
                    cachedEtag = etag
                    cachedReleases = releases
                }
                UpdateCheckResult.Success(selectLatestRelease(releases, currentVersionName))
            }
        } catch (_: Exception) {
            UpdateCheckResult.Failure("网络连接异常，暂时无法检查更新")
        }
    }

    private fun fetchFromReleasesAtom(currentVersionName: String): UpdateCheckResult {
        if (releasesAtomUrl.isBlank()) {
            return UpdateCheckResult.Failure("暂时无法获取版本信息，请稍后再试")
        }
        val request = Request.Builder()
            .url(releasesAtomUrl)
            .header("Accept", "application/atom+xml, application/xml, text/xml")
            .header("User-Agent", "SondyAndroid/$appVersion")
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return UpdateCheckResult.Failure("暂时无法获取版本信息，请稍后再试")
                }
                val xml = resp.body?.string().orEmpty()
                if (xml.isBlank()) {
                    return UpdateCheckResult.Success(null)
                }
                val releases = parseReleasesAtom(xml)
                if (releases.isEmpty()) {
                    return UpdateCheckResult.Failure("暂时无法获取版本信息，请稍后再试")
                }
                UpdateCheckResult.Success(selectLatestRelease(releases, currentVersionName))
            }
        } catch (_: Exception) {
            UpdateCheckResult.Failure("网络连接异常，暂时无法检查更新")
        }
    }

    companion object {
        const val DEFAULT_RELEASES_API_URL =
            "https://api.github.com/repos/EstimateFaster/sondy-android/releases?per_page=10"
        const val DEFAULT_RELEASES_ATOM_URL =
            "https://github.com/EstimateFaster/sondy-android/releases.atom"

        private val ALLOWED_HOSTS = setOf("github.com", "objects.githubusercontent.com")
        private val ENTRY_REGEX = Regex("""<entry>([\s\S]*?)</entry>""")
        private val LINK_HREF_REGEX = Regex("""<link[^>]*href="([^"]+)"[^>]*/?>""")
        private val TITLE_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""")
        private val UPDATED_REGEX = Regex("""<updated[^>]*>([\s\S]*?)</updated>""")
        private val CONTENT_REGEX = Regex("""<content[^>]*>([\s\S]*?)</content>""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()

        fun parseReleasesAtom(xml: String): List<GitHubReleaseDto> {
            return ENTRY_REGEX.findAll(xml).mapNotNull { match ->
                val block = match.groupValues[1]
                val href = LINK_HREF_REGEX.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val tag = href.substringAfter("/releases/tag/", missingDelimiterValue = "").trim()
                if (tag.isBlank()) return@mapNotNull null

                val title = decodeXmlEntities(TITLE_REGEX.find(block)?.groupValues?.getOrNull(1).orEmpty()).trim()
                val updated = UPDATED_REGEX.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val rawContent = CONTENT_REGEX.find(block)?.groupValues?.getOrNull(1).orEmpty()
                val body = htmlContentToPlainLines(decodeXmlEntities(rawContent))

                val repoBase = href.substringBefore("/releases/tag/")
                val apkUrl = "$repoBase/releases/download/$tag/sondy-android-$tag-release.apk"

                GitHubReleaseDto(
                    tagName = tag,
                    name = title.ifBlank { "Sondy Android $tag" },
                    body = body,
                    draft = false,
                    prerelease = tag.contains("-"),
                    htmlUrl = href,
                    publishedAt = updated,
                    assets = listOf(
                        GitHubReleaseAssetDto(
                            name = "sondy-android-$tag-release.apk",
                            browserDownloadUrl = apkUrl,
                        ),
                    ),
                )
            }.toList()
        }

        private fun decodeXmlEntities(raw: String): String = raw
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")

        private fun htmlContentToPlainLines(html: String): String {
            return html
                .replace(Regex("""<li[^>]*>""", RegexOption.IGNORE_CASE), "\n- ")
                .replace(Regex("""<br\s*/?>|</p>|</div>|</li>|</h[1-6]>""", RegexOption.IGNORE_CASE), "\n")
                .replace(HTML_TAG_REGEX, "")
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
        }

        fun selectLatestRelease(
            releases: List<GitHubReleaseDto>,
            currentVersionName: String,
        ): AppUpdateInfo? {
            val candidates = releases
                .filter { !it.draft && it.tagName.isNotBlank() }
                .mapNotNull { rel ->
                    val parsed = SemVer.parse(rel.tagName) ?: return@mapNotNull null
                    rel to parsed
                }
            val (latest, latestVer) = candidates.maxWithOrNull(compareBy { it.second }) ?: return null
            val currentVer = SemVer.parse(currentVersionName)
            val hasUpdate = if (currentVer != null) latestVer > currentVer else false

            val apkAsset = latest.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && isTrustedDownloadUrl(it.browserDownloadUrl)
            }
            val safeHtmlUrl = latest.htmlUrl.takeIf { isTrustedDownloadUrl(it) }.orEmpty()
            val downloadUrl = apkAsset?.browserDownloadUrl ?: safeHtmlUrl
            if (downloadUrl.isBlank()) return null

            val cleanNotes = latest.body
                .lineSequence()
                .map { it.trim() }
                .filter { line ->
                    line.isNotBlank() &&
                        !line.startsWith("#") &&
                        !line.startsWith(">") &&
                        !line.contains("SHA256SUMS", ignoreCase = true) &&
                        !line.contains(".apk", ignoreCase = true)
                }
                .map { it.removePrefix("- ").removePrefix("* ").replace("**", "").replace("`", "") }
                .take(8)
                .toList()

            return AppUpdateInfo(
                tagName = latest.tagName,
                versionName = latest.tagName.removePrefix("v").removePrefix("V"),
                title = latest.name.ifBlank { "Sondy ${latest.tagName}" },
                releaseNotes = cleanNotes,
                downloadUrl = downloadUrl,
                releasePageUrl = safeHtmlUrl.ifBlank { downloadUrl },
                publishedAt = latest.publishedAt,
                isPrerelease = latest.prerelease,
                hasUpdate = hasUpdate,
            )
        }

        fun isTrustedDownloadUrl(url: String): Boolean {
            if (!url.startsWith("https://", ignoreCase = true)) return false
            val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return false
            return host in ALLOWED_HOSTS
        }
    }
}

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String> = emptyList(),
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        // SemVer 2.0: a stable version (no prerelease) has higher precedence than a prerelease
        if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1

        val maxLen = maxOf(prerelease.size, other.prerelease.size)
        for (i in 0 until maxLen) {
            val a = prerelease.getOrNull(i) ?: return -1
            val b = other.prerelease.getOrNull(i) ?: return 1
            val aNum = a.toIntOrNull()
            val bNum = b.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> a.compareTo(b)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        private val REGEX = Regex("""^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.\-]+))?(?:\+.*)?$""")

        fun parse(raw: String): SemVer? {
            val m = REGEX.matchEntire(raw.trim()) ?: return null
            val maj = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues[2].toIntOrNull() ?: return null
            val pat = m.groupValues[3].ifBlank { "0" }.toIntOrNull() ?: return null
            val pre = m.groupValues[4]
                .takeIf { it.isNotBlank() }
                ?.split('.')
                ?.filter { it.isNotBlank() }
                .orEmpty()
            return SemVer(maj, min, pat, pre)
        }
    }
}
