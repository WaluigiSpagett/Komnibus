package app.komnibus.engine.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class SyncGitHubContentGet(
    val sha: String = "",
    val content: String = "",
)

@Serializable
private data class SyncGitHubContentPut(
    val message: String,
    val content: String,
    val sha: String? = null,
)

/**
 * Self-contained private GitHub repo REST client for cross-device Komnibus progress & library sync.
 * Uses optimistic SHA concurrency (re-GET, merge, re-PUT on HTTP 409) and refuses to upload raw tokens.
 */
@Singleton
class GitHubCrossDeviceSyncClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun syncSnapshot(
        ownerRepo: String,
        token: String,
        subfolder: String,
        localSnapshot: KomnibusSyncSnapshot,
    ): Result<KomnibusSyncSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRepo = ownerRepo.trim().trim('/')
            require(cleanRepo.matches(Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$"))) {
                "Enter repo as owner/repo (e.g. username/komnibus-sync)."
            }
            val cleanToken = token.trim()
            require(cleanToken.isNotBlank()) { "GitHub fine-grained token is required." }
            val cleanFolder = subfolder.trim().trim('/').ifBlank { "komnibus-sync" }
            val apiUrl = "https://api.github.com/repos/$cleanRepo/contents/$cleanFolder/komnibus_sync_state.json"

            var lastError: String? = null
            repeat(3) { attempt ->
                val (remoteSha, remoteSnapshot) = fetchRemote(apiUrl, cleanToken)
                val safeLocal = localSnapshot.sanitizedForRemoteSync()
                val merged = if (remoteSnapshot != null) {
                    SyncMergeEngine.merge(safeLocal, remoteSnapshot.sanitizedForRemoteSync())
                } else {
                    safeLocal
                }
                val serialized = json.encodeToString(merged)
                val hasTokenPrefix = listOf("ghp_", "gho_", "ghu_", "ghs_", "ghr_", "github_pat_")
                    .any { serialized.contains(it) }
                check(!serialized.contains(cleanToken) && !hasTokenPrefix) {
                    "Refusing to upload sync snapshot: raw GitHub token detected in payload."
                }
                val encoded = Base64.getEncoder().encodeToString(serialized.toByteArray(Charsets.UTF_8))
                val putBody = json.encodeToString(
                    SyncGitHubContentPut(
                        message = "Komnibus sync (${merged.works.size} series, ${merged.entries.size} entries)",
                        content = encoded,
                        sha = remoteSha,
                    ),
                )
                val putReq = Request.Builder()
                    .url(apiUrl)
                    .header("Authorization", "Bearer $cleanToken")
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "Komnibus/1.0")
                    .put(putBody.toRequestBody("application/json".toMediaType()))
                    .build()

                okHttpClient.newCall(putReq).execute().use { resp ->
                    when (resp.code) {
                        200, 201 -> return@runCatching merged
                        409 -> lastError = "Sync conflict on attempt ${attempt + 1}, retrying…"
                        401, 403 -> error("GitHub auth failed (HTTP ${resp.code}). Check Contents: Read & write permission.")
                        404 -> error("Repository '$cleanRepo' not found or token lacks access.")
                        else -> error("GitHub sync failed with HTTP ${resp.code}.")
                    }
                }
            }
            error(lastError ?: "Sync failed after 3 conflict retries.")
        }
    }

    private fun fetchRemote(apiUrl: String, token: String): Pair<String?, KomnibusSyncSnapshot?> {
        val getReq = Request.Builder()
            .url(apiUrl)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "Komnibus/1.0")
            .get()
            .build()
        return okHttpClient.newCall(getReq).execute().use { resp ->
            when (resp.code) {
                404 -> null to null
                200 -> {
                    val body = resp.body?.string().orEmpty()
                    val dto = json.decodeFromString<SyncGitHubContentGet>(body)
                    val cleanB64 = dto.content.replace("\n", "").replace("\r", "")
                    val decoded = if (cleanB64.isBlank() && dto.sha.isNotBlank()) {
                        val repoBase = apiUrl.substringBefore("/contents/")
                        val blobReq = Request.Builder()
                            .url("$repoBase/git/blobs/${dto.sha}")
                            .header("Authorization", "Bearer $token")
                            .header("Accept", "application/vnd.github.raw")
                            .header("X-GitHub-Api-Version", "2022-11-28")
                            .header("User-Agent", "Komnibus/1.0")
                            .get()
                            .build()
                        okHttpClient.newCall(blobReq).execute().use { blobResp ->
                            check(blobResp.isSuccessful) { "Failed to fetch large sync blob (HTTP ${blobResp.code})." }
                            blobResp.body?.string().orEmpty()
                        }
                    } else {
                        String(Base64.getDecoder().decode(cleanB64), Charsets.UTF_8)
                    }
                    val snap = json.decodeFromString<KomnibusSyncSnapshot>(decoded)
                    dto.sha.takeIf { it.isNotBlank() } to snap
                }
                401, 403 -> error("GitHub auth failed (HTTP ${resp.code}). Check Contents: Read & write permission.")
                429 -> error("GitHub rate limited (HTTP 429). Try again shortly.")
                else -> error("Failed to fetch remote sync state (HTTP ${resp.code}).")
            }
        }
    }
}
