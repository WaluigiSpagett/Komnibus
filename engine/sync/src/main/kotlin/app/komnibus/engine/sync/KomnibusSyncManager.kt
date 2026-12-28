package app.komnibus.engine.sync

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.documentfile.provider.DocumentFile
import app.komnibus.core.database.KomnibusTransactionRunner
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.SubscribedRepoDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.ReadingGuideItemEntity
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class WebDavConfig(
    val endpointUrl: String = "",
    val username: String = "",
    val password: String = "",
)

@Serializable
private data class PendingGoogleAuth(
    val clientId: String,
    val codeVerifier: String,
    val state: String,
)

data class SyncSummary(
    val worksCount: Int,
    val entriesCount: Int,
    val guidesCount: Int,
    val reposCount: Int = 0,
)

data class AutoSyncOffer(
    val repo: String,
    val token: String,
    val subfolder: String = "komnibus-sync",
)

data class WifiSyncSummary(
    val summary: SyncSummary,
    val autoSyncOffer: AutoSyncOffer? = null,
)

data class DailyBackupResult(
    val uploadedDriveFiles: List<String> = emptyList(),
    val savedLocalFiles: List<String> = emptyList(),
    val prunedCount: Int = 0,
    val worksCount: Int = 0,
    val entriesCount: Int = 0,
) {
    fun summaryMessage(): String {
        val destinations = buildList {
            if (uploadedDriveFiles.isNotEmpty()) add("Google Drive (${uploadedDriveFiles.size} file${if (uploadedDriveFiles.size == 1) "" else "s"})")
            if (savedLocalFiles.isNotEmpty()) add("Backup Folder (${savedLocalFiles.size} file${if (savedLocalFiles.size == 1) "" else "s"})")
        }.joinToString(" & ")
        val prunedPart = if (prunedCount > 0) ", pruned $prunedCount old" else ""
        return "Backed up $worksCount series ($entriesCount chapters) to $destinations$prunedPart."
    }
}

/**
 * Coordinates local-first Snapshot export/import, full Tachiyomi/Mihon `.tachibk` migration & export,
 * daily automatic Google Drive / SAF folder backups with retention pruning, and BYO WebDAV sync.
 */
@Singleton
class KomnibusSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transactionRunner: KomnibusTransactionRunner,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val readingGuideDao: ReadingGuideDao,
    private val pullListDao: PullListDao,
    private val repoDao: SubscribedRepoDao,
    private val notesDao: NotesDao,
    private val okHttpClient: OkHttpClient,
    private val googleDriveClient: GoogleDriveBackupClient,
    private val gitHubCrossDeviceSyncClient: GitHubCrossDeviceSyncClient,
    private val preferencesRepository: app.komnibus.core.datastore.UserPreferencesRepository,
    private val metadataOverrideStore: app.komnibus.core.datastore.WorkMetadataOverrideStore,
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val webDavKey = stringPreferencesKey("byo_webdav_config")
    private val googleDriveKey = stringPreferencesKey("google_drive_backup_config")
    private val pendingGoogleAuthKey = stringPreferencesKey("google_drive_pending_oauth")

    val webDavConfig: Flow<WebDavConfig> = dataStore.data.map { prefs ->
        prefs[webDavKey]?.let { runCatching { json.decodeFromString<WebDavConfig>(it) }.getOrNull() }
            ?: WebDavConfig()
    }

    val googleDriveConfig: Flow<GoogleDriveConfig> = dataStore.data.map { prefs ->
        prefs[googleDriveKey]?.let { runCatching { json.decodeFromString<GoogleDriveConfig>(it) }.getOrNull() }
            ?: GoogleDriveConfig()
    }

    suspend fun saveWebDavConfig(config: WebDavConfig) {
        dataStore.edit { it[webDavKey] = json.encodeToString(config) }
    }

    suspend fun saveGoogleDriveConfig(config: GoogleDriveConfig) {
        dataStore.edit { it[googleDriveKey] = json.encodeToString(config) }
        DailyBackupWorker.syncSchedule(
            context = context,
            enabled = config.dailyBackupEnabled && config.hasAnyDailyDestination,
            requiresNetwork = config.isConnected && config.localSafFolderUri.isBlank(),
        )
    }

    suspend fun beginGoogleDriveAuth(clientId: String): PkceAuthRequest {
        val cleanId = clientId.trim()
        require(cleanId.isNotBlank()) { "Enter your Google OAuth Client ID first." }
        val authReq = GoogleDriveOAuth.buildAuthorizeRequest(cleanId)
        val pending = PendingGoogleAuth(
            clientId = cleanId,
            codeVerifier = authReq.codeVerifier,
            state = authReq.state,
        )
        dataStore.edit { prefs ->
            prefs[pendingGoogleAuthKey] = json.encodeToString(pending)
            val existing = prefs[googleDriveKey]?.let {
                runCatching { json.decodeFromString<GoogleDriveConfig>(it) }.getOrNull()
            } ?: GoogleDriveConfig()
            prefs[googleDriveKey] = json.encodeToString(existing.copy(clientId = cleanId))
        }
        return authReq
    }

    suspend fun completeGoogleDriveAuth(callbackUri: Uri): Result<GoogleDriveConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val error = callbackUri.getQueryParameter("error")
            if (!error.isNullOrBlank()) {
                error("Google sign-in cancelled or denied ($error).")
            }
            val code = callbackUri.getQueryParameter("code")
                ?: error("Missing OAuth authorization code in redirect URI.")
            val returnedState = callbackUri.getQueryParameter("state")

            val pendingRaw = dataStore.data.first()[pendingGoogleAuthKey]
                ?: error("No pending Google Drive sign-in request found. Please start sign-in again.")
            val pending = json.decodeFromString<PendingGoogleAuth>(pendingRaw)
            check(returnedState == pending.state) { "OAuth state mismatch. Please retry Google Drive sign-in." }

            val exchanged = googleDriveClient.exchangeAuthCode(
                clientId = pending.clientId,
                authCode = code,
                codeVerifier = pending.codeVerifier,
            ).getOrThrow()

            val current = googleDriveConfig.first()
            val merged = current.copy(
                clientId = exchanged.clientId,
                accessToken = exchanged.accessToken,
                refreshToken = exchanged.refreshToken.ifBlank { current.refreshToken },
                tokenExpiresAtEpochMs = exchanged.tokenExpiresAtEpochMs,
                accountEmail = exchanged.accountEmail.ifBlank { current.accountEmail },
                folderId = exchanged.folderId,
                dailyBackupEnabled = true,
            )
            dataStore.edit { prefs ->
                prefs.remove(pendingGoogleAuthKey)
                prefs[googleDriveKey] = json.encodeToString(merged)
            }
            DailyBackupWorker.syncSchedule(
                context = context,
                enabled = true,
                requiresNetwork = merged.localSafFolderUri.isBlank(),
            )
            merged
        }
    }

    suspend fun disconnectGoogleDrive() {
        val current = googleDriveConfig.first()
        val updated = current.copy(
            accessToken = "",
            refreshToken = "",
            tokenExpiresAtEpochMs = 0L,
            accountEmail = "",
            folderId = "",
            dailyBackupEnabled = current.localSafFolderUri.isNotBlank() && current.dailyBackupEnabled,
        )
        saveGoogleDriveConfig(updated)
    }

    suspend fun updateDailyBackupSettings(
        dailyEnabled: Boolean? = null,
        includeTachibk: Boolean? = null,
        includeKomnibusJson: Boolean? = null,
        retentionCount: Int? = null,
        localSafFolderUri: String? = null,
        clientId: String? = null,
    ) {
        val cur = googleDriveConfig.first()
        val updated = cur.copy(
            dailyBackupEnabled = dailyEnabled ?: cur.dailyBackupEnabled,
            includeTachibk = includeTachibk ?: cur.includeTachibk,
            includeKomnibusJson = includeKomnibusJson ?: cur.includeKomnibusJson,
            retentionCount = (retentionCount ?: cur.retentionCount).coerceIn(1, 30),
            localSafFolderUri = localSafFolderUri ?: cur.localSafFolderUri,
            clientId = clientId?.trim() ?: cur.clientId,
        )
        saveGoogleDriveConfig(updated)
    }

    suspend fun exportLocalSnapshot(includePartyTokens: Boolean = true): KomnibusSyncSnapshot = withContext(Dispatchers.IO) {
        KomnibusSyncSnapshot(
            schemaVersion = 2,
            exportedAtEpochMs = System.currentTimeMillis(),
            works = workDao.getAll().map { it.toDomain() },
            entries = entryDao.getAll().map { it.toDomain() },
            guides = readingGuideDao.getAllGuides().map { it.toDomain() },
            guideItems = readingGuideDao.getAllItems().map { it.toDomain() },
            pullRules = pullListDao.observeRules().first().map { it.toDomain() },
            repos = repoDao.observeAll().first().map { it.toDomain() },
            notesParties = notesDao.getAllParties().map { party ->
                val domain = party.toDomain()
                if (includePartyTokens) domain else domain.copy(githubToken = "")
            },
            pageNotes = notesDao.getAllNotes().map { it.toDomain() },
            noteReplies = notesDao.getAllReplies().map { it.toDomain() },
            noteReactions = notesDao.getAllReactions().map { it.toDomain() },
            workReadingStatuses = preferencesRepository.preferences.first().workReadingStatuses,
            customShelves = preferencesRepository.preferences.first().customShelves,
            workShelves = preferencesRepository.preferences.first().workShelves,
            pageBookmarks = preferencesRepository.preferences.first().pageBookmarks,
            metadataOverrides = metadataOverrideStore.overrides.value,
        )
    }

    private suspend fun exportLocalWifiSnapshot(): KomnibusSyncSnapshot {
        val prefs = preferencesRepository.preferences.first()
        val ghCfg = if (prefs.githubSyncRepo.isNotBlank() && prefs.githubSyncToken.isNotBlank()) {
            SyncedGitHubSyncConfig(
                repo = prefs.githubSyncRepo,
                token = prefs.githubSyncToken,
                subfolder = prefs.githubSyncSubfolder,
                autoEnabled = prefs.githubSyncAutoEnabled,
            )
        } else {
            null
        }
        return exportLocalSnapshot(includePartyTokens = true)
            .withoutHiddenLockedShelves(prefs.lockedShelves)
            .copy(localWifiGitHubSyncConfig = ghCfg)
    }

    suspend fun exportCrossDeviceSnapshot(): KomnibusSyncSnapshot {
        val prefs = preferencesRepository.preferences.first()
        return exportLocalSnapshot(includePartyTokens = false)
            .withoutHiddenLockedShelves(prefs.lockedShelves)
            .sanitizedForRemoteSync()
    }

    suspend fun syncWithGitHubRepo(
        ownerRepo: String? = null,
        token: String? = null,
        subfolder: String? = null,
        isAutomatic: Boolean = false,
    ): Result<SyncSummary> = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferences.first()
        if (isAutomatic) {
            if (!prefs.githubSyncAutoEnabled || prefs.incognitoMode) {
                return@withContext Result.success(SyncSummary(0, 0, 0, 0))
            }
            val now = System.currentTimeMillis()
            if (now - prefs.githubSyncLastAtEpochMs < 5 * 60_000L) {
                return@withContext Result.success(SyncSummary(0, 0, 0, 0))
            }
        }
        val targetRepo = (ownerRepo ?: prefs.githubSyncRepo).trim()
        val targetToken = (token ?: prefs.githubSyncToken).trim()
        val targetFolder = (subfolder ?: prefs.githubSyncSubfolder).trim().ifBlank { "komnibus-sync" }
        val localBase = exportCrossDeviceSnapshot()
        val encryptedTokens = if (targetToken.isNotBlank()) {
            notesDao.getAllParties()
                .filter { it.githubToken.isNotBlank() }
                .associate { party ->
                    val key = SyncSecretCrypto.derivePartyTokenKey(targetToken, party.partyId)
                    party.partyId to SyncSecretCrypto.encryptString(party.githubToken, key, aad = party.partyId)
                }
        } else {
            emptyMap()
        }
        val local = localBase.copy(encryptedPartyTokens = encryptedTokens)
        gitHubCrossDeviceSyncClient.syncSnapshot(targetRepo, targetToken, targetFolder, local).map { merged ->
            val restoredParties = merged.notesParties.map { party ->
                if (party.githubToken.isNotBlank()) {
                    party
                } else {
                    val envelope = merged.encryptedPartyTokens[party.partyId].orEmpty()
                    val decrypted = if (envelope.isNotBlank() && targetToken.isNotBlank()) {
                        val key = SyncSecretCrypto.derivePartyTokenKey(targetToken, party.partyId)
                        SyncSecretCrypto.decryptString(envelope, key, aad = party.partyId).orEmpty()
                    } else {
                        ""
                    }
                    party.copy(githubToken = decrypted)
                }
            }
            persistSnapshot(merged.copy(notesParties = restoredParties))
            preferencesRepository.markGitHubSynced(System.currentTimeMillis())
            SyncSummary(merged.works.size, merged.entries.size, merged.guides.size, merged.repos.size)
        }
    }

    suspend fun syncWithLocalWifiQr(qrPayload: String): Result<WifiSyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = LocalWifiSyncServer.parseQr(qrPayload)
                ?: error("Invalid Komnibus Wi-Fi sync QR code.")
            val sessionKey = parsed.sessionKey
            val merged = if (sessionKey != null) {
                val local = exportLocalWifiSnapshot()
                val encryptedBody = SyncSecretCrypto.encryptBytes(
                    json.encodeToString(local).toByteArray(Charsets.UTF_8),
                    sessionKey,
                )
                val req = Request.Builder()
                    .url(parsed.endpointUrl)
                    .post(encryptedBody.toRequestBody("application/octet-stream".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Wi-Fi sync failed: HTTP ${resp.code}" }
                    val respBytes = resp.body?.bytes() ?: ByteArray(0)
                    val plainBytes = SyncSecretCrypto.decryptBytes(respBytes, sessionKey)
                        ?: error("Wi-Fi sync decryption failed.")
                    json.decodeFromString<KomnibusSyncSnapshot>(String(plainBytes, Charsets.UTF_8))
                }
            } else {
                val local = exportCrossDeviceSnapshot()
                val bodyJson = json.encodeToString(local)
                val req = Request.Builder()
                    .url(parsed.endpointUrl)
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Wi-Fi sync failed: HTTP ${resp.code}" }
                    json.decodeFromString<KomnibusSyncSnapshot>(resp.body?.string().orEmpty())
                }
            }
            persistSnapshot(merged)
            val summary = SyncSummary(merged.works.size, merged.entries.size, merged.guides.size, merged.repos.size)
            WifiSyncSummary(summary = summary, autoSyncOffer = buildAutoSyncOfferIfEligible())
        }
    }

    suspend fun startLocalWifiSyncHost(
        onPeerSynced: (WifiSyncSummary) -> Unit = {},
    ): Result<ActiveWifiSyncSession> {
        val hostSnap = exportLocalWifiSnapshot()
        return LocalWifiSyncServer.startOneShot(
            hostSnapshotProvider = { hostSnap },
            onMerged = { merged ->
                val result = kotlinx.coroutines.runBlocking {
                    persistSnapshot(merged)
                    val summary = SyncSummary(merged.works.size, merged.entries.size, merged.guides.size, merged.repos.size)
                    WifiSyncSummary(summary = summary, autoSyncOffer = buildAutoSyncOfferIfEligible())
                }
                onPeerSynced(result)
            },
        )
    }

    private suspend fun buildAutoSyncOfferIfEligible(): AutoSyncOffer? {
        val prefs = preferencesRepository.preferences.first()
        val party = notesDao.getActiveParty()
        return resolveAutoSyncOffer(
            githubSyncAutoEnabled = prefs.githubSyncAutoEnabled,
            githubSyncRepo = prefs.githubSyncRepo,
            githubSyncToken = prefs.githubSyncToken,
            githubSyncSubfolder = prefs.githubSyncSubfolder,
            partyRepoOwner = party?.repoOwner,
            partyRepoName = party?.repoName,
            partyGithubToken = party?.githubToken,
        )
    }

    suspend fun exportSnapshotToUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = exportLocalSnapshot()
            val payload = json.encodeToString(snapshot)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            } ?: error("Unable to open destination file")
            SyncSummary(snapshot.works.size, snapshot.entries.size, snapshot.guides.size, snapshot.repos.size)
        }
    }

    suspend fun exportMihonBackupToUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = exportLocalSnapshot()
            val tachibkBytes = MihonBackupExporter.encodeTachibk(snapshot)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(tachibkBytes)
            } ?: error("Unable to open destination .tachibk file")
            SyncSummary(snapshot.works.size, snapshot.entries.size, snapshot.guides.size, snapshot.repos.size)
        }
    }

    /**
     * Writes a timestamped `.tachibk` archive into `cacheDir/backups/` ready to hand off directly
     * to Android's native "Save to Google Drive" sheet (zero OAuth setup required).
     */
    suspend fun prepareShareableTachibkFile(): Result<java.io.File> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = exportLocalSnapshot()
            val bytes = MihonBackupExporter.encodeTachibk(snapshot)
            val dateStamp = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val dir = java.io.File(context.cacheDir, "backups").apply { mkdirs() }
            dir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 24L * 60 * 60 * 1000) old.delete()
            }
            java.io.File(dir, "komnibus-$dateStamp.tachibk").apply { writeBytes(bytes) }
        }
    }

    suspend fun importSnapshotFromUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    total += r
                    check(total <= 50 * 1024 * 1024) { "Snapshot file exceeds 50 MB safety limit" }
                    out.write(buf, 0, r)
                }
                out.toByteArray()
            } ?: error("Unable to read snapshot file")
            val remote = json.decodeFromString<KomnibusSyncSnapshot>(rawBytes.toString(Charsets.UTF_8))
            val merged = SyncMergeEngine.merge(exportLocalSnapshot(), remote)
            persistSnapshot(merged)
            SyncSummary(merged.works.size, merged.entries.size, merged.guides.size, merged.repos.size)
        }
    }

    suspend fun importMihonBackupFromUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val imported = context.contentResolver.openInputStream(uri)?.use { stream ->
                MihonBackupImporter.parseTachibk(stream)
            } ?: error("Unable to open .tachibk backup")
            mergeImportedMihonBackup(imported)
        }
    }

    private suspend fun mergeImportedMihonBackup(imported: ImportedMihonBackup): SyncSummary {
        val remoteSnap = KomnibusSyncSnapshot(
            exportedAtEpochMs = System.currentTimeMillis(),
            works = imported.works,
            entries = imported.entries,
            repos = imported.repos,
        )
        val merged = SyncMergeEngine.merge(exportLocalSnapshot(), remoteSnap)
        persistSnapshot(merged)
        return SyncSummary(
            worksCount = imported.works.size,
            entriesCount = imported.entries.size,
            guidesCount = 0,
            reposCount = imported.repos.size,
        )
    }

    /**
     * Runs a daily backup to Google Drive (if connected) and/or local SAF backup folder (if configured),
     * writing Tachiyomi/Mihon `.tachibk` and/or Komnibus `.komnibus.json` backups and pruning older copies.
     */
    suspend fun runDailyBackupNow(): Result<DailyBackupResult> = withContext(Dispatchers.IO) {
        runCatching {
            var cfg = googleDriveConfig.first()
            require(cfg.hasAnyDailyDestination) {
                "Connect Google Drive or choose a Backup Folder before running a backup."
            }
            val wantTachibk = cfg.includeTachibk || !cfg.includeKomnibusJson
            val wantJson = cfg.includeKomnibusJson

            val snapshot = exportLocalSnapshot()
            val dateStamp = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val tachibkName = "komnibus-$dateStamp.tachibk"
            val jsonName = "komnibus-$dateStamp.komnibus.json"
            val tachibkBytes = if (wantTachibk) MihonBackupExporter.encodeTachibk(snapshot) else null
            val jsonBytes = if (wantJson) json.encodeToString(snapshot).toByteArray(Charsets.UTF_8) else null

            val uploadedDrive = mutableListOf<String>()
            val savedLocal = mutableListOf<String>()
            val destinationErrors = mutableListOf<String>()
            var pruned = 0

            // 1. Google Drive REST API v3 upload + retention pruning (isolated so offline state never blocks local SAF)
            if (cfg.isConnected) {
                runCatching {
                    cfg = googleDriveClient.ensureFreshToken(cfg).getOrThrow()
                    val folderId = cfg.folderId.ifBlank {
                        googleDriveClient.ensureBackupFolder(cfg.accessToken, cfg.folderName)
                    }
                    cfg = cfg.copy(folderId = folderId)

                    if (tachibkBytes != null) {
                        googleDriveClient.uploadBackupFile(
                            accessToken = cfg.accessToken,
                            folderId = folderId,
                            fileName = tachibkName,
                            mimeType = "application/octet-stream",
                            bytes = tachibkBytes,
                        )
                        uploadedDrive += tachibkName
                    }
                    if (jsonBytes != null) {
                        googleDriveClient.uploadBackupFile(
                            accessToken = cfg.accessToken,
                            folderId = folderId,
                            fileName = jsonName,
                            mimeType = "application/json",
                            bytes = jsonBytes,
                        )
                        uploadedDrive += jsonName
                    }

                    val allDriveFiles = googleDriveClient.listBackups(cfg.accessToken, folderId)
                    val toDelete = GoogleDriveOAuth.selectFilesToPrune(allDriveFiles, cfg.retentionCount)
                    for (oldFile in toDelete) {
                        if (googleDriveClient.deleteFile(cfg.accessToken, oldFile.id)) {
                            pruned += 1
                        }
                    }
                }.onFailure { err ->
                    destinationErrors += "Google Drive: ${err.message ?: "upload failed"}"
                }
            }

            // 2. Optional SAF folder daily backup (works with local folders or Google Drive sync apps)
            if (cfg.localSafFolderUri.isNotBlank()) {
                runCatching {
                    val treeUri = Uri.parse(cfg.localSafFolderUri)
                    val folder = DocumentFile.fromTreeUri(context, treeUri)
                        ?: error("Backup folder is unavailable — please pick the folder again.")
                    check(folder.canWrite()) { "Write permission to backup folder was revoked — please re-select it." }
                    if (tachibkBytes != null) {
                        writeDocumentFile(folder, tachibkName, "application/octet-stream", tachibkBytes)
                        savedLocal += tachibkName
                    }
                    if (jsonBytes != null) {
                        writeDocumentFile(folder, jsonName, "application/json", jsonBytes)
                        savedLocal += jsonName
                    }
                    pruned += pruneSafFolder(folder, cfg.retentionCount)
                }.onFailure { err ->
                    destinationErrors += "Local Folder: ${err.message ?: "write failed"}"
                }
            }

            if (uploadedDrive.isEmpty() && savedLocal.isEmpty()) {
                error(destinationErrors.joinToString("; ").ifBlank { "No backup files could be written." })
            }

            val result = DailyBackupResult(
                uploadedDriveFiles = uploadedDrive,
                savedLocalFiles = savedLocal,
                prunedCount = pruned,
                worksCount = snapshot.works.size,
                entriesCount = snapshot.entries.size,
            )

            saveGoogleDriveConfig(
                cfg.copy(
                    lastBackupEpochMs = System.currentTimeMillis(),
                    lastBackupSummary = result.summaryMessage(),
                ),
            )
            result
        }
    }

    suspend fun listGoogleDriveBackups(): Result<List<GoogleDriveBackupFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val rawCfg = googleDriveConfig.first()
            require(rawCfg.isConnected) { "Connect Google Drive first." }
            val fresh = googleDriveClient.ensureFreshToken(rawCfg).getOrThrow()
            val folderId = fresh.folderId.ifBlank {
                googleDriveClient.ensureBackupFolder(fresh.accessToken, fresh.folderName)
            }
            if (fresh != rawCfg || folderId != fresh.folderId) {
                saveGoogleDriveConfig(fresh.copy(folderId = folderId))
            }
            googleDriveClient.listBackups(fresh.accessToken, folderId)
        }
    }

    suspend fun restoreFromGoogleDrive(file: GoogleDriveBackupFile): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val rawCfg = googleDriveConfig.first()
            val fresh = googleDriveClient.ensureFreshToken(rawCfg).getOrThrow()
            val bytes = googleDriveClient.downloadFileBytes(fresh.accessToken, file.id)
            if (file.isTachibk) {
                val imported = MihonBackupImporter.parseTachibk(ByteArrayInputStream(bytes))
                mergeImportedMihonBackup(imported)
            } else {
                val remote = json.decodeFromString<KomnibusSyncSnapshot>(bytes.toString(Charsets.UTF_8))
                val merged = SyncMergeEngine.merge(exportLocalSnapshot(), remote)
                persistSnapshot(merged)
                SyncSummary(merged.works.size, merged.entries.size, merged.guides.size, merged.repos.size)
            }
        }
    }

    private fun writeDocumentFile(
        folder: DocumentFile,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ) {
        folder.findFile(fileName)?.delete()
        val created = folder.createFile(mimeType, fileName) ?: error("Unable to create $fileName in backup folder")
        context.contentResolver.openOutputStream(created.uri)?.use { out ->
            out.write(bytes)
        } ?: error("Unable to write $fileName in backup folder")
    }

    private fun pruneSafFolder(folder: DocumentFile, keepCount: Int): Int {
        val safeKeep = keepCount.coerceAtLeast(1)
        val children = folder.listFiles()
            .filter { it.isFile && it.name != null }
            .sortedByDescending { it.lastModified() }
        val oldTachibk = children.filter { it.name!!.endsWith(".tachibk", ignoreCase = true) }.drop(safeKeep)
        val oldJson = children.filter { it.name!!.endsWith(".komnibus.json", ignoreCase = true) }.drop(safeKeep)
        var deleted = 0
        for (doc in oldTachibk + oldJson) {
            if (doc.delete()) deleted += 1
        }
        return deleted
    }

    /**
     * Two-way BYO cloud sync over WebDAV / Nextcloud:
     * 1. GET remote `komnibus_sync_v1.json` (if it exists)
     * 2. Merge local + remote using "max progress wins"
     * 3. Persist merged state locally and PUT merged snapshot back to WebDAV
     */
    suspend fun syncWithWebDav(): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cfg = webDavConfig.first()
            val baseUrl = cfg.endpointUrl.trim().trimEnd('/')
            require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
                "Configure a valid WebDAV URL first."
            }
            val fileUrl = if (baseUrl.endsWith(".json")) baseUrl else "$baseUrl/komnibus_sync_v1.json"
            val authHeader = cfg.username.takeIf { it.isNotBlank() }?.let { Credentials.basic(it, cfg.password) }

            val local = exportCrossDeviceSnapshot()
            val getReq = Request.Builder().url(fileUrl).apply {
                if (authHeader != null) header("Authorization", authHeader)
            }.get().build()

            val remote: KomnibusSyncSnapshot? = okHttpClient.newCall(getReq).execute().use { resp ->
                when {
                    resp.isSuccessful -> {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) json.decodeFromString<KomnibusSyncSnapshot>(body) else null
                    }
                    resp.code == 404 -> null
                    else -> error("WebDAV GET failed: HTTP ${resp.code}")
                }
            }

            val merged = if (remote != null) SyncMergeEngine.merge(local, remote) else local
            persistSnapshot(merged)

            val putBody = json.encodeToString(merged).toRequestBody("application/json; charset=utf-8".toMediaType())
            val putReq = Request.Builder().url(fileUrl).apply {
                if (authHeader != null) header("Authorization", authHeader)
            }.put(putBody).build()

            okHttpClient.newCall(putReq).execute().use { resp ->
                check(resp.isSuccessful || resp.code == 201 || resp.code == 204) {
                    "WebDAV PUT failed: HTTP ${resp.code}"
                }
            }

            SyncSummary(merged.works.size, merged.entries.size, merged.guides.size, merged.repos.size)
        }
    }

    private suspend fun persistSnapshot(snapshot: KomnibusSyncSnapshot) {
        transactionRunner.runInTransaction {
            if (snapshot.works.isNotEmpty()) {
                workDao.upsertAll(snapshot.works.map { it.toEntity() })
            }
            if (snapshot.entries.isNotEmpty()) {
                entryDao.upsertAll(snapshot.entries.map { it.toEntity() })
            }
            snapshot.guides.forEach { readingGuideDao.upsertGuide(it.toEntity()) }
            if (snapshot.guideItems.isNotEmpty()) {
                readingGuideDao.upsertItems(
                    snapshot.guideItems.map { item ->
                        ReadingGuideItemEntity(
                            id = item.id,
                            guideId = item.guideId,
                            orderIndex = item.orderIndex,
                            tier = item.tier,
                            canonical = item.canonical,
                            note = item.note,
                            boundEntryId = item.boundEntryId,
                            isCompleted = item.isCompleted,
                        )
                    },
                )
            }
            snapshot.pullRules.forEach { pullListDao.upsertRule(it.toEntity()) }
            snapshot.repos.forEach { repoDao.upsert(it.toEntity()) }
            if (snapshot.notesParties.isNotEmpty()) {
                val existingTokensByPartyId = notesDao.getAllParties().associate { it.partyId to it.githubToken }
                notesDao.upsertParties(
                    snapshot.notesParties.map { incoming ->
                        val preservedToken = incoming.githubToken.ifBlank {
                            existingTokensByPartyId[incoming.partyId].orEmpty()
                        }
                        incoming.copy(githubToken = preservedToken).toEntity()
                    },
                )
            }
            if (snapshot.pageNotes.isNotEmpty()) {
                notesDao.upsertNotes(snapshot.pageNotes.map { it.toEntity() })
            }
            if (snapshot.noteReplies.isNotEmpty()) {
                notesDao.upsertReplies(snapshot.noteReplies.map { it.toEntity() })
            }
            if (snapshot.noteReactions.isNotEmpty()) {
                notesDao.upsertReactions(snapshot.noteReactions.map { it.toEntity() })
            }
        }
        val currentPrefs = preferencesRepository.preferences.first()
        if (snapshot.workReadingStatuses.isNotEmpty()) {
            val mergedStatuses = LinkedHashMap(currentPrefs.workReadingStatuses)
            snapshot.workReadingStatuses.forEach { (wid, st) ->
                if (st != app.komnibus.core.model.ReadingStatus.NONE) mergedStatuses[wid] = st
            }
            preferencesRepository.replaceWorkReadingStatuses(mergedStatuses)
        }
        if (snapshot.customShelves.isNotEmpty() || snapshot.workShelves.isNotEmpty()) {
            val mergedShelves = (currentPrefs.customShelves + snapshot.customShelves).distinct().sorted()
            val mergedWorkShelves = LinkedHashMap(currentPrefs.workShelves)
            snapshot.workShelves.forEach { (wid, sh) ->
                mergedWorkShelves[wid] = (mergedWorkShelves[wid] ?: emptySet()) + sh
            }
            preferencesRepository.replaceCustomAndWorkShelves(mergedShelves, mergedWorkShelves)
        }
        if (snapshot.pageBookmarks.isNotEmpty()) {
            val mergedBookmarks = LinkedHashMap(currentPrefs.pageBookmarks)
            snapshot.pageBookmarks.forEach { (eid, pages) ->
                mergedBookmarks[eid] = (mergedBookmarks[eid] ?: emptySet()) + pages
            }
            preferencesRepository.replacePageBookmarks(mergedBookmarks)
        }
        if (snapshot.metadataOverrides.isNotEmpty()) {
            metadataOverrideStore.mergeAll(snapshot.metadataOverrides)
        }
        snapshot.localWifiGitHubSyncConfig
            ?.takeIf { it.repo.isNotBlank() && it.token.isNotBlank() }
            ?.let { cfg ->
                if (currentPrefs.githubSyncRepo.isBlank() || currentPrefs.githubSyncToken.isBlank()) {
                    preferencesRepository.saveGitHubSyncConfig(
                        repo = cfg.repo,
                        token = cfg.token,
                        subfolder = cfg.subfolder,
                        autoEnabled = cfg.autoEnabled,
                    )
                }
            }
    }

    companion object {
        fun resolveAutoSyncOffer(
            githubSyncAutoEnabled: Boolean,
            githubSyncRepo: String,
            githubSyncToken: String,
            githubSyncSubfolder: String,
            partyRepoOwner: String?,
            partyRepoName: String?,
            partyGithubToken: String?,
        ): AutoSyncOffer? {
            if (githubSyncAutoEnabled) return null
            val subfolder = githubSyncSubfolder.ifBlank { "komnibus-sync" }
            if (githubSyncRepo.isNotBlank() && githubSyncToken.isNotBlank()) {
                return AutoSyncOffer(
                    repo = githubSyncRepo.trim(),
                    token = githubSyncToken.trim(),
                    subfolder = subfolder,
                )
            }
            if (!partyRepoOwner.isNullOrBlank() && !partyRepoName.isNullOrBlank() && !partyGithubToken.isNullOrBlank()) {
                return AutoSyncOffer(
                    repo = "${partyRepoOwner.trim()}/${partyRepoName.trim()}",
                    token = partyGithubToken.trim(),
                    subfolder = subfolder,
                )
            }
            return null
        }
    }
}
