package app.komnibus.feature.workdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.asImageBitmap
import app.komnibus.engine.notes.ActiveWifiComicShare
import app.komnibus.engine.notes.LocalWifiComicShareServer
import app.komnibus.engine.notes.PartyQrCodec
import java.io.File
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import app.komnibus.core.database.dao.NotesDao
import app.komnibus.core.model.PageNote
import app.komnibus.engine.notes.ComicIdentityResolver
import app.komnibus.engine.notes.NotesSyncCoordinator
import app.komnibus.engine.notes.PartnerIssueMarker
import app.komnibus.engine.notes.PartnerSeriesProgressUi
import app.komnibus.engine.notes.PartyRosterFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalContext
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.datastore.WorkMetadataOverride
import app.komnibus.core.datastore.WorkMetadataOverrideStore
import app.komnibus.core.datastore.applyMetadataOverride
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingStatus
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.database.entity.toEntity
import app.komnibus.core.model.AppVisualStyle
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ComicFormatClassifier
import app.komnibus.core.model.DownloadState
import app.komnibus.core.model.Entry
import app.komnibus.core.model.Work
import app.komnibus.core.network.NetworkConnectivityObserver
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.theme.LocalKomnibusIsDark
import app.komnibus.core.ui.theme.LocalKomnibusStyle
import app.komnibus.source.api.SourceCapability
import app.komnibus.engine.downloader.KomnibusDownloadManager
import app.komnibus.source.api.SourceRegistry
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.MessageDigest
import javax.inject.Inject

enum class ChapterFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    DOWNLOADED("Downloaded"),
}

data class WorkDetailUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val work: Work? = null,
    val entries: List<Entry> = emptyList(),
    val isOfflineLocalSource: Boolean = false,
    val isOffline: Boolean = false,
    val showAllWhenOffline: Boolean = false,
    val seriesNotes: List<PageNote> = emptyList(),
    val myAuthorId: String = "local-reader",
    val partnerSeriesProgress: List<PartnerSeriesProgressUi> = emptyList(),
    val partnerMarkersByEntryId: Map<String, List<PartnerIssueMarker>> = emptyMap(),
    val canonicalIssueKeysByEntryId: Map<String, String> = emptyMap(),
    val chapterFilter: ChapterFilter = ChapterFilter.ALL,
    val sortDescending: Boolean = false,
    val readingStatus: ReadingStatus = ReadingStatus.NONE,
    val hasMetadataOverride: Boolean = false,
    val libraryWorks: List<Work> = emptyList(),
    val readingGuides: List<ReadingGuide> = emptyList(),
    val lockedShelves: Set<String> = emptySet(),
    val workShelves: Map<String, Set<String>> = emptyMap(),
) {
    val visibleEntries: List<Entry>
        get() {
            val base = if (isOffline && !isOfflineLocalSource && !showAllWhenOffline) {
                entries.filter { it.downloadState == DownloadState.DOWNLOADED }
            } else {
                entries
            }
            val filtered = when (chapterFilter) {
                ChapterFilter.ALL -> base
                ChapterFilter.UNREAD -> base.filter { !it.isRead }
                ChapterFilter.DOWNLOADED -> base.filter { it.downloadState == DownloadState.DOWNLOADED }
            }
            return if (sortDescending) filtered.reversed() else filtered
        }
}

@HiltViewModel
class WorkDetailViewModel @Inject constructor(
    private val sourceRegistry: SourceRegistry,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val readingGuideDao: ReadingGuideDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val metadataOverrideStore: WorkMetadataOverrideStore,
    private val downloadManager: KomnibusDownloadManager,
    private val connectivityObserver: NetworkConnectivityObserver,
    private val notesDao: NotesDao,
    private val comicIdentityResolver: ComicIdentityResolver,
    private val notesSyncCoordinator: NotesSyncCoordinator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkDetailUiState())
    val uiState: StateFlow<WorkDetailUiState> = _uiState.asStateFlow()

    private var loadedKey: String? = null

    init {
        viewModelScope.launch {
            connectivityObserver.isOnline.collect { online ->
                _uiState.update { it.copy(isOffline = !online) }
            }
        }
    }

    fun toggleShowAllWhenOffline() {
        _uiState.update { it.copy(showAllWhenOffline = !it.showAllWhenOffline) }
    }

    fun load(sourceId: String, workKey: String) {
        val composite = "$sourceId::$workKey"
        if (loadedKey == composite) return
        loadedKey = composite

        val workId = composite.stableId()

        viewModelScope.launch {
            launch {
                notesDao.observeActiveParty().collect { party ->
                    _uiState.update { it.copy(myAuthorId = party?.authorId ?: "local-reader") }
                }
            }
            launch {
                workDao.observeWork(workId).collect { entity ->
                    if (entity != null) {
                        val base = entity.toDomain()
                        val override = metadataOverrideStore.getOverride(base.id)
                        _uiState.update {
                            it.copy(
                                work = applyMetadataOverride(base, override),
                                hasMetadataOverride = override != null,
                            )
                        }
                    }
                }
            }
            launch {
                metadataOverrideStore.overrides.collect { overrides ->
                    val current = _uiState.value.work ?: return@collect
                    val ov = overrides[current.id]
                    _uiState.update {
                        it.copy(
                            work = if (ov != null) applyMetadataOverride(current, ov) else current,
                            hasMetadataOverride = ov != null,
                        )
                    }
                }
            }
            launch {
                preferencesRepository.preferences.collect { prefs ->
                    _uiState.update {
                        it.copy(
                            readingStatus = prefs.workReadingStatuses[workId] ?: ReadingStatus.NONE,
                            lockedShelves = prefs.lockedShelves,
                            workShelves = prefs.workShelves,
                        )
                    }
                }
            }
            launch {
                workDao.observeLibrary().collect { entities ->
                    _uiState.update { st ->
                        st.copy(
                            libraryWorks = entities.map { e ->
                                val w = e.toDomain()
                                metadataOverrideStore.applyTo(w)
                            },
                        )
                    }
                }
            }
            launch {
                readingGuideDao.observeGuides().collect { guides ->
                    _uiState.update { it.copy(readingGuides = guides.map { g -> g.toDomain() }) }
                }
            }
            launch {
                entryDao.observeEntriesForWork(workId).collect { list ->
                    _uiState.update { it.copy(entries = list.map { e -> e.toDomain() }) }
                }
            }
            launch {
                notesDao.observeActiveParty().collect { party ->
                    _uiState.update { it.copy(myAuthorId = party?.authorId ?: "local-reader") }
                }
            }
            launch {
                workDao.observeWork(workId).collect { entity ->
                    val title = entity?.title ?: return@collect
                    val prefix = comicIdentityResolver.computeCanonicalIssueKey(title, "", null)
                        .substringBefore("#") + "#%"
                    notesDao.observeNotesForSeries(prefix, title).collect { noteRows ->
                        _uiState.update { it.copy(seriesNotes = noteRows.map { r -> r.toDomain() }) }
                    }
                }
            }
            launch {
                combine(
                    notesDao.observeActiveParty(),
                    workDao.observeWork(workId),
                    entryDao.observeEntriesForWork(workId),
                    notesSyncCoordinator.roster,
                ) { party, workEntity, entryEntities, roster ->
                    if (party == null || workEntity == null) {
                        Triple(
                            emptyList<PartnerSeriesProgressUi>(),
                            emptyMap<String, List<PartnerIssueMarker>>(),
                            emptyMap<String, String>(),
                        )
                    } else {
                        val seriesKey = comicIdentityResolver.computeCanonicalIssueKey(workEntity.title, "", null)
                            .substringBefore("#")
                        val seriesProgress = PartyRosterFilter.buildPartnerSeriesProgress(
                            myAuthorId = party.authorId,
                            myKnownSeriesKeys = setOf(seriesKey),
                            manifestMembers = roster.members,
                            partnerProgress = roster.partnerProgress,
                            includeAllSeries = false,
                        )
                        val issueMap = PartyRosterFilter.buildIssueProgressMap(
                            myAuthorId = party.authorId,
                            manifestMembers = roster.members,
                            partnerProgress = roster.partnerProgress,
                        )
                        val keysByEntryId = entryEntities.associate { e ->
                            e.id to comicIdentityResolver.computeCanonicalIssueKey(workEntity.title, e.title, e.number)
                        }
                        val byEntryId = entryEntities.mapNotNull { e ->
                            val issueKey = keysByEntryId[e.id] ?: return@mapNotNull null
                            val markers = issueMap[issueKey]
                            if (markers.isNullOrEmpty()) null else e.id to markers
                        }.toMap()
                        Triple(seriesProgress, byEntryId, keysByEntryId)
                    }
                }.collect { (seriesProgress, markersByEntryId, keysByEntryId) ->
                    _uiState.update {
                        it.copy(
                            partnerSeriesProgress = seriesProgress,
                            partnerMarkersByEntryId = markersByEntryId,
                            canonicalIssueKeysByEntryId = keysByEntryId,
                        )
                    }
                }
            }

            val source = sourceRegistry.getSourceById(sourceId)
            if (source == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Source '$sourceId' is not installed or enabled. Install & trust the extension in Sources to fetch new chapters.",
                    )
                }
                return@launch
            }
            val isLocal = SourceCapability.OFFLINE_LOCAL in source.capabilities
            _uiState.update { it.copy(isOfflineLocalSource = isLocal) }

            runCatching {
                val existingWork = workDao.observeWork(workId).firstOrNull()?.toDomain()
                val existingEntries = entryDao.observeEntriesForWork(workId).firstOrNull()
                    ?.associateBy { it.sourceKey }
                    ?: emptyMap()

                if (!connectivityObserver.isOnline.value && !isLocal && existingWork != null) {
                    _uiState.update { it.copy(isLoading = false, error = null) }
                    return@runCatching
                }

                val details = source.getWorkDetails(workKey)
                val now = System.currentTimeMillis()
                val classifiedFormat = ComicFormatClassifier.classify(
                    sourceName = source.name,
                    title = details.title.ifBlank { existingWork?.title ?: workKey },
                    publisher = details.publisher ?: existingWork?.publisher,
                    genres = details.genres.ifEmpty { existingWork?.genres ?: emptyList() },
                    summary = details.summary ?: existingWork?.summary,
                    explicitHint = details.formatHint,
                )
                // Upgrade previously misclassified default-MANGA entries automatically while preserving explicit ComicInfo Manga hints
                val resolvedFormat = when {
                    existingWork == null -> classifiedFormat
                    details.formatHint == ComicFormat.MANGA -> ComicFormat.MANGA
                    existingWork.format == ComicFormat.MANGA && classifiedFormat != ComicFormat.MANGA -> classifiedFormat
                    else -> existingWork.format
                }
                val mergedWork = Work(
                    id = workId,
                    sourceId = sourceId,
                    sourceKey = workKey,
                    title = details.title.ifBlank { existingWork?.title ?: workKey },
                    format = resolvedFormat,
                    coverUrl = details.coverUrl?.takeIf { it.isNotBlank() } ?: existingWork?.coverUrl,
                    summary = details.summary?.takeIf { it.isNotBlank() } ?: existingWork?.summary,
                    publisher = details.publisher?.takeIf { it.isNotBlank() } ?: existingWork?.publisher,
                    startYear = details.startYear ?: existingWork?.startYear,
                    authors = details.authors.ifEmpty { existingWork?.authors ?: emptyList() },
                    artists = details.artists.ifEmpty { existingWork?.artists ?: emptyList() },
                    characters = details.characters.ifEmpty { existingWork?.characters ?: emptyList() },
                    genres = details.genres.ifEmpty { existingWork?.genres ?: emptyList() },
                    status = if (details.status == app.komnibus.core.model.PublicationStatus.UNKNOWN && existingWork != null) existingWork.status else details.status,
                    readingModeOverride = existingWork?.readingModeOverride,
                    inLibrary = existingWork?.inLibrary ?: false,
                    addedAtEpochMs = existingWork?.addedAtEpochMs ?: now,
                    updatedAtEpochMs = now,
                )
                workDao.upsert(mergedWork.toEntity())

                val remoteEntries = source.getEntries(workKey)
                val mergedEntries = remoteEntries.map { stub ->
                    val prev = existingEntries[stub.sourceKey]
                    val entryId = prev?.id ?: "$workId::${stub.sourceKey}".stableId()
                    val preservedDownload = when {
                        prev?.downloadState == DownloadState.QUEUED || prev?.downloadState == DownloadState.DOWNLOADING -> prev.downloadState
                        downloadManager.getOfflineArchive(workId, entryId) != null -> DownloadState.DOWNLOADED
                        else -> prev?.downloadState ?: DownloadState.NOT_DOWNLOADED
                    }
                    Entry(
                        id = entryId,
                        workId = workId,
                        sourceKey = stub.sourceKey,
                        title = stub.title.ifBlank { prev?.title ?: stub.sourceKey },
                        number = stub.number ?: prev?.number,
                        type = stub.type,
                        scanlatorOrImprint = stub.scanlatorOrImprint ?: prev?.scanlatorOrImprint,
                        isRead = prev?.isRead ?: false,
                        lastPageRead = prev?.lastPageRead ?: 0,
                        totalPages = prev?.totalPages ?: 0,
                        lastPanelIndex = prev?.lastPanelIndex ?: 0,
                        downloadState = preservedDownload,
                        publishedAtEpochMs = stub.publishedAtEpochMs ?: prev?.publishedAtEpochMs,
                        lastReadAtEpochMs = prev?.lastReadAtEpochMs,
                    ).toEntity()
                }
                if (mergedEntries.isNotEmpty()) {
                    entryDao.upsertAll(mergedEntries)
                }
                _uiState.update { it.copy(isLoading = false, error = null) }
            }.onFailure { err ->
                if (!connectivityObserver.isOnline.value && !isLocal && _uiState.value.work != null) {
                    _uiState.update { it.copy(isLoading = false, error = null) }
                } else {
                    _uiState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load series.") }
                }
            }
        }
    }

    fun retry(sourceId: String, workKey: String) {
        loadedKey = null
        load(sourceId, workKey)
    }

    fun toggleInLibrary() {
        val current = _uiState.value.work ?: return
        viewModelScope.launch {
            workDao.upsert(
                current.copy(
                    inLibrary = !current.inLibrary,
                    updatedAtEpochMs = System.currentTimeMillis(),
                ).toEntity(),
            )
        }
    }

    fun updateFormat(format: ComicFormat) {
        val current = _uiState.value.work ?: return
        if (current.format == format) return
        viewModelScope.launch {
            workDao.updateFormat(current.id, format)
            // Clear any stale readingModeOverride so the reader immediately uses the new format's natural swipe direction
            workDao.updateReadingModeOverride(current.id, null)
        }
    }

    fun toggleEntryRead(entry: Entry) {
        val nextRead = !entry.isRead
        viewModelScope.launch {
            entryDao.setEntryReadState(entry.id, nextRead, System.currentTimeMillis())
            if (notesDao.getActiveParty() != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 5_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun markAllEntriesRead(markRead: Boolean) {
        val work = _uiState.value.work ?: return
        viewModelScope.launch {
            entryDao.setAllEntriesReadState(work.id, markRead, System.currentTimeMillis())
            if (notesDao.getActiveParty() != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 5_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun setChapterFilter(filter: ChapterFilter) {
        _uiState.update { it.copy(chapterFilter = filter) }
    }

    fun toggleSortDescending() {
        _uiState.update { it.copy(sortDescending = !it.sortDescending) }
    }

    fun markThisAndPreviousRead(target: Entry) {
        val ordered = _uiState.value.entries
        val idx = ordered.indexOfFirst { it.id == target.id }
        if (idx < 0) return
        val ids = ordered.subList(0, idx + 1).map { it.id }
        viewModelScope.launch {
            entryDao.setReadStateForEntryIds(ids, isRead = true, timestampMs = System.currentTimeMillis())
            if (notesDao.getActiveParty() != null) {
                notesSyncCoordinator.syncNow(minIntervalMs = 5_000L, scheduleRetryOnFailure = true)
            }
        }
    }

    fun batchDownloadUnread(limit: Int?) {
        val work = _uiState.value.work ?: return
        if (_uiState.value.isOfflineLocalSource) return
        val targets = _uiState.value.entries
            .filter { !it.isRead && it.downloadState != DownloadState.DOWNLOADED && it.downloadState != DownloadState.DOWNLOADING }
            .let { list -> if (limit != null) list.take(limit) else list }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            for (entry in targets) {
                downloadManager.enqueueDownload(
                    sourceId = work.sourceId,
                    workId = work.id,
                    entryId = entry.id,
                    entryKey = entry.sourceKey,
                )
            }
        }
    }

    fun toggleDownload(entry: Entry) {
        val work = _uiState.value.work ?: return
        viewModelScope.launch {
            if (entry.downloadState == DownloadState.DOWNLOADED ||
                entry.downloadState == DownloadState.QUEUED ||
                entry.downloadState == DownloadState.DOWNLOADING
            ) {
                downloadManager.deleteDownload(work.id, entry.id)
            } else {
                downloadManager.enqueueDownload(
                    sourceId = work.sourceId,
                    workId = work.id,
                    entryId = entry.id,
                    entryKey = entry.sourceKey,
                )
            }
        }
    }
    fun setReadingStatus(status: ReadingStatus) {
        val workId = _uiState.value.work?.id ?: return
        viewModelScope.launch {
            preferencesRepository.setWorkReadingStatus(workId, status)
        }
    }

    fun saveMetadataOverride(override: WorkMetadataOverride) {
        metadataOverrideStore.saveOverride(override)
        _uiState.update { st ->
            st.copy(
                work = st.work?.let { applyMetadataOverride(it, override) },
                hasMetadataOverride = true,
            )
        }
    }

    fun resetMetadataOverride() {
        val workId = _uiState.value.work?.id ?: return
        metadataOverrideStore.clearOverride(workId)
        viewModelScope.launch {
            val fresh = workDao.observeWork(workId).firstOrNull()?.toDomain()
            if (fresh != null) {
                _uiState.update { it.copy(work = fresh, hasMetadataOverride = false) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkDetailScreen(
    sourceId: String,
    workKey: String,
    onBack: () -> Unit,
    onOpenReader: (sourceId: String, workId: String, entryId: String, entryKey: String, title: String) -> Unit,
    onOpenReaderAtNote: (
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        pageIndex: Int,
        noteId: String,
    ) -> Unit = { sId, wId, eId, eKey, t, _, _ -> onOpenReader(sId, wId, eId, eKey, t) },
    onMigrateWork: (workId: String) -> Unit = {},
    onOpenWork: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onOpenGuide: (guideId: String) -> Unit = {},
    onSearchTagGlobally: (query: String) -> Unit = {},
    hiddenShelvesUnlocked: Boolean = false,
    viewModel: WorkDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(sourceId, workKey) {
        viewModel.load(sourceId, workKey)
    }

    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showSeriesNotesSheet by remember { mutableStateOf(false) }
    var showDownloadMenu by remember { mutableStateOf(false) }
    var showEditInfoDialog by remember { mutableStateOf(false) }
    var selectedMetaTag by remember { mutableStateOf<Pair<String, String>?>(null) }
    var customCoverPreviewPath by remember { mutableStateOf<String?>(null) }
    var activeWifiShare by remember { mutableStateOf<ActiveWifiComicShare?>(null) }

    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val workId = state.work?.id ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            runCatching {
                val dir = File(context.filesDir, "custom_covers").apply { mkdirs() }
                val dest = File(dir, "$workId.img")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                customCoverPreviewPath = "file://${dest.absolutePath}"
            }
        }
    }

    DisposableEffect(activeWifiShare) {
        val current = activeWifiShare
        onDispose { current?.stop?.invoke() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.work?.title ?: "Series Details",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val activeWork = state.work
                    if (state.seriesNotes.isNotEmpty()) {
                        IconButton(onClick = { showSeriesNotesSheet = true }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.StickyNote2,
                                contentDescription = "Series notes (${state.seriesNotes.size})",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (activeWork != null) {
                        IconButton(
                            onClick = {
                                customCoverPreviewPath = null
                                showEditInfoDialog = true
                            },
                        ) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Edit info & cover",
                            )
                        }
                        IconButton(onClick = { onMigrateWork(activeWork.id) }) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = "Migrate to another source",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        when {
            state.isLoading && state.work == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.error != null && state.work == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.error ?: "Error loading series",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            else -> {
                val work = state.work
                Box(modifier = Modifier.fillMaxSize()) {
                    ComicPaperBackdrop(topHeightDp = 180f, bottomHeightDp = 100f)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                    if (state.error != null) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        Text(
                                            text = state.error.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        val activeWork = state.work
                                        if (activeWork != null) {
                                            TextButton(onClick = { onMigrateWork(activeWork.id) }) {
                                                Text("Migrate", maxLines = 1, softWrap = false)
                                            }
                                        }
                                        TextButton(onClick = { viewModel.retry(sourceId, workKey) }) {
                                            Text("Retry", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (work != null) {
                        item {
                            val isHero = LocalKomnibusStyle.current == AppVisualStyle.COMIC_HERO
                            val isDark = LocalKomnibusIsDark.current
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (isHero && work.coverUrl != null) {
                                    AsyncImage(
                                        model = work.coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .matchParentSize()
                                            .blur(24.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(
                                                        MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                                        MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                                        MaterialTheme.colorScheme.background,
                                                    ),
                                                ),
                                            ),
                                    )
                                    HalftoneDotBackdrop(
                                        modifier = Modifier.matchParentSize(),
                                        dotColor = if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        spacingDp = 11f,
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 112.dp, height = 168.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (work.coverUrl != null) {
                                                AsyncImage(
                                                    model = work.coverUrl,
                                                    contentDescription = work.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Rounded.AutoStories,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(36.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = work.title,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 4,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val subtitle = listOfNotNull(
                                                work.publisher,
                                                work.startYear?.toString(),
                                                work.format.name.replace('_', ' '),
                                            ).joinToString(" • ")
                                            if (subtitle.isNotBlank()) {
                                                Text(
                                                    text = subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(top = 4.dp),
                                                )
                                            }
                                            if (work.authors.isNotEmpty()) {
                                                Text(
                                                    text = "By ${work.authors.joinToString(", ")}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(top = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = viewModel::toggleInLibrary,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = if (work.inLibrary) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (work.inLibrary) "In Library" else "Add to Library",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        val firstUnread = state.visibleEntries.firstOrNull { !it.isRead } ?: state.visibleEntries.firstOrNull()
                                        if (firstUnread != null) {
                                            Button(
                                                onClick = {
                                                    onOpenReader(
                                                        work.sourceId,
                                                        work.id,
                                                        firstUnread.id,
                                                        firstUnread.sourceKey,
                                                        firstUnread.title,
                                                    )
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Read",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                    if (state.partnerSeriesProgress.isNotEmpty()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = "Party Reading Progress",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                state.partnerSeriesProgress.forEach { p ->
                                                    val latest = p.latestIssue
                                                    val accent = Color(p.pinColorHex)
                                                    val statusLabel = if (latest.isRead) {
                                                        "${latest.issueLabel} • Finished"
                                                    } else if (latest.totalPages > 0) {
                                                        "${latest.issueLabel} • Page ${latest.maxPageRead + 1}/${latest.totalPages}"
                                                    } else {
                                                        "${latest.issueLabel} • Page ${latest.maxPageRead + 1}"
                                                    }
                                                    val fraction = when {
                                                        latest.isRead -> 1f
                                                        latest.totalPages > 0 -> ((latest.maxPageRead + 1f) / latest.totalPages).coerceIn(0f, 1f)
                                                        else -> 0f
                                                    }
                                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(9.dp)
                                                                        .clip(CircleShape)
                                                                        .background(accent),
                                                                )
                                                                Text(
                                                                    text = p.displayName,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = accent,
                                                                )
                                                            }
                                                            Text(
                                                                text = buildString {
                                                                    append(statusLabel)
                                                                    if (p.completedIssueCount > 0) {
                                                                        append(" • ${p.completedIssueCount} finished")
                                                                    }
                                                                },
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                        if (fraction > 0f) {
                                                            LinearProgressIndicator(
                                                                progress = { fraction },
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .height(4.dp)
                                                                    .clip(RoundedCornerShape(999.dp)),
                                                                color = accent,
                                                                trackColor = accent.copy(alpha = 0.16f),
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

                        if (!work.summary.isNullOrBlank()) {
                            item {
                                Text(
                                    text = work.summary.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }

                        item {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Format:",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                )
                                listOf(
                                    ComicFormat.WESTERN_COMIC to "Comic",
                                    ComicFormat.MANGA to "Manga",
                                    ComicFormat.WEBTOON to "Webtoon",
                                ).forEach { (fmt, label) ->
                                    FilterChip(
                                        selected = work.format == fmt,
                                        onClick = { viewModel.updateFormat(fmt) },
                                        label = { Text(label, maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                        }

                        item {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Status:",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                )
                                ReadingStatus.entries.filter { it != ReadingStatus.NONE }.forEach { status ->
                                    FilterChip(
                                        selected = state.readingStatus == status,
                                        onClick = {
                                            viewModel.setReadingStatus(
                                                if (state.readingStatus == status) ReadingStatus.NONE else status,
                                            )
                                        },
                                        label = { Text(status.label, maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                        }

                        val metaChips = buildList<Pair<String, String>> {
                            work.publisher?.takeIf { it.isNotBlank() }?.let { add("Publisher" to it) }
                            work.authors.forEach { if (it.isNotBlank()) add("Writer" to it) }
                            work.artists.forEach { if (it.isNotBlank()) add("Artist" to it) }
                            work.characters.forEach { if (it.isNotBlank()) add("Character" to it) }
                            work.genres.forEach { if (it.isNotBlank()) add("Genre" to it) }
                        }.distinctBy { "${it.first}:${it.second.lowercase()}" }

                        if (metaChips.isNotEmpty()) {
                            item {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    metaChips.take(18).forEach { (kind, value) ->
                                        AssistChip(
                                            onClick = { selectedMetaTag = kind to value },
                                            label = {
                                                Text(
                                                    text = if (kind == "Genre") value else "$kind: $value",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.isOffline && !state.isOfflineLocalSource) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.CloudOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = if (state.showAllWhenOffline) {
                                            "Offline — showing all chapters"
                                        } else {
                                            "Offline — showing downloaded issues only"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = viewModel::toggleShowAllWhenOffline) {
                                        Text(if (state.showAllWhenOffline) "Downloaded" else "Show All", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val allRead = state.visibleEntries.isNotEmpty() && state.visibleEntries.all { it.isRead }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Issues & Chapters (${state.visibleEntries.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!state.isOfflineLocalSource && state.entries.isNotEmpty()) {
                                        Box {
                                            IconButton(onClick = { showDownloadMenu = true }) {
                                                Icon(Icons.Rounded.Download, contentDescription = "Batch download")
                                            }
                                            DropdownMenu(expanded = showDownloadMenu, onDismissRequest = { showDownloadMenu = false }) {
                                                DropdownMenuItem(text = { Text("Download next 1 unread") }, onClick = { showDownloadMenu = false; viewModel.batchDownloadUnread(1) })
                                                DropdownMenuItem(text = { Text("Download next 5 unread") }, onClick = { showDownloadMenu = false; viewModel.batchDownloadUnread(5) })
                                                DropdownMenuItem(text = { Text("Download all unread") }, onClick = { showDownloadMenu = false; viewModel.batchDownloadUnread(null) })
                                            }
                                        }
                                    }
                                    IconButton(onClick = viewModel::toggleSortDescending) {
                                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Reverse chapter order")
                                    }
                                    if (state.visibleEntries.isNotEmpty()) {
                                        TextButton(onClick = { viewModel.markAllEntriesRead(!allRead) }) {
                                            Text(
                                                text = if (allRead) "All unread" else "All read",
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChapterFilter.entries.forEach { f ->
                                    FilterChip(
                                        selected = state.chapterFilter == f,
                                        onClick = { viewModel.setChapterFilter(f) },
                                        label = { Text(f.label, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }

                    items(state.visibleEntries, key = { it.id }) { entry ->
                        ListItem(
                            modifier = Modifier.clickable {
                                val w = work ?: return@clickable
                                onOpenReader(w.sourceId, w.id, entry.id, entry.sourceKey, entry.title)
                            },
                            headlineContent = {
                                Text(
                                    text = entry.title,
                                    fontWeight = if (entry.isRead) FontWeight.Normal else FontWeight.SemiBold,
                                    color = if (entry.isRead) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                val partnerMarkers = state.partnerMarkersByEntryId[entry.id].orEmpty()
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (entry.totalPages > 0) {
                                        Column(modifier = Modifier.padding(top = 4.dp)) {
                                            Text(
                                                text = if (entry.isRead) {
                                                    "Read"
                                                } else {
                                                    "Page ${entry.lastPageRead + 1} of ${entry.totalPages}"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                            LinearProgressIndicator(
                                                progress = { entry.progressFraction },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 4.dp),
                                            )
                                        }
                                    } else if (entry.isRead) {
                                        Text(
                                            text = "Read",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (partnerMarkers.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            partnerMarkers.forEach { marker ->
                                                val accent = Color(marker.pinColorHex)
                                                val markerText = if (marker.isRead) {
                                                    "${marker.displayName}: Finished"
                                                } else if (marker.totalPages > 0) {
                                                    "${marker.displayName}: p.${marker.maxPageRead + 1}/${marker.totalPages}"
                                                } else {
                                                    "${marker.displayName}: p.${marker.maxPageRead + 1}"
                                                }
                                                Surface(
                                                    color = accent.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(999.dp),
                                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(6.dp)
                                                                .clip(CircleShape)
                                                                .background(accent),
                                                        )
                                                        Text(
                                                            text = markerText,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = accent,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            trailingContent = {
                                var rowMenuOpen by remember { mutableStateOf(false) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.toggleEntryRead(entry) }) {
                                        Icon(
                                            imageVector = if (entry.isRead) {
                                                Icons.Rounded.CheckCircle
                                            } else {
                                                Icons.Rounded.CheckCircleOutline
                                            },
                                            contentDescription = if (entry.isRead) "Mark as unread" else "Mark as read",
                                            tint = if (entry.isRead) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { rowMenuOpen = true }) {
                                            Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                                        }
                                        DropdownMenu(expanded = rowMenuOpen, onDismissRequest = { rowMenuOpen = false }) {
                                            DropdownMenuItem(
                                                text = { Text("Mark this & previous read") },
                                                onClick = {
                                                    rowMenuOpen = false
                                                    viewModel.markThisAndPreviousRead(entry)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(if (entry.isRead) "Mark unread" else "Mark read") },
                                                onClick = {
                                                    rowMenuOpen = false
                                                    viewModel.toggleEntryRead(entry)
                                                },
                                            )
                                            if (state.isOfflineLocalSource) {
                                                val localFile = File(entry.sourceKey)
                                                if (localFile.exists() && localFile.isFile) {
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(Icons.Rounded.Wifi, contentDescription = null) },
                                                        text = { Text("Send over Wi-Fi (QR)") },
                                                        onClick = {
                                                            rowMenuOpen = false
                                                            activeWifiShare?.stop?.invoke()
                                                            activeWifiShare = LocalWifiComicShareServer.startOneShot(localFile).getOrNull()
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (!state.isOfflineLocalSource) {
                                        when (entry.downloadState) {
                                            DownloadState.QUEUED, DownloadState.DOWNLOADING -> {
                                                IconButton(onClick = { viewModel.toggleDownload(entry) }) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        strokeWidth = 2.dp,
                                                    )
                                                }
                                            }
                                            DownloadState.DOWNLOADED -> {
                                                IconButton(onClick = { viewModel.toggleDownload(entry) }) {
                                                    Icon(
                                                        Icons.Rounded.DownloadDone,
                                                        contentDescription = "Remove offline download",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }
                                            DownloadState.ERROR -> {
                                                IconButton(onClick = { viewModel.toggleDownload(entry) }) {
                                                    Icon(
                                                        Icons.Rounded.Refresh,
                                                        contentDescription = "Retry failed download",
                                                        tint = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                            }
                                            else -> {
                                                IconButton(onClick = { viewModel.toggleDownload(entry) }) {
                                                    Icon(
                                                        Icons.Rounded.Download,
                                                        contentDescription = "Download offline",
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                }
            }
        }
    }

    val wifiShare = activeWifiShare
    if (wifiShare != null) {
        val qrBmp = remember(wifiShare.shareUrl) {
            runCatching { PartyQrCodec.renderQrBitmap(wifiShare.shareUrl, 400) }.getOrNull()
        }
        ModalBottomSheet(
            onDismissRequest = {
                wifiShare.stop()
                activeWifiShare = null
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Send Over Wi-Fi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text(wifiShare.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (qrBmp != null) {
                    Image(
                        bitmap = qrBmp.asImageBitmap(),
                        contentDescription = "Wi-Fi transfer QR",
                        modifier = Modifier.size(210.dp),
                    )
                }
                Text(
                    text = "Scan from another phone on the same Wi-Fi:\n${wifiShare.shareUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = {
                    wifiShare.stop()
                    activeWifiShare = null
                }) {
                    Text("Stop Sharing")
                }
            }
        }
    }

    if (showSeriesNotesSheet) {
        val activeWork = state.work
        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
        ModalBottomSheet(
            onDismissRequest = { showSeriesNotesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Series Notes (${state.seriesNotes.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                )
                state.seriesNotes.forEach { note ->
                    val matchedEntry = state.entries.firstOrNull { e ->
                        state.canonicalIssueKeysByEntryId[e.id] == note.canonicalIssueKey
                    } ?: state.entries.firstOrNull { e ->
                        activeWork != null && e.title.equals(note.issueLabel, ignoreCase = true)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = activeWork != null && matchedEntry != null) {
                                if (activeWork != null && matchedEntry != null) {
                                    showSeriesNotesSheet = false
                                    onOpenReaderAtNote(
                                        activeWork.sourceId,
                                        activeWork.id,
                                        matchedEntry.id,
                                        matchedEntry.sourceKey,
                                        matchedEntry.title,
                                        note.pageIndex,
                                        note.id,
                                    )
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(note.authorColorHex)),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${note.authorName} • ${note.issueLabel} • p.${note.pageIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val isSpoilerHidden = note.authorId != state.myAuthorId && (
                                    matchedEntry == null ||
                                        (!matchedEntry.isRead && note.pageIndex > matchedEntry.lastPageRead)
                                    )
                                Text(
                                    text = if (isSpoilerHidden) {
                                        "Spoiler hidden — read to page ${note.pageIndex + 1}" +
                                            if (matchedEntry != null) " (tap to jump)" else ""
                                    } else {
                                        note.body
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSpoilerHidden) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = fmt.format(Date(note.updatedAtEpochMs)),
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

    selectedMetaTag?.let { (kind, value) ->
        val lower = value.lowercase()
        val matchingWorks = state.libraryWorks.filter { w ->
            val hidden = !hiddenShelvesUnlocked &&
                state.lockedShelves.isNotEmpty() &&
                (state.workShelves[w.id]?.any { it in state.lockedShelves } == true)
            !hidden && (
                w.publisher?.lowercase() == lower ||
                    w.authors.any { it.lowercase() == lower } ||
                    w.artists.any { it.lowercase() == lower } ||
                    w.characters.any { it.lowercase() == lower } ||
                    w.genres.any { it.lowercase() == lower }
                )
        }
        val matchingGuides = state.readingGuides.filter { g ->
            g.title.lowercase().contains(lower) ||
                g.subtitle.orEmpty().lowercase().contains(lower) ||
                g.tags.any { it.lowercase().contains(lower) }
        }
        ModalBottomSheet(
            onDismissRequest = { selectedMetaTag = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("$kind: $value", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Button(
                    onClick = {
                        selectedMetaTag = null
                        onSearchTagGlobally(value)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Search all sources for \"$value\"")
                }
                if (matchingWorks.isNotEmpty()) {
                    Text("In Your Library (${matchingWorks.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    matchingWorks.forEach { mw ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedMetaTag = null
                                    onOpenWork(mw.sourceId, mw.sourceKey)
                                },
                        ) {
                            ListItem(
                                headlineContent = { Text(mw.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        listOfNotNull(mw.publisher, mw.startYear?.toString()).joinToString(" • "),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
                if (matchingGuides.isNotEmpty()) {
                    Text("Related Reading Guides (${matchingGuides.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    matchingGuides.forEach { g ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedMetaTag = null
                                    onOpenGuide(g.id)
                                },
                        ) {
                            ListItem(
                                leadingContent = { Icon(Icons.Rounded.Map, contentDescription = null) },
                                headlineContent = { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("${g.completedItems}/${g.totalItems} read") },
                            )
                        }
                    }
                }
                if (matchingWorks.isEmpty() && matchingGuides.isEmpty()) {
                    Text(
                        "No other series or guides matching \"$value\" in your library yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    val editWork = state.work
    if (showEditInfoDialog && editWork != null) {
        var title by remember(editWork.id) { mutableStateOf(editWork.title) }
        var publisher by remember(editWork.id) { mutableStateOf(editWork.publisher.orEmpty()) }
        var writers by remember(editWork.id) { mutableStateOf(editWork.authors.joinToString(", ")) }
        var artists by remember(editWork.id) { mutableStateOf(editWork.artists.joinToString(", ")) }
        var characters by remember(editWork.id) { mutableStateOf(editWork.characters.joinToString(", ")) }
        var genres by remember(editWork.id) { mutableStateOf(editWork.genres.joinToString(", ")) }
        var summary by remember(editWork.id) { mutableStateOf(editWork.summary.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditInfoDialog = false },
            title = { Text("Edit Info & Cover") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { coverPickerLauncher.launch(arrayOf("image/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (customCoverPreviewPath != null) "Custom Cover Selected ✓" else "Pick Custom Cover Image")
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = publisher, onValueChange = { publisher = it }, label = { Text("Publisher") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = writers, onValueChange = { writers = it }, label = { Text("Writers (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = artists, onValueChange = { artists = it }, label = { Text("Artists (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = characters, onValueChange = { characters = it }, label = { Text("Characters (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = genres, onValueChange = { genres = it }, label = { Text("Genres (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("Summary") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                    if (state.hasMetadataOverride) {
                        TextButton(
                            onClick = {
                                viewModel.resetMetadataOverride()
                                showEditInfoDialog = false
                            },
                        ) {
                            Text("Reset to Source Metadata")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        fun splitCsv(raw: String): List<String>? =
                            raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() }
                        viewModel.saveMetadataOverride(
                            WorkMetadataOverride(
                                workId = editWork.id,
                                title = title.trim().takeIf { it.isNotBlank() },
                                coverUrl = customCoverPreviewPath ?: editWork.coverUrl,
                                publisher = publisher.trim().takeIf { it.isNotBlank() },
                                authors = splitCsv(writers),
                                artists = splitCsv(artists),
                                characters = splitCsv(characters),
                                genres = splitCsv(genres),
                                summary = summary.trim().takeIf { it.isNotBlank() },
                            ),
                        )
                        showEditInfoDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditInfoDialog = false }) { Text("Cancel") }
            },
        )
    }
}

private fun String.stableId(): String =
    MessageDigest.getInstance("SHA-1").digest(toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
