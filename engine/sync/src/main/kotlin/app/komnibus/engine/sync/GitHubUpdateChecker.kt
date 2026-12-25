package app.komnibus.engine.sync

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val body: String,
    val htmlUrl: String,
    val apkAssetName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
    val isNewer: Boolean,
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckState
    data class Downloading(val release: AppReleaseInfo, val progress: Float) : UpdateCheckState
    data class ReadyToInstall(val release: AppReleaseInfo, val apkFile: File) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

@Singleton
class GitHubUpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    fun currentVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    }.getOrDefault("1.0.0")

    fun currentVersionCode(): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    }.getOrDefault(0L)

    suspend fun checkForUpdate(): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("GitHub returned HTTP ${response.code}")
                }
                val body = response.body?.string() ?: error("Empty response from GitHub")
                parseLatestReleaseJson(
                    jsonBody = body,
                    currentVersion = currentVersionName(),
                    supportedAbis = Build.SUPPORTED_ABIS.toList(),
                ) ?: error("Could not parse latest release info")
            }
        }
    }

    suspend fun downloadUpdateApk(
        release: AppReleaseInfo,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val url = release.apkDownloadUrl
        if (url.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("No matching APK asset found for this release"))
        }
        val isAllowedHost = url.startsWith("https://github.com/") ||
            url.startsWith("https://objects.githubusercontent.com/") ||
            url.startsWith("https://release-assets.githubusercontent.com/")
        if (!isAllowedHost) {
            return@withContext Result.failure(SecurityException("Unexpected APK download host"))
        }

        val updatesDir = File(context.cacheDir, "app_updates").apply { mkdirs() }
        val safeName = (release.apkAssetName ?: "komnibus-${release.tagName}.apk")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val target = File(updatesDir, safeName)
        val temp = File(updatesDir, "$safeName.tmp")

        runCatching {
            val request = Request.Builder().url(url).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed (HTTP ${response.code})")
                }
                val body = response.body ?: error("Empty download body")
                val total = if (body.contentLength() > 0L) body.contentLength() else release.apkSizeBytes
                var downloaded = 0L
                temp.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                error("Update APK exceeded 150 MB safety limit")
                            }
                            out.write(buffer, 0, read)
                            if (total > 0L) {
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f))
                            }
                        }
                    }
                }
            }
            if (target.exists()) target.delete()
            check(temp.renameTo(target)) { "Failed to save update APK" }
            onProgress(1f)
            target
        }.onFailure {
            temp.delete()
        }
    }

    fun createInstallIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    companion object {
        const val REPO_RELEASES_URL = "https://github.com/WaluigiSpagett/Komnibus/releases"
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/WaluigiSpagett/Komnibus/releases/latest"
        private const val MAX_APK_BYTES = 150L * 1024L * 1024L

        private val json = Json { ignoreUnknownKeys = true }

        fun parseLatestReleaseJson(
            jsonBody: String,
            currentVersion: String,
            supportedAbis: List<String>,
        ): AppReleaseInfo? = runCatching {
            val dto = json.decodeFromString<GitHubReleaseDto>(jsonBody)
            if (dto.tagName.isBlank()) return@runCatching null
            val cleanVersion = dto.tagName.trim().removePrefix("v").removePrefix("V")
            val asset = selectBestApkAsset(dto.assets, supportedAbis)
            AppReleaseInfo(
                tagName = dto.tagName.trim(),
                versionName = cleanVersion,
                title = dto.name.ifBlank { dto.tagName },
                body = dto.body.trim(),
                htmlUrl = dto.htmlUrl.ifBlank { REPO_RELEASES_URL },
                apkAssetName = asset?.name,
                apkDownloadUrl = asset?.browserDownloadUrl,
                apkSizeBytes = asset?.size ?: 0L,
                isNewer = isVersionNewer(dto.tagName, currentVersion),
            )
        }.getOrNull()

        fun selectBestApkAsset(
            assets: List<GitHubReleaseAsset>,
            supportedAbis: List<String>,
        ): GitHubReleaseAsset? {
            val apkAssets = assets.filter {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            }
            if (apkAssets.isEmpty()) return null
            for (abi in supportedAbis) {
                apkAssets.firstOrNull { it.name.contains(abi, ignoreCase = true) }?.let { return it }
            }
            apkAssets.firstOrNull { it.name.contains("universal", ignoreCase = true) }?.let { return it }
            return apkAssets.first()
        }

        fun isVersionNewer(candidateTag: String, currentVersion: String): Boolean {
            val cand = parseVersion(candidateTag) ?: return false
            val curr = parseVersion(currentVersion) ?: return false
            for (i in 0..2) {
                if (cand.nums[i] != curr.nums[i]) {
                    return cand.nums[i] > curr.nums[i]
                }
            }
            // Same major.minor.patch: stable > prerelease
            return when {
                cand.preRelease == null && curr.preRelease != null -> true
                cand.preRelease != null && curr.preRelease == null -> false
                cand.preRelease != null && curr.preRelease != null -> cand.preRelease > curr.preRelease
                else -> false
            }
        }

        private data class ParsedVersion(val nums: List<Int>, val preRelease: String?)

        private fun parseVersion(raw: String): ParsedVersion? {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            if (cleaned.isEmpty()) return null
            val parts = cleaned.split("-", limit = 2)
            val numTokens = parts[0].split(".")
            if (numTokens.isEmpty()) return null
            val major = numTokens.getOrNull(0)?.toIntOrNull() ?: return null
            val minor = numTokens.getOrNull(1)?.toIntOrNull() ?: 0
            val patch = numTokens.getOrNull(2)?.toIntOrNull() ?: 0
            return ParsedVersion(listOf(major, minor, patch), parts.getOrNull(1)?.takeIf { it.isNotBlank() })
        }
    }
}
