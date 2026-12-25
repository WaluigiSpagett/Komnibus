package app.komnibus.engine.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class GoogleDriveConfig(
    val clientId: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAtEpochMs: Long = 0L,
    val accountEmail: String = "",
    val folderId: String = "",
    val folderName: String = "Komnibus Backups",
    val dailyBackupEnabled: Boolean = false,
    val includeTachibk: Boolean = true,
    val includeKomnibusJson: Boolean = true,
    val retentionCount: Int = 7,
    val localSafFolderUri: String = "",
    val lastBackupEpochMs: Long = 0L,
    val lastBackupSummary: String = "",
) {
    val isConnected: Boolean
        get() = refreshToken.isNotBlank() || (accessToken.isNotBlank() && tokenExpiresAtEpochMs > System.currentTimeMillis())

    val hasAnyDailyDestination: Boolean
        get() = isConnected || localSafFolderUri.isNotBlank()
}

@Serializable
data class GoogleDriveBackupFile(
    val id: String,
    val name: String,
    val mimeType: String = "",
    val size: String? = null,
    val createdTime: String? = null,
) {
    val sizeBytes: Long get() = size?.toLongOrNull() ?: 0L
    val isTachibk: Boolean get() = name.endsWith(".tachibk", ignoreCase = true) || name.endsWith(".proto.gz", ignoreCase = true)
}

@Serializable
private data class OAuthTokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresInSec: Long = 3600L,
)

@Serializable
private data class DriveFileListResponse(
    val files: List<GoogleDriveBackupFile> = emptyList(),
)

@Serializable
private data class DriveAboutResponse(
    val user: DriveUser? = null,
)

@Serializable
private data class DriveUser(
    val emailAddress: String? = null,
    val displayName: String? = null,
)

data class PkceAuthRequest(
    val authorizeUrl: String,
    val codeVerifier: String,
    val state: String,
)

/**
 * Pure-Kotlin OAuth 2.0 PKCE + Google Drive v3 helpers (100% JVM unit-testable).
 */
object GoogleDriveOAuth {
    const val REDIRECT_URI = "app.komnibus:/oauth2redirect"
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateCodeChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildAuthorizeRequest(
        clientId: String,
        redirectUri: String = REDIRECT_URI,
    ): PkceAuthRequest {
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        val state = UUID.randomUUID().toString()
        val url = "https://accounts.google.com/o/oauth2/v2/auth".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", clientId.trim())
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("scope", DRIVE_FILE_SCOPE)
            .addQueryParameter("access_type", "offline")
            .addQueryParameter("prompt", "consent")
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("state", state)
            .build()
            .toString()
        return PkceAuthRequest(authorizeUrl = url, codeVerifier = verifier, state = state)
    }

    /**
     * Given a list of files sorted newest-first, returns the older files beyond [keepCount]
     * per backup format (`.tachibk` and `.komnibus.json`) that should be pruned.
     */
    fun selectFilesToPrune(
        filesNewestFirst: List<GoogleDriveBackupFile>,
        keepCount: Int,
    ): List<GoogleDriveBackupFile> {
        val safeKeep = keepCount.coerceAtLeast(1)
        val tachibk = filesNewestFirst.filter { it.isTachibk }
        val snapshots = filesNewestFirst.filter { it.name.endsWith(".json", ignoreCase = true) }
        return tachibk.drop(safeKeep) + snapshots.drop(safeKeep)
    }

    internal fun buildMultipartRelatedBody(
        boundary: String,
        metadataJson: String,
        contentMimeType: String,
        fileBytes: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.UTF_8))
        writeAscii("--$boundary\r\n")
        writeAscii("Content-Type: application/json; charset=UTF-8\r\n\r\n")
        writeAscii(metadataJson)
        writeAscii("\r\n--$boundary\r\n")
        writeAscii("Content-Type: $contentMimeType\r\n\r\n")
        out.write(fileBytes)
        writeAscii("\r\n--$boundary--\r\n")
        return out.toByteArray()
    }
}

/**
 * Lightweight, zero-GMS-bloat Google Drive REST API v3 client using OkHttp + OAuth 2.0 PKCE.
 * Strictly uses the least-privilege `drive.file` scope (only touches Komnibus's own backup folder).
 */
@Singleton
class GoogleDriveBackupClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun exchangeAuthCode(
        clientId: String,
        authCode: String,
        codeVerifier: String,
        redirectUri: String = GoogleDriveOAuth.REDIRECT_URI,
    ): Result<GoogleDriveConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("code", authCode.trim())
                .add("code_verifier", codeVerifier)
                .add("redirect_uri", redirectUri)
                .add("grant_type", "authorization_code")
                .build()

            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(form)
                .build()

            val tokens = okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Google OAuth token exchange failed (HTTP ${resp.code}): $body" }
                json.decodeFromString<OAuthTokenResponse>(body)
            }
            check(tokens.accessToken.isNotBlank()) { "Google OAuth returned an empty access token." }

            val email = fetchUserEmail(tokens.accessToken).orEmpty()
            val folderId = ensureBackupFolder(tokens.accessToken, "Komnibus Backups")
            GoogleDriveConfig(
                clientId = clientId.trim(),
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken.orEmpty(),
                tokenExpiresAtEpochMs = System.currentTimeMillis() + (tokens.expiresInSec - 60L).coerceAtLeast(60L) * 1000L,
                accountEmail = email,
                folderId = folderId,
                dailyBackupEnabled = true,
            )
        }
    }

    suspend fun ensureFreshToken(config: GoogleDriveConfig): Result<GoogleDriveConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            if (config.accessToken.isNotBlank() && config.tokenExpiresAtEpochMs > now + 60_000L) {
                return@runCatching config
            }
            require(config.clientId.isNotBlank() && config.refreshToken.isNotBlank()) {
                "Google Drive session expired. Please reconnect your Google account."
            }
            val form = FormBody.Builder()
                .add("client_id", config.clientId.trim())
                .add("refresh_token", config.refreshToken.trim())
                .add("grant_type", "refresh_token")
                .build()
            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(form)
                .build()

            val tokens = okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "Google token refresh failed (HTTP ${resp.code}): $body" }
                json.decodeFromString<OAuthTokenResponse>(body)
            }
            config.copy(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken?.takeIf { it.isNotBlank() } ?: config.refreshToken,
                tokenExpiresAtEpochMs = now + (tokens.expiresInSec - 60L).coerceAtLeast(60L) * 1000L,
            )
        }
    }

    suspend fun ensureBackupFolder(
        accessToken: String,
        folderName: String = "Komnibus Backups",
    ): String = withContext(Dispatchers.IO) {
        val escapedName = folderName.replace("\\", "\\\\").replace("'", "\\'")
        val query = "name='$escapedName' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val searchUrl = "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("spaces", "drive")
            .build()

        val searchReq = Request.Builder()
            .url(searchUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        okHttpClient.newCall(searchReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val list = json.decodeFromString<DriveFileListResponse>(resp.body?.string().orEmpty())
                list.files.firstOrNull()?.id?.let { return@withContext it }
            }
        }

        val createMeta = JsonObject(
            mapOf(
                "name" to JsonPrimitive(folderName),
                "mimeType" to JsonPrimitive("application/vnd.google-apps.folder"),
            ),
        ).toString()
        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id,name")
            .header("Authorization", "Bearer $accessToken")
            .post(createMeta.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        okHttpClient.newCall(createReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Unable to create '$folderName' folder in Google Drive (HTTP ${resp.code})" }
            json.decodeFromString<GoogleDriveBackupFile>(body).id
        }
    }

    suspend fun uploadBackupFile(
        accessToken: String,
        folderId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): GoogleDriveBackupFile = withContext(Dispatchers.IO) {
        val boundary = "komnibus_drive_${UUID.randomUUID().toString().replace("-", "")}"
        val metadataJson = JsonObject(
            mapOf(
                "name" to JsonPrimitive(fileName),
                "parents" to JsonArray(listOf(JsonPrimitive(folderId))),
            ),
        ).toString()
        val multipartBytes = GoogleDriveOAuth.buildMultipartRelatedBody(
            boundary = boundary,
            metadataJson = metadataJson,
            contentMimeType = mimeType,
            fileBytes = bytes,
        )

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,size,createdTime")
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBytes.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Google Drive upload failed (HTTP ${resp.code}): $body" }
            json.decodeFromString<GoogleDriveBackupFile>(body)
        }
    }

    suspend fun listBackups(
        accessToken: String,
        folderId: String,
    ): List<GoogleDriveBackupFile> = withContext(Dispatchers.IO) {
        val query = "'$folderId' in parents and trashed=false"
        val url = "https://www.googleapis.com/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("orderBy", "createdTime desc")
            .addQueryParameter("pageSize", "50")
            .addQueryParameter("fields", "files(id,name,mimeType,size,createdTime)")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Failed to list Google Drive backups (HTTP ${resp.code})" }
            json.decodeFromString<DriveFileListResponse>(body).files
        }
    }

    suspend fun downloadFileBytes(
        accessToken: String,
        fileId: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "Failed to download backup from Google Drive (HTTP ${resp.code})" }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun deleteFile(
        accessToken: String,
        fileId: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId")
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()

        okHttpClient.newCall(req).execute().use { it.isSuccessful || it.code == 404 }
    }

    private fun fetchUserEmail(accessToken: String): String? = runCatching {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress,displayName)")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            json.decodeFromString<DriveAboutResponse>(resp.body?.string().orEmpty()).user?.emailAddress
        }
    }.getOrNull()
}
