package app.komnibus.engine.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateCheckerTest {

    @Test
    fun `semantic version comparison handles tags, minors, majors, and prereleases`() {
        assertTrue(GitHubUpdateChecker.isVersionNewer("v1.0.3", "1.0.2"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("1.1.0", "1.0.9"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("v2.0.0", "1.9.9"))
        assertTrue(GitHubUpdateChecker.isVersionNewer("1.0.2", "1.0.2-alpha.1"))
        assertFalse(GitHubUpdateChecker.isVersionNewer("v1.0.2", "1.0.2"))
        assertFalse(GitHubUpdateChecker.isVersionNewer("v1.0.1", "1.0.2"))
        assertFalse(GitHubUpdateChecker.isVersionNewer("1.0.2-beta.1", "1.0.2"))
    }

    @Test
    fun `selects matching ABI APK asset with universal fallback`() {
        val assets = listOf(
            GitHubReleaseAsset("komnibus-v1.1.0-arm64-v8a.apk", "https://github.com/WaluigiSpagett/Komnibus/releases/download/v1.1.0/komnibus-v1.1.0-arm64-v8a.apk", 40_000_000),
            GitHubReleaseAsset("komnibus-v1.1.0-x86_64.apk", "https://github.com/WaluigiSpagett/Komnibus/releases/download/v1.1.0/komnibus-v1.1.0-x86_64.apk", 42_000_000),
            GitHubReleaseAsset("komnibus-v1.1.0-universal.apk", "https://github.com/WaluigiSpagett/Komnibus/releases/download/v1.1.0/komnibus-v1.1.0-universal.apk", 100_000_000),
            GitHubReleaseAsset("SHA256SUMS.txt", "https://github.com/WaluigiSpagett/Komnibus/releases/download/v1.1.0/SHA256SUMS.txt", 400),
        )

        assertEquals(
            "komnibus-v1.1.0-arm64-v8a.apk",
            GitHubUpdateChecker.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))?.name,
        )
        assertEquals(
            "komnibus-v1.1.0-x86_64.apk",
            GitHubUpdateChecker.selectBestApkAsset(assets, listOf("x86_64"))?.name,
        )
        assertEquals(
            "komnibus-v1.1.0-universal.apk",
            GitHubUpdateChecker.selectBestApkAsset(assets, listOf("riscv64"))?.name,
        )
    }

    @Test
    fun `parses GitHub latest release JSON cleanly`() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "name": "Komnibus v1.1.0",
              "body": "- Added in-app updater\n- Added onboarding",
              "html_url": "https://github.com/WaluigiSpagett/Komnibus/releases/tag/v1.1.0",
              "assets": [
                {
                  "name": "komnibus-v1.1.0-arm64-v8a.apk",
                  "browser_download_url": "https://github.com/WaluigiSpagett/Komnibus/releases/download/v1.1.0/komnibus-v1.1.0-arm64-v8a.apk",
                  "size": 41000000
                }
              ]
            }
        """.trimIndent()

        val parsed = GitHubUpdateChecker.parseLatestReleaseJson(json, currentVersion = "1.0.2", supportedAbis = listOf("arm64-v8a"))
        assertNotNull(parsed)
        assertEquals("v1.1.0", parsed!!.tagName)
        assertEquals("1.1.0", parsed.versionName)
        assertTrue(parsed.isNewer)
        assertEquals("komnibus-v1.1.0-arm64-v8a.apk", parsed.apkAssetName)
    }
}
