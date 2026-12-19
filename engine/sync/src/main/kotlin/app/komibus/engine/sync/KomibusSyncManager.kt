package app.komibus.engine.sync

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.dao.SubscribedRepoDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.ReadingGuideItemEntity
import app.komibus.core.database.entity.toDomain
import app.komibus.core.database.entity.toEntity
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
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class WebDavConfig(
    val endpointUrl: String = "",
    val username: String = "",
    val password: String = "",
)

data class SyncSummary(
    val worksCount: Int,
    val entriesCount: Int,
    val guidesCount: Int,
)

/**
 * Coordinates local-first Snapshot export/import, Mihon `.tachibk` migration,
 * and BYO WebDAV / Nextcloud two-way merge sync.
 */
@Singleton
class KomibusSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val readingGuideDao: ReadingGuideDao,
    private val pullListDao: PullListDao,
    private val repoDao: SubscribedRepoDao,
    private val okHttpClient: OkHttpClient,
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val webDavKey = stringPreferencesKey("byo_webdav_config")

    val webDavConfig: Flow<WebDavConfig> = dataStore.data.map { prefs ->
        prefs[webDavKey]?.let { runCatching { json.decodeFromString<WebDavConfig>(it) }.getOrNull() }
            ?: WebDavConfig()
    }

    suspend fun saveWebDavConfig(config: WebDavConfig) {
        dataStore.edit { it[webDavKey] = json.encodeToString(config) }
    }

    suspend fun exportLocalSnapshot(): KomibusSyncSnapshot = withContext(Dispatchers.IO) {
        KomibusSyncSnapshot(
            schemaVersion = 1,
            exportedAtEpochMs = System.currentTimeMillis(),
            works = workDao.getAll().map { it.toDomain() },
            entries = entryDao.getAll().map { it.toDomain() },
            guides = readingGuideDao.getAllGuides().map { it.toDomain() },
            guideItems = readingGuideDao.getAllItems().map { it.toDomain() },
            pullRules = pullListDao.observeRules().first().map { it.toDomain() },
            repos = repoDao.observeAll().first().map { it.toDomain() },
        )
    }

    suspend fun exportSnapshotToUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = exportLocalSnapshot()
            val payload = json.encodeToString(snapshot)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            } ?: error("Unable to open destination file")
            SyncSummary(snapshot.works.size, snapshot.entries.size, snapshot.guides.size)
        }
    }

    suspend fun importSnapshotFromUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: error("Unable to read snapshot file")
            val remote = json.decodeFromString<KomibusSyncSnapshot>(raw)
            val merged = SyncMergeEngine.merge(exportLocalSnapshot(), remote)
            persistSnapshot(merged)
            SyncSummary(merged.works.size, merged.entries.size, merged.guides.size)
        }
    }

    suspend fun importMihonBackupFromUri(uri: Uri): Result<SyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val imported = context.contentResolver.openInputStream(uri)?.use { stream ->
                MihonBackupImporter.parseTachibk(stream)
            } ?: error("Unable to open .tachibk backup")

            val remoteSnap = KomibusSyncSnapshot(
                exportedAtEpochMs = System.currentTimeMillis(),
                works = imported.works,
                entries = imported.entries,
            )
            val merged = SyncMergeEngine.merge(exportLocalSnapshot(), remoteSnap)
            persistSnapshot(merged)
            SyncSummary(imported.works.size, imported.entries.size, 0)
        }
    }

    /**
     * Two-way BYO cloud sync over WebDAV / Nextcloud:
     * 1. GET remote `komibus_sync_v1.json` (if it exists)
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
            val fileUrl = if (baseUrl.endsWith(".json")) baseUrl else "$baseUrl/komibus_sync_v1.json"
            val authHeader = cfg.username.takeIf { it.isNotBlank() }?.let { Credentials.basic(it, cfg.password) }

            val local = exportLocalSnapshot()
            val getReq = Request.Builder().url(fileUrl).apply {
                if (authHeader != null) header("Authorization", authHeader)
            }.get().build()

            val remote: KomibusSyncSnapshot? = okHttpClient.newCall(getReq).execute().use { resp ->
                when {
                    resp.isSuccessful -> {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) json.decodeFromString<KomibusSyncSnapshot>(body) else null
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

            SyncSummary(merged.works.size, merged.entries.size, merged.guides.size)
        }
    }

    private suspend fun persistSnapshot(snapshot: KomibusSyncSnapshot) {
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
    }
}
