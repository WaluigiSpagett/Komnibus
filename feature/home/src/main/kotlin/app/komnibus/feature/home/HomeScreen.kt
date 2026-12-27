package app.komnibus.feature.home

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.PullListDao
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.datastore.ComputedReadingStats
import app.komnibus.core.datastore.ReadingHistoryEntry
import app.komnibus.core.datastore.ReadingStatsCalculator
import app.komnibus.core.datastore.ReadingStatsStore
import app.komnibus.core.datastore.UserPreferences
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.DarkThemePalette
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.core.model.LightThemePalette
import app.komnibus.core.model.PullReleaseItem
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ThemeColorMode
import app.komnibus.core.model.Work
import app.komnibus.core.network.NetworkConnectivityObserver
import app.komnibus.core.ui.components.AppearanceBottomSheet
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.ComicPosterCard
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.components.HalftoneFadeDirection
import app.komnibus.core.ui.components.HeroContinueCard
import app.komnibus.core.ui.components.comicPanelFrameShadow
import app.komnibus.core.ui.theme.LocalKomnibusIsDark
import app.komnibus.core.ui.theme.LocalKomnibusStyle
import app.komnibus.core.ui.components.KomnibusBrandWordmark
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.SectionHeader
import app.komnibus.engine.downloader.KomnibusDownloadManager
import app.komnibus.engine.downloader.StorageBreakdown
import app.komnibus.engine.metadata.BuiltInCalendarFetcher
import app.komnibus.engine.metadata.CommunityRepoSyncEngine
import app.komnibus.engine.metadata.HomePullHighlightsSelector
import app.komnibus.engine.resolver.GuideCoverResolver
import app.komnibus.engine.sync.AppReleaseInfo
import app.komnibus.engine.sync.GitHubUpdateChecker
import app.komnibus.engine.sync.LocalCrashLogStore
import app.komnibus.engine.sync.UpdateCheckState
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.SourceRegistry
import app.komnibus.source.api.WorkStub
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class ContinueReadingItem(
    val entry: Entry,
    val sourceId: String,
    val workTitle: String,
    val coverUrl: String?,
    val guideId: String? = null,
    val guideItemId: String? = null,
    val guideTitle: String? = null,
)

data class HomeUiState(
    val continueReading: List<ContinueReadingItem> = emptyList(),
    val pullDrops: List<PullReleaseItem> = emptyList(),
    val pinnedGuides: List<ReadingGuide> = emptyList(),
    val discoveredWorks: List<WorkStub> = emptyList(),
    val downloadItems: List<DownloadQueueItem> = emptyList(),
    val storageBreakdown: StorageBreakdown = StorageBreakdown(),
    val currentAppVersion: String = "",
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val hasCrashLog: Boolean = false,
    val crashLogTimestampMs: Long? = null,
    val activeSourceCount: Int = 0,
    val isOffline: Boolean = false,
    val isLoaded: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val entryDao: EntryDao,
    private val workDao: WorkDao,
    pullListDao: PullListDao,
    readingGuideDao: ReadingGuideDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val sourceRegistry: SourceRegistry,
    private val guideCoverResolver: GuideCoverResolver,
    private val downloadManager: KomnibusDownloadManager,
    private val syncManager: app.komnibus.engine.sync.KomnibusSyncManager,
    private val updateChecker: GitHubUpdateChecker,
    private val readingStatsStore: ReadingStatsStore,
    private val communityRepoSyncEngine: CommunityRepoSyncEngine,
    connectivityObserver: NetworkConnectivityObserver,
) : ViewModel() {
    val readingHistoryState = readingStatsStore.state
    val isQueuePaused: StateFlow<Boolean> = downloadManager.isQueuePaused
    private val hiddenShelvesUnlockedFlow = MutableStateFlow(false)
    private val perSeriesStorageFlow = MutableStateFlow<List<SeriesStorageDisplayItem>>(emptyList())
    val perSeriesStorage: StateFlow<List<SeriesStorageDisplayItem>> = perSeriesStorageFlow

    fun setHiddenShelvesUnlocked(unlocked: Boolean) {
        hiddenShelvesUnlockedFlow.value = unlocked
    }

    fun refreshPerSeriesStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            val worksById = runCatching { workDao.getAll().associateBy { it.id } }.getOrDefault(emptyMap())
            perSeriesStorageFlow.value = downloadManager.computePerSeriesStorage().map { usage ->
                SeriesStorageDisplayItem(
                    usage = usage,
                    title = worksById[usage.workId]?.title ?: "Series (${usage.workId.take(6)})",
                )
            }
        }
    }

    fun togglePauseQueue() {
        viewModelScope.launch {
            if (downloadManager.isQueuePaused.value) {
                val map = runCatching { workDao.getAll().associate { it.id to it.sourceId } }.getOrDefault(emptyMap())
                downloadManager.resumeQueue(map)
            } else {
                downloadManager.pauseQueue()
            }
        }
    }

    fun moveDownloadToFront(item: DownloadQueueItem) {
        viewModelScope.launch {
            downloadManager.moveToFront(
                entryId = item.entry.id,
                sourceId = item.sourceId,
                workId = item.entry.workId,
                entryKey = item.entry.sourceKey,
            )
        }
    }

    fun setAutoDeletePolicy(policy: app.komnibus.core.model.AutoDeleteReadPolicy) {
        viewModelScope.launch { preferencesRepository.setAutoDeleteReadPolicy(policy) }
    }

    fun clearAllReadDownloads(onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val localSrcIds = sourceRegistry.sources.value
                .filter { SourceCapability.OFFLINE_LOCAL in it.capabilities }
                .map { it.id }
                .toSet()
            val localWorkIds = runCatching {
                workDao.getAll().filter { it.sourceId in localSrcIds || it.sourceId.startsWith("local:") }.map { it.id }.toSet()
            }.getOrDefault(emptySet())
            val count = downloadManager.clearAllReadDownloads(localWorkIds)
            refreshStorageAndDiagnostics()
            refreshPerSeriesStorage()
            onDone(count)
        }
    }

    fun deleteSeriesDownloads(workId: String) {
        viewModelScope.launch {
            downloadManager.deleteAllDownloadsForWork(workId)
            refreshStorageAndDiagnostics()
            refreshPerSeriesStorage()
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAppLockEnabled(enabled) }
    }

    fun setAppLockTimeout(timeout: app.komnibus.core.model.AppLockTimeout) {
        viewModelScope.launch { preferencesRepository.setAppLockTimeout(timeout) }
    }

    fun setAppLockPinHash(pinHash: String?) {
        viewModelScope.launch { preferencesRepository.setAppLockPinHash(pinHash) }
    }

    fun setEInkModeEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setEInkModeEnabled(enabled) }
    }

    suspend fun saveAndSyncGitHub(
        repo: String,
        token: String,
        subfolder: String,
        autoEnabled: Boolean,
    ): Result<String> {
        preferencesRepository.saveGitHubSyncConfig(repo, token, subfolder, autoEnabled)
        return syncManager.syncWithGitHubRepo(repo, token, subfolder, isAutomatic = false).map { summary ->
            "Synced ${summary.worksCount} series & ${summary.entriesCount} entries."
        }
    }

    suspend fun startWifiSyncHost() = syncManager.startLocalWifiSyncHost()

    suspend fun syncWithWifiQr(rawQr: String): Result<String> =
        syncManager.syncWithLocalWifiQr(rawQr).map { summary ->
            "Merged ${summary.worksCount} series & ${summary.entriesCount} entries over Wi-Fi."
        }

    fun setIncognitoMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setIncognitoMode(enabled) }
    }

    fun removeHistoryItem(entryId: String) {
        readingStatsStore.removeHistoryItem(entryId)
    }

    fun clearReadingHistory() {
        readingStatsStore.clearHistory()
    }

    suspend fun computeCurrentStats(): ComputedReadingStats {
        val works = workDao.getAll().map { it.toDomain() }
        val entries = entryDao.getAll().map { it.toDomain() }
        return ReadingStatsCalculator.compute(
            dailyBuckets = readingStatsStore.state.value.dailyBuckets,
            works = works,
            entries = entries,
        )
    }

    private val discoveredWorks = MutableStateFlow<List<WorkStub>>(emptyList())
    private val updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    private val storageBreakdown = MutableStateFlow(StorageBreakdown())
    private val crashLogState = MutableStateFlow(LocalCrashLogStore.lastCrashTimestampMs(appContext))

    init {
        refreshStorageAndDiagnostics()
        viewModelScope.launch {
            sourceRegistry.sources.collectLatest { sources ->
                val aggregated = coroutineScope {
                    sources.take(5).map { src ->
                        async { runCatching { src.getPopular(1).items.take(8) }.getOrDefault(emptyList()) }
                    }.awaitAll().flatten()
                }
                discoveredWorks.value = aggregated.distinctBy { it.sourceId to it.sourceKey }
            }
        }
        // Quiet one-shot background update check when online
        viewModelScope.launch {
            if (connectivityObserver.isOnline.value) {
                checkForUpdates(silent = true)
            }
        }
        // Quietly refresh live NCBD comic releases when online and current week has no Western issues yet
        viewModelScope.launch {
            if (connectivityObserver.isOnline.value) {
                val existing = runCatching { pullListDao.observeReleases().first() }.getOrDefault(emptyList())
                val thisWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(LocalDate.now())
                val hasCurrentWeekWestern = existing.any { rel ->
                    if (rel.id.startsWith("anilist-")) return@any false
                    val d = runCatching { LocalDate.parse(rel.releaseDateIso.take(10)) }.getOrNull() ?: return@any false
                    ChronoUnit.DAYS.between(thisWed, d) in -3L..7L
                }
                if (!hasCurrentWeekWestern) {
                    runCatching { communityRepoSyncEngine.syncMetadataRepos() }
                }
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        entryDao.observeContinueReading(),
        workDao.observeAll(),
        pullListDao.observeReleases(),
        combine(
            readingGuideDao.observePinnedGuides(),
            readingGuideDao.observeGuides(),
            readingGuideDao.observeBoundGuideItems(),
            entryDao.observeDownloadQueueEntries(),
        ) { pinned, allGuides, boundItems, queueEntries ->
            listOf(pinned, allGuides, boundItems, queueEntries)
        },
        combine(
            combine(
                sourceRegistry.sources,
                discoveredWorks,
                preferencesRepository.preferences,
                connectivityObserver.isOnline,
            ) { s, d, prefs, online -> listOf(s, d, prefs, online) },
            combine(
                updateState,
                storageBreakdown,
                crashLogState,
                hiddenShelvesUnlockedFlow,
            ) { upd, storage, crashTs, unlocked -> listOf(upd, storage, crashTs, unlocked) },
        ) { a, b -> a to b },
    ) { entries, libraryWorks, releases, guideAndQueue, (meta, utilList) ->
        @Suppress("UNCHECKED_CAST")
        val pinnedGuides = guideAndQueue[0] as List<app.komnibus.core.database.entity.ReadingGuideEntity>
        @Suppress("UNCHECKED_CAST")
        val allGuides = guideAndQueue[1] as List<app.komnibus.core.database.entity.ReadingGuideEntity>
        @Suppress("UNCHECKED_CAST")
        val boundItems = guideAndQueue[2] as List<app.komnibus.core.database.entity.ReadingGuideItemEntity>
        @Suppress("UNCHECKED_CAST")
        val queueEntries = guideAndQueue[3] as List<app.komnibus.core.database.entity.EntryEntity>
        @Suppress("UNCHECKED_CAST")
        val activeSources = meta[0] as List<app.komnibus.source.api.ComicSource>
        @Suppress("UNCHECKED_CAST")
        val discovered = meta[1] as List<WorkStub>
        val prefs = meta[2] as UserPreferences
        val isOnline = meta[3] as Boolean
        val updState = utilList[0] as UpdateCheckState
        val storage = utilList[1] as StorageBreakdown
        val crashTs = utilList[2] as Long?
        val hiddenUnlocked = utilList[3] as Boolean
        val sourceCount = activeSources.size
        val localSourceIds = activeSources
            .filter { SourceCapability.OFFLINE_LOCAL in it.capabilities }
            .map { it.id }
            .toSet()

        val worksById: Map<String, Work> = libraryWorks.associate { it.id to it.toDomain() }
        val guidesById = allGuides.associate { it.id to it.toDomain() }
        val boundByEntryId = boundItems.mapNotNull { item ->
            item.boundEntryId?.let { entryId -> entryId to item }
        }.toMap()
        val pullItems = HomePullHighlightsSelector.select(releases.map { it.toDomain() })

        val allContinueItems = entries.mapNotNull { e ->
            val domainEntry = e.toDomain()
            val work = worksById[domainEntry.workId] ?: return@mapNotNull null
            val isHidden = !hiddenUnlocked &&
                prefs.lockedShelves.isNotEmpty() &&
                (prefs.workShelves[work.id]?.any { it in prefs.lockedShelves } == true)
            if (isHidden) return@mapNotNull null
            val boundGuideItem = boundByEntryId[domainEntry.id]
            val parentGuide = boundGuideItem?.let { guidesById[it.guideId] }
            val effectiveCover = work.coverUrl?.takeIf { it.isNotBlank() }
                ?: parentGuide?.coverUrl?.takeIf { it.isNotBlank() }
            ContinueReadingItem(
                entry = domainEntry,
                sourceId = work.sourceId,
                workTitle = work.title,
                coverUrl = effectiveCover,
                guideId = parentGuide?.id,
                guideItemId = boundGuideItem?.id,
                guideTitle = parentGuide?.title,
            )
        }
        val visibleContinue = if (isOnline) {
            allContinueItems
        } else {
            allContinueItems.filter { item ->
                item.entry.downloadState == DownloadState.DOWNLOADED ||
                    item.sourceId in localSourceIds ||
                    item.sourceId.startsWith("local:")
            }
        }
        val visibleDiscovered = if (isOnline) {
            discovered
        } else {
            discovered.filter { it.sourceId in localSourceIds || it.sourceId.startsWith("local:") }
        }
        val downloadQueue = queueEntries.mapNotNull { e ->
            val domainEntry = e.toDomain()
            val work = worksById[domainEntry.workId] ?: return@mapNotNull null
            val sizeBytes = if (domainEntry.downloadState == DownloadState.DOWNLOADED) {
                downloadManager.getArchiveSizeBytes(domainEntry.workId, domainEntry.id)
            } else {
                0L
            }
            DownloadQueueItem(
                entry = domainEntry,
                sourceId = work.sourceId,
                workTitle = work.title,
                fileSizeBytes = sizeBytes,
            )
        }

        HomeUiState(
            continueReading = visibleContinue,
            pullDrops = if (isOnline) pullItems else emptyList(),
            pinnedGuides = pinnedGuides.map { it.toDomain() },
            discoveredWorks = visibleDiscovered,
            downloadItems = downloadQueue,
            storageBreakdown = storage,
            currentAppVersion = updateChecker.currentVersionName(),
            updateState = updState,
            hasCrashLog = crashTs != null,
            crashLogTimestampMs = crashTs,
            activeSourceCount = sourceCount,
            isOffline = !isOnline,
            isLoaded = true,
            preferences = prefs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refreshStorageAndDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            storageBreakdown.value = downloadManager.computeStorageBreakdown()
            crashLogState.value = LocalCrashLogStore.lastCrashTimestampMs(appContext)
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) updateState.value = UpdateCheckState.Checking
            updateChecker.checkForUpdate()
                .onSuccess { info ->
                    updateState.value = if (info.isNewer) {
                        UpdateCheckState.UpdateAvailable(info)
                    } else if (!silent) {
                        UpdateCheckState.UpToDate(updateChecker.currentVersionName())
                    } else {
                        UpdateCheckState.Idle
                    }
                }
                .onFailure { err ->
                    if (!silent) {
                        updateState.value = UpdateCheckState.Error(err.message ?: "Failed to check for updates")
                    }
                }
        }
    }

    fun downloadUpdate(release: AppReleaseInfo) {
        viewModelScope.launch {
            updateState.value = UpdateCheckState.Downloading(release, 0f)
            updateChecker.downloadUpdateApk(release) { p ->
                updateState.value = UpdateCheckState.Downloading(release, p)
            }.onSuccess { apkFile ->
                updateState.value = UpdateCheckState.ReadyToInstall(release, apkFile)
                refreshStorageAndDiagnostics()
                runCatching { appContext.startActivity(updateChecker.createInstallIntent(apkFile)) }
            }.onFailure { err ->
                updateState.value = UpdateCheckState.Error(err.message ?: "Failed to download update APK")
            }
        }
    }

    fun installUpdateApk(apkFile: java.io.File) {
        runCatching { appContext.startActivity(updateChecker.createInstallIntent(apkFile)) }
    }

    fun cancelDownload(entryId: String) {
        viewModelScope.launch {
            downloadManager.cancelDownload(entryId)
            refreshStorageAndDiagnostics()
        }
    }

    fun cancelAllActiveDownloads() {
        viewModelScope.launch {
            downloadManager.cancelAllActiveDownloads()
            refreshStorageAndDiagnostics()
        }
    }

    fun retryDownload(item: DownloadQueueItem) {
        viewModelScope.launch {
            downloadManager.enqueueDownload(
                sourceId = item.sourceId,
                workId = item.entry.workId,
                entryId = item.entry.id,
                entryKey = item.entry.sourceKey,
            )
        }
    }

    fun deleteDownload(item: DownloadQueueItem) {
        viewModelScope.launch {
            downloadManager.deleteDownload(item.entry.workId, item.entry.id)
            refreshStorageAndDiagnostics()
        }
    }

    fun deleteAllDownloads() {
        viewModelScope.launch {
            downloadManager.deleteAllDownloads()
            refreshStorageAndDiagnostics()
        }
    }

    fun clearTemporaryCaches(onResult: (Long) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = downloadManager.clearTemporaryCaches()
            storageBreakdown.value = downloadManager.computeStorageBreakdown()
            launch(Dispatchers.Main) { onResult(freed) }
        }
    }

    fun buildDebugReport(): String = LocalCrashLogStore.buildSanitizedDebugReport(appContext)

    fun clearCrashLog() {
        viewModelScope.launch(Dispatchers.IO) {
            LocalCrashLogStore.clearCrashLog(appContext)
            crashLogState.value = null
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { preferencesRepository.setOnboardingCompleted(true) }
    }

    fun setVisualStyle(style: AppVisualStyle) {
        viewModelScope.launch { preferencesRepository.setVisualStyle(style) }
    }

    fun setThemeColorMode(mode: ThemeColorMode) {
        viewModelScope.launch { preferencesRepository.setThemeColorMode(mode) }
    }

    fun setLightThemePalette(palette: LightThemePalette) {
        viewModelScope.launch { preferencesRepository.setLightThemePalette(palette) }
    }

    fun setDarkThemePalette(palette: DarkThemePalette) {
        viewModelScope.launch { preferencesRepository.setDarkThemePalette(palette) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setUseDynamicColor(enabled) }
    }

    fun dismissContinueReading(entryId: String) {
        viewModelScope.launch { entryDao.setLastReadAt(entryId, null) }
    }

    fun restoreContinueReading(entryId: String, timestampMs: Long) {
        viewModelScope.launch { entryDao.setLastReadAt(entryId, timestampMs) }
    }

    fun ensureGuideCover(guideId: String) {
        viewModelScope.launch { guideCoverResolver.ensureGuideCover(guideId) }
    }

    fun ensureContinueReadingCover(item: ContinueReadingItem) {
        if (!item.coverUrl.isNullOrBlank()) return
        viewModelScope.launch {
            val fromGuide = item.guideId?.let { runCatching { guideCoverResolver.ensureGuideCover(it) }.getOrNull() }
            val resolved = fromGuide?.takeIf { it.isNotBlank() }
                ?: runCatching { guideCoverResolver.resolveCoverForSeries(item.workTitle) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                ?: runCatching { guideCoverResolver.resolveCoverForSeries(item.entry.title.substringBefore('#').trim()) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            if (!resolved.isNullOrBlank()) {
                runCatching { workDao.updateCoverUrl(item.entry.workId, resolved) }
                item.guideId?.let { gid ->
                    runCatching { guideCoverResolver.bindCoverFromWorkIfMissing(gid, item.entry.workId, resolved) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenExtensions: () -> Unit,
    onOpenGuides: () -> Unit,
    onOpenPullList: () -> Unit = {},
    onOpenGlobalSearch: () -> Unit = {},
    onOpenGuideDetail: (guideId: String) -> Unit = {},
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onResumeEntry: (
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        guideId: String?,
        guideItemId: String?,
        coverUrl: String?,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onOpenReaderAtNote: (
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        pageIndex: Int,
        noteId: String,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    pendingPartyInviteUri: String? = null,
    onConsumePartyInvite: () -> Unit = {},
    hiddenShelvesUnlocked: Boolean = false,
    onRelockHiddenShelves: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    notesPartyViewModel: NotesPartyViewModel = hiltViewModel(),
) {
    LaunchedEffect(hiddenShelvesUnlocked) {
        viewModel.setHiddenShelvesUnlocked(hiddenShelvesUnlocked)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val partyState by notesPartyViewModel.uiState.collectAsStateWithLifecycle()
    val isQueuePaused by viewModel.isQueuePaused.collectAsStateWithLifecycle()
    val perSeriesStorage by viewModel.perSeriesStorage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showAppHubSheet by remember { mutableStateOf(false) }
    var showCrossDeviceSyncSheet by remember { mutableStateOf(false) }
    var showNotesPartySheet by remember(pendingPartyInviteUri) { mutableStateOf(!pendingPartyInviteUri.isNullOrBlank()) }
    var showHistoryStatsSheet by remember { mutableStateOf(false) }
    var computedStats by remember { mutableStateOf(ComputedReadingStats()) }
    val readingStatsPersisted by viewModel.readingHistoryState.collectAsStateWithLifecycle()
    var replayOnboarding by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val hasHubBadge = state.updateState is UpdateCheckState.UpdateAvailable || state.hasCrashLog
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notesPartyViewModel.refreshNotificationPermission()
        if (granted) notesPartyViewModel.setPartyAlertsEnabled(true)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notesPartyViewModel.refreshNotificationPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(showNotesPartySheet) {
        notesPartyViewModel.refreshNotificationPermission()
    }

    fun dismissContinueItem(item: ContinueReadingItem) {
        val prevTs = item.entry.lastReadAtEpochMs ?: System.currentTimeMillis()
        viewModel.dismissContinueReading(item.entry.id)
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = "Removed \"${item.workTitle}\" from Continue Reading",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.restoreContinueReading(item.entry.id, prevTs)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KomnibusBrandWordmark()
                        if (state.preferences.incognitoMode) {
                            Surface(
                                color = Color(0xFF6D28D9),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "INCOGNITO",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenGlobalSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = "Global Search")
                    }
                    IconButton(onClick = { showNotesPartySheet = true }) {
                        Box {
                            Icon(
                                imageVector = Icons.Rounded.Group,
                                contentDescription = if (partyState.unreadActivityCount > 0) {
                                    "Comic Notes Party (${partyState.unreadActivityCount} unread)"
                                } else {
                                    "Comic Notes Party"
                                },
                                tint = if (partyState.activeParty != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            if (partyState.unreadActivityCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.error)
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (partyState.unreadActivityCount > 9) "9+" else partyState.unreadActivityCount.toString(),
                                        color = MaterialTheme.colorScheme.onError,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black,
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { showAppearanceSheet = true }) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Appearance and Style")
                    }
                    IconButton(
                        onClick = {
                            viewModel.refreshStorageAndDiagnostics()
                            viewModel.refreshPerSeriesStorage()
                            showAppHubSheet = true
                        },
                    ) {
                        Box {
                            Icon(Icons.Rounded.Settings, contentDescription = "Updates, Downloads and Diagnostics")
                            if (hasHubBadge) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // Full-canvas comic paper halftone texture + masthead/footer washes in Comic Hero style
            ComicPaperBackdrop()

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (state.isOffline) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Offline Mode — showing downloaded & local comics",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                item {
                    SectionHeader(title = "Continue Reading")
                    if (state.continueReading.isEmpty()) {
                        KomnibusEmptyStateCard(
                            icon = Icons.Rounded.AutoStories,
                            title = "Your reading desk is clear",
                            description = "Connect a local comic folder, Komga/Kavita server, or extension repository to start reading.",
                            ctaLabel = "Add Sources & Repos",
                            onCtaClick = onOpenExtensions,
                        )
                    } else if (state.continueReading.size == 1) {
                        val item = state.continueReading.first()
                        LaunchedEffect(item.entry.id, item.coverUrl) {
                            if (item.coverUrl.isNullOrBlank()) {
                                viewModel.ensureContinueReadingCover(item)
                            }
                        }
                        val pageLabel = if (item.entry.totalPages > 0) {
                            "Page ${item.entry.lastPageRead + 1} of ${item.entry.totalPages}"
                        } else {
                            "In progress"
                        }
                        HeroContinueCard(
                            workTitle = item.workTitle,
                            entryTitle = item.entry.title,
                            coverUrl = item.coverUrl,
                            progressFraction = item.entry.progressFraction,
                            pageSummary = pageLabel,
                            badgeLabel = item.guideTitle?.let { "ORDER • $it" },
                            onClick = {
                                onResumeEntry(
                                    item.sourceId,
                                    item.entry.workId,
                                    item.entry.id,
                                    item.entry.sourceKey,
                                    item.entry.title,
                                    item.guideId,
                                    item.guideItemId,
                                    item.coverUrl,
                                )
                            },
                            onDismiss = { dismissContinueItem(item) },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.continueReading, key = { it.entry.id }) { item ->
                                LaunchedEffect(item.entry.id, item.coverUrl) {
                                    if (item.coverUrl.isNullOrBlank()) {
                                        viewModel.ensureContinueReadingCover(item)
                                    }
                                }
                                val pageLabel = if (item.entry.totalPages > 0) {
                                    "Page ${item.entry.lastPageRead + 1}/${item.entry.totalPages}"
                                } else {
                                    "In progress"
                                }
                                HeroContinueCard(
                                    workTitle = item.workTitle,
                                    entryTitle = item.entry.title,
                                    coverUrl = item.coverUrl,
                                    progressFraction = item.entry.progressFraction,
                                    pageSummary = pageLabel,
                                    badgeLabel = item.guideTitle?.let { "ORDER • $it" },
                                    onClick = {
                                        onResumeEntry(
                                            item.sourceId,
                                            item.entry.workId,
                                            item.entry.id,
                                            item.entry.sourceKey,
                                            item.entry.title,
                                            item.guideId,
                                            item.guideItemId,
                                            item.coverUrl,
                                        )
                                    },
                                    onDismiss = { dismissContinueItem(item) },
                                    modifier = Modifier.width(328.dp),
                                )
                            }
                        }
                    }
                }

                if (partyState.activeParty != null && partyState.partyAlertsEnabled && !partyState.hasNotificationPermission) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Allow system notifications for Comic Notes Party",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                ) {
                                    Text("Allow", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                val unreadAlerts = partyState.activityFeed.filter { !it.item.isRead }
                if (partyState.activeParty != null && unreadAlerts.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Party Alerts (${partyState.unreadActivityCount} new)",
                            actionLabel = "Mark Read",
                            onActionClick = notesPartyViewModel::markAllActivityRead,
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(unreadAlerts.take(8), key = { it.item.id }) { card ->
                                val act = card.item
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .width(248.dp)
                                        .clickable {
                                            notesPartyViewModel.markActivityRead(act.id)
                                            if (card.sourceId != null && card.workId != null && card.entryId != null && card.entryKey != null) {
                                                onOpenReaderAtNote(
                                                    card.sourceId,
                                                    card.workId,
                                                    card.entryId,
                                                    card.entryKey,
                                                    card.entryTitle ?: act.seriesTitle,
                                                    act.pageIndex ?: 0,
                                                    act.noteId.orEmpty(),
                                                )
                                            } else {
                                                showNotesPartySheet = true
                                            }
                                        },
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.NotificationsActive,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = formatRelativeTime(act.createdAtEpochMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = act.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = act.body,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val activeParty = partyState.activeParty
                if (activeParty != null) {
                    item {
                        SectionHeader(
                            title = "Party Reading Progress",
                            actionLabel = if (partyState.isSyncingBackground || partyState.isBusy) "Syncing…" else "Party",
                            onActionClick = { showNotesPartySheet = true },
                        )
                        val progressCards = partyState.sharedPartnerProgress.ifEmpty { partyState.allPartnerProgress }
                        if (progressCards.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clickable { showNotesPartySheet = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "Synced with ${activeParty.partyName} — partner progress appears here once they read.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = notesPartyViewModel::syncNow) {
                                        Icon(
                                            imageVector = Icons.Rounded.Sync,
                                            contentDescription = "Sync Notes Party",
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(progressCards, key = { "${it.progress.authorId}:${it.progress.seriesKey}" }) { card ->
                                    val p = card.progress
                                    val latest = p.latestIssue
                                    val accent = Color(p.pinColorHex)
                                    val progressFraction = when {
                                        latest.isRead -> 1f
                                        latest.totalPages > 0 -> ((latest.maxPageRead + 1f) / latest.totalPages).coerceIn(0f, 1f)
                                        else -> 0f
                                    }
                                    val issueStatus = if (latest.isRead) {
                                        "${latest.issueLabel} • Finished"
                                    } else if (latest.totalPages > 0) {
                                        "${latest.issueLabel} • Page ${latest.maxPageRead + 1}/${latest.totalPages}"
                                    } else {
                                        "${latest.issueLabel} • Page ${latest.maxPageRead + 1}"
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                                        modifier = Modifier
                                            .width(248.dp)
                                            .clickable {
                                                if (card.sourceId != null && card.workKey != null) {
                                                    onOpenWorkDetail(card.sourceId, card.workKey)
                                                } else {
                                                    showNotesPartySheet = true
                                                }
                                            },
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(accent),
                                                    )
                                                    Text(
                                                        text = p.displayName,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = accent,
                                                        maxLines = 1,
                                                    )
                                                }
                                                Text(
                                                    text = formatRelativeTime(p.lastUpdatedEpochMs),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text(
                                                text = p.seriesTitle,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = issueStatus,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (progressFraction > 0f) {
                                                LinearProgressIndicator(
                                                    progress = { progressFraction },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(999.dp)),
                                                    color = accent,
                                                    trackColor = accent.copy(alpha = 0.16f),
                                                )
                                            }
                                            if (p.completedIssueCount > 0) {
                                                Text(
                                                    text = "${p.completedIssueCount} issue${if (p.completedIssueCount == 1) "" else "s"} finished",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.pullDrops.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "This Week on Your Pull List",
                            actionLabel = "Calendar",
                            onActionClick = onOpenPullList,
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.pullDrops, key = { it.id }) { drop ->
                                ComicPosterCard(
                                    title = drop.title,
                                    subtitle = drop.releaseDateIso,
                                    coverUrl = drop.coverUrl,
                                    badge = if (drop.matchedRuleId != null) "PULLED" else null,
                                    onClick = onOpenPullList,
                                    modifier = Modifier.width(142.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "From Your Sources (${state.activeSourceCount})",
                        actionLabel = "Manage",
                        onActionClick = onOpenExtensions,
                    )
                    if (state.discoveredWorks.isEmpty()) {
                        KomnibusEmptyStateCard(
                            icon = Icons.Rounded.Extension,
                            title = "Clean-room by design",
                            description = "Komnibus ships with zero bundled third-party sources. Add local folders, self-hosted OPDS/Komga/Kavita servers, Mihon repos, or QuickJS plugins anytime.",
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.discoveredWorks, key = { "${it.sourceId}::${it.sourceKey}" }) { stub ->
                                ComicPosterCard(
                                    title = stub.title,
                                    subtitle = stub.sourceId.substringBefore(':').uppercase(),
                                    coverUrl = stub.coverUrl,
                                    badge = stub.formatHint.shortBadge(),
                                    onClick = { onOpenWorkDetail(stub.sourceId, stub.sourceKey) },
                                    modifier = Modifier.width(146.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "Active Reading Guides",
                        actionLabel = "All Guides",
                        onActionClick = onOpenGuides,
                    )
                    if (state.pinnedGuides.isEmpty()) {
                        KomnibusEmptyStateCard(
                            icon = Icons.Rounded.Explore,
                            title = "No pinned reading guides yet",
                            description = "Import community event reading orders and Komnibus will resolve each issue across your local files and installed sources.",
                            ctaLabel = "Browse Guides",
                            onCtaClick = onOpenGuides,
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.pinnedGuides, key = { it.id }) { guide ->
                                LaunchedEffect(guide.id, guide.coverUrl) {
                                    if (guide.coverUrl.isNullOrBlank()) {
                                        viewModel.ensureGuideCover(guide.id)
                                    }
                                }
                                val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
                                val isDark = LocalKomnibusIsDark.current
                                val hasCover = !guide.coverUrl.isNullOrBlank()
                                val textColor = if (hasCover && isHero) Color.White else MaterialTheme.colorScheme.onSurface
                                val subColor = if (hasCover && isHero) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    border = if (isHero) {
                                        BorderStroke(
                                            1.5.dp,
                                            if (isDark) MaterialTheme.colorScheme.outline else Color(0xFF161922),
                                        )
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .width(284.dp)
                                        .heightIn(min = 132.dp)
                                        .comicPanelFrameShadow(cornerRadius = 12.dp, offsetDp = 3.dp)
                                        .clickable { onOpenGuideDetail(guide.id) },
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (hasCover && isHero) {
                                            AsyncImage(
                                                model = guide.coverUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .blur(16.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            colors = listOf(
                                                                Color(0xE8070910),
                                                                Color(0xD2070910),
                                                                Color(0xAA070910),
                                                            ),
                                                        ),
                                                    ),
                                            )
                                        }
                                        HalftoneDotBackdrop(
                                            modifier = Modifier.matchParentSize(),
                                            dotColor = if (hasCover && isHero) {
                                                Color.White.copy(alpha = 0.11f)
                                            } else {
                                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.11f)
                                            },
                                            spacingDp = 10f,
                                            fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                            maxDotRadiusDp = 1.6f,
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .height(108.dp)
                                                    .aspectRatio(0.67f)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Explore,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(26.dp),
                                                )
                                                if (hasCover) {
                                                    AsyncImage(
                                                        model = guide.coverUrl,
                                                        contentDescription = guide.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 108.dp),
                                                verticalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = guide.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = textColor,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Column {
                                                    Text(
                                                        text = "${guide.completedItems} / ${guide.totalItems} issues",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = subColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    LinearProgressIndicator(
                                                        progress = { guide.progressFraction },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 6.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAppearanceSheet) {
        AppearanceBottomSheet(
            visualStyle = state.preferences.visualStyle,
            themeColorMode = state.preferences.themeColorMode,
            lightThemePalette = state.preferences.lightThemePalette,
            darkThemePalette = state.preferences.darkThemePalette,
            useDynamicColor = state.preferences.useDynamicColor,
            onSelectVisualStyle = viewModel::setVisualStyle,
            onSelectColorMode = viewModel::setThemeColorMode,
            onSelectLightPalette = viewModel::setLightThemePalette,
            onSelectDarkPalette = viewModel::setDarkThemePalette,
            onToggleDynamicColor = viewModel::setUseDynamicColor,
            onDismiss = { showAppearanceSheet = false },
        )
    }

    if (showNotesPartySheet) {
        NotesPartySheet(
            activeParty = partyState.activeParty,
            syncedComicCount = partyState.syncedComicCount,
            totalNoteCount = partyState.totalNoteCount,
            isBusy = partyState.isBusy,
            statusMessage = partyState.statusMessage,
            pendingInviteUri = pendingPartyInviteUri,
            availableSharedSources = partyState.availableSharedSources,
            partyAlertsEnabled = partyState.partyAlertsEnabled,
            hasNotificationPermission = partyState.hasNotificationPermission,
            rosterMembers = partyState.rosterMembers,
            activityFeed = partyState.activityFeed,
            sharedPartnerProgress = partyState.sharedPartnerProgress,
            allPartnerProgress = partyState.allPartnerProgress,
            onDismiss = {
                showNotesPartySheet = false
                onConsumePartyInvite()
            },
            onCreateParty = notesPartyViewModel::createParty,
            onJoinParty = notesPartyViewModel::joinParty,
            onRejoinParty = notesPartyViewModel::rejoinParty,
            onSyncNow = notesPartyViewModel::syncNow,
            onUpdatePartyToken = notesPartyViewModel::updatePartyToken,
            onTogglePartyAlerts = notesPartyViewModel::setPartyAlertsEnabled,
            onPermissionResult = { notesPartyViewModel.refreshNotificationPermission() },
            onSendTestAlert = notesPartyViewModel::sendTestPartyAlert,
            onMarkAllActivityRead = notesPartyViewModel::markAllActivityRead,
            onActivityClick = { card ->
                notesPartyViewModel.markActivityRead(card.item.id)
                if (card.sourceId != null && card.workId != null && card.entryId != null && card.entryKey != null) {
                    showNotesPartySheet = false
                    onConsumePartyInvite()
                    onOpenReaderAtNote(
                        card.sourceId,
                        card.workId,
                        card.entryId,
                        card.entryKey,
                        card.entryTitle ?: card.item.seriesTitle,
                        card.item.pageIndex ?: 0,
                        card.item.noteId.orEmpty(),
                    )
                }
            },
            onPartnerProgressClick = { card ->
                if (card.sourceId != null && card.workKey != null) {
                    showNotesPartySheet = false
                    onConsumePartyInvite()
                    onOpenWorkDetail(card.sourceId, card.workKey)
                }
            },
            onLeaveParty = notesPartyViewModel::leaveParty,
            onConsumePendingInvite = onConsumePartyInvite,
        )
    }

    if (showAppHubSheet) {
        AppHubModalSheet(
            currentAppVersion = state.currentAppVersion,
            updateState = state.updateState,
            storageBreakdown = state.storageBreakdown,
            downloadItems = state.downloadItems,
            perSeriesStorage = perSeriesStorage,
            isQueuePaused = isQueuePaused,
            autoDeleteReadPolicy = state.preferences.autoDeleteReadPolicy,
            appLockEnabled = state.preferences.appLockEnabled,
            appLockTimeout = state.preferences.appLockTimeout,
            hasAppLockPin = !state.preferences.appLockPinHash.isNullOrBlank(),
            hiddenShelvesUnlocked = hiddenShelvesUnlocked,
            eInkModeEnabled = state.preferences.eInkModeEnabled,
            hasCrashLog = state.hasCrashLog,
            crashLogTimestampMs = state.crashLogTimestampMs,
            onCheckForUpdates = { viewModel.checkForUpdates(silent = false) },
            onDownloadUpdate = viewModel::downloadUpdate,
            onInstallUpdate = viewModel::installUpdateApk,
            onCancelDownload = viewModel::cancelDownload,
            onCancelAllActive = viewModel::cancelAllActiveDownloads,
            onTogglePauseQueue = viewModel::togglePauseQueue,
            onMoveDownloadToFront = viewModel::moveDownloadToFront,
            onSetAutoDeletePolicy = viewModel::setAutoDeletePolicy,
            onClearAllReadDownloads = {
                viewModel.clearAllReadDownloads { count ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Cleared $count read download(s)")
                    }
                }
            },
            onDeleteSeriesDownloads = viewModel::deleteSeriesDownloads,
            onRetryDownload = viewModel::retryDownload,
            onDeleteDownload = viewModel::deleteDownload,
            onClearCache = {
                viewModel.clearTemporaryCaches { freed ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Cleared ${formatBytes(freed)} of cache")
                    }
                }
            },
            onDeleteAllDownloads = {
                viewModel.deleteAllDownloads()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("All downloaded archives deleted")
                }
            },
            onCopyDebugReport = {
                val report = viewModel.buildDebugReport()
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cb?.setPrimaryClip(ClipData.newPlainText("Komnibus Debug Report", report))
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Debug report copied to clipboard")
                }
            },
            onShareDebugReport = {
                val report = viewModel.buildDebugReport()
                runCatching {
                    context.startActivity(Intent.createChooser(shareDebugReportIntent(report), "Share Debug Report"))
                }
            },
            onClearCrashLog = {
                viewModel.clearCrashLog()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Local crash log cleared")
                }
            },
            onReplayOnboarding = { replayOnboarding = true },
            incognitoMode = state.preferences.incognitoMode,
            onToggleIncognitoMode = viewModel::setIncognitoMode,
            onToggleAppLockEnabled = viewModel::setAppLockEnabled,
            onSetAppLockTimeout = viewModel::setAppLockTimeout,
            onSetAppLockPinHash = viewModel::setAppLockPinHash,
            onRelockHiddenShelves = onRelockHiddenShelves,
            onToggleEInkMode = viewModel::setEInkModeEnabled,
            onOpenCrossDeviceSync = { showCrossDeviceSyncSheet = true },
            onOpenHistoryAndStats = {
                coroutineScope.launch {
                    computedStats = viewModel.computeCurrentStats()
                    showHistoryStatsSheet = true
                }
            },
            onDismiss = { showAppHubSheet = false },
        )
    }

    if (showCrossDeviceSyncSheet) {
        val activeParty = partyState.activeParty
        val partyRepoHint = activeParty?.let { "${it.repoOwner}/${it.repoName}" }?.takeIf { it != "/" }
        CrossDeviceSyncSheet(
            initialRepo = state.preferences.githubSyncRepo,
            initialToken = state.preferences.githubSyncToken,
            initialSubfolder = state.preferences.githubSyncSubfolder,
            initialAutoEnabled = state.preferences.githubSyncAutoEnabled,
            lastSyncedAtEpochMs = state.preferences.githubSyncLastAtEpochMs,
            partyRepoHint = partyRepoHint,
            partyTokenHint = activeParty?.githubToken,
            onSaveAndSyncGitHub = viewModel::saveAndSyncGitHub,
            onStartWifiHost = viewModel::startWifiSyncHost,
            onScanWifiQrPayload = viewModel::syncWithWifiQr,
            onDismiss = { showCrossDeviceSyncSheet = false },
        )
    }

    if (showHistoryStatsSheet) {
        HistoryAndStatsSheet(
            stats = computedStats,
            history = readingStatsPersisted.history,
            onResumeHistoryItem = { item ->
                onResumeEntry(
                    item.sourceId,
                    item.workId,
                    item.entryId,
                    item.entryKey,
                    item.entryTitle,
                    null,
                    null,
                    item.coverUrl,
                )
            },
            onRemoveHistoryItem = viewModel::removeHistoryItem,
            onClearHistory = viewModel::clearReadingHistory,
            onDismiss = { showHistoryStatsSheet = false },
        )
    }

    if (replayOnboarding || (state.isLoaded && !state.preferences.hasCompletedOnboarding)) {
        KomnibusOnboardingSheet(
            onComplete = {
                replayOnboarding = false
                viewModel.completeOnboarding()
            },
            onOpenSources = {
                replayOnboarding = false
                viewModel.completeOnboarding()
                onOpenExtensions()
            },
        )
    }
}

private fun ComicFormat.shortBadge(): String = when (this) {
    ComicFormat.WESTERN_COMIC -> "Comic"
    ComicFormat.MANGA -> "Manga"
    ComicFormat.WEBTOON -> "Webtoon"
}
