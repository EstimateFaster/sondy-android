package sondy.fasite.bluebridge.network

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseCheckerTest {

    @Test
    fun semVerComparisonRespectsPrecedence() {
        assertTrue(SemVer.parse("v0.2.2")!! > SemVer.parse("0.2.1")!!)
        assertTrue(SemVer.parse("0.2.2")!! > SemVer.parse("0.2.2-preview.1")!!)
        assertTrue(SemVer.parse("0.2.2-preview.2")!! > SemVer.parse("0.2.2-preview.1")!!)
        assertTrue(SemVer.parse("0.2.1")!! > SemVer.parse("0.2.0-preview.9")!!)
        assertEquals(0, SemVer.parse("v0.2.2")!!.compareTo(SemVer.parse("0.2.2")!!))
    }

    @Test
    fun selectLatestReleaseIgnoresDraftAndPrefersApkAsset() {
        val releases = listOf(
            GitHubReleaseDto(
                tagName = "v9.9.9",
                name = "Draft Future",
                draft = true,
                htmlUrl = "https://github.com/EstimateFaster/sondy-android/releases/tag/v9.9.9",
            ),
            GitHubReleaseDto(
                tagName = "v0.2.1",
                name = "Sondy v0.2.1",
                prerelease = true,
                htmlUrl = "https://github.com/EstimateFaster/sondy-android/releases/tag/v0.2.1",
                assets = listOf(
                    GitHubReleaseAssetDto(
                        name = "sondy-android-v0.2.1-release.apk",
                        browserDownloadUrl = "https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.1/sondy-android-v0.2.1-release.apk",
                    ),
                ),
            ),
            GitHubReleaseDto(
                tagName = "v0.2.2",
                name = "Sondy v0.2.2",
                prerelease = true,
                body = "## 更新内容\n- 优化订阅卡片材质\n- 新增流体涟漪背景\n- `SHA256SUMS.txt`",
                htmlUrl = "https://github.com/EstimateFaster/sondy-android/releases/tag/v0.2.2",
                assets = listOf(
                    GitHubReleaseAssetDto(
                        name = "SHA256SUMS.txt",
                        browserDownloadUrl = "https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.2/SHA256SUMS.txt",
                    ),
                    GitHubReleaseAssetDto(
                        name = "sondy-android-v0.2.2-release.apk",
                        browserDownloadUrl = "https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.2/sondy-android-v0.2.2-release.apk",
                    ),
                ),
            ),
        )

        val updateFromOld = GitHubReleaseChecker.selectLatestRelease(releases, "0.2.1")
        assertNotNull(updateFromOld)
        assertTrue(updateFromOld!!.hasUpdate)
        assertEquals("0.2.2", updateFromOld.versionName)
        assertEquals(
            "https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.2/sondy-android-v0.2.2-release.apk",
            updateFromOld.downloadUrl,
        )
        assertEquals(listOf("优化订阅卡片材质", "新增流体涟漪背景"), updateFromOld.releaseNotes)

        val updateFromSame = GitHubReleaseChecker.selectLatestRelease(releases, "0.2.2")
        assertNotNull(updateFromSame)
        assertFalse(updateFromSame!!.hasUpdate)
    }

    @Test
    fun selectLatestReleaseRejectsUntrustedDownloadUrls() {
        val releases = listOf(
            GitHubReleaseDto(
                tagName = "v0.3.0",
                htmlUrl = "https://evil.example.com/phish",
                assets = listOf(
                    GitHubReleaseAssetDto(
                        name = "app.apk",
                        browserDownloadUrl = "http://github.com/insecure.apk",
                    ),
                ),
            ),
        )
        assertNull(GitHubReleaseChecker.selectLatestRelease(releases, "0.2.2"))
    }

    @Test
    fun checkForUpdateQueriesGitHubApiAndParsesResponse() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    [
                      {
                        "tag_name": "v0.2.3",
                        "name": "Sondy Android v0.2.3",
                        "body": "- 改进播放体验\n- 修复若干细节",
                        "draft": false,
                        "prerelease": true,
                        "html_url": "https://github.com/EstimateFaster/sondy-android/releases/tag/v0.2.3",
                        "published_at": "2026-12-06T10:00:00Z",
                        "assets": [
                          {
                            "name": "sondy-android-v0.2.3-release.apk",
                            "browser_download_url": "https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.3/sondy-android-v0.2.3-release.apk",
                            "size": 5800000
                          }
                        ]
                      }
                    ]
                    """.trimIndent(),
                ),
        )
        server.start()
        try {
            val checker = GitHubReleaseChecker(
                releasesApiUrl = server.url("/repos/EstimateFaster/sondy-android/releases?per_page=10").toString(),
                appVersion = "0.2.2",
            )
            val result = checker.checkForUpdate("0.2.2")
            assertTrue(result is UpdateCheckResult.Success)
            val info = (result as UpdateCheckResult.Success).info
            assertNotNull(info)
            assertTrue(info!!.hasUpdate)
            assertEquals("0.2.3", info.versionName)
            assertEquals(listOf("改进播放体验", "修复若干细节"), info.releaseNotes)

            val recorded = server.takeRequest()
            assertEquals("application/vnd.github+json", recorded.getHeader("Accept"))
            assertEquals("SondyAndroid/0.2.2", recorded.getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun checkForUpdateFallsBackToAtomFeedWhenApiRateLimited() = runBlocking {
        val server = MockWebServer()
        // First request (GitHub REST API) returns 403 rate limit exceeded
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"API rate limit exceeded"}"""))
        // Second request (GitHub Releases Atom XML feed) returns 200 OK
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <feed xmlns="http://www.w3.org/2005/Atom">
                      <entry>
                        <id>tag:github.com,2008:Repository/1484442174/v0.3.1</id>
                        <updated>2026-12-06T00:00:00Z</updated>
                        <link rel="alternate" type="text/html" href="https://github.com/EstimateFaster/sondy-android/releases/tag/v0.3.1"/>
                        <title>Sondy Android v0.3.1</title>
                        <content type="html">&lt;ul&gt;&lt;li&gt;修复检查更新失败&lt;/li&gt;&lt;li&gt;支持书库长按排序&lt;/li&gt;&lt;/ul&gt;</content>
                      </entry>
                    </feed>
                    """.trimIndent(),
                ),
        )
        server.start()
        try {
            val checker = GitHubReleaseChecker(
                releasesApiUrl = server.url("/repos/EstimateFaster/sondy-android/releases?per_page=10").toString(),
                releasesAtomUrl = server.url("/EstimateFaster/sondy-android/releases.atom").toString(),
                appVersion = "0.3.0",
            )
            val result = checker.checkForUpdate("0.3.0")
            assertTrue(result is UpdateCheckResult.Success)
            val info = (result as UpdateCheckResult.Success).info
            assertNotNull(info)
            assertTrue(info!!.hasUpdate)
            assertEquals("0.3.1", info.versionName)
            assertEquals(
                "https://github.com/EstimateFaster/sondy-android/releases/download/v0.3.1/sondy-android-v0.3.1-release.apk",
                info.downloadUrl,
            )
            assertEquals(listOf("修复检查更新失败", "支持书库长按排序"), info.releaseNotes)
        } finally {
            server.shutdown()
        }
    }
}
