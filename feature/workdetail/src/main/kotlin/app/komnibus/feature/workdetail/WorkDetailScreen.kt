package app.komnibus.feature.workdetail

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
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.MessageDigest
import javax.inject.Inject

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
) {
    val visibleEntries: List<Entry>
        get() = if (isOffline && !isOfflineLocalSource && !showAllWhenOffline) {
            entries.filter { it.downloadState == DownloadState.DOWNLOADED }
        } else {
            entries
        }
}

@HiltViewModel
class WorkDetailViewModel @Inject constructor(
    private val sourceRegistry: SourceRegistry,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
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
                        _uiState.update { it.copy(work = entity.toDomain()) }
                    }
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
                    explicitHint = details.formatHint.takeIf { it != ComicFormat.MANGA },
                )
                // Upgrade previously misclassified default-MANGA entries automatically while keeping explicit non-MANGA choices
                val resolvedFormat = when {
                    existingWork == null -> classifiedFormat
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
    viewModel: WorkDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(sourceId, workKey) {
        viewModel.load(sourceId, workKey)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showSeriesNotesSheet by remember { mutableStateOf(false) }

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

                        if (work.genres.isNotEmpty()) {
                            item {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    work.genres.take(8).forEach { tag ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp),
                                        ) {
                                            Text(
                                                text = tag,
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Issues & Chapters (${state.visibleEntries.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            if (state.visibleEntries.isNotEmpty()) {
                                TextButton(onClick = { viewModel.markAllEntriesRead(!allRead) }) {
                                    Text(
                                        text = if (allRead) "Mark all unread" else "Mark all read",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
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
                            },
                            trailingContent = {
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
                        activeWork != null &&
                            e.title.equals(note.issueLabel, ignoreCase = true)
                    } ?: state.entries.firstOrNull()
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
                                val isSpoilerHidden = note.authorId != state.myAuthorId &&
                                    matchedEntry != null &&
                                    !matchedEntry.isRead &&
                                    note.pageIndex > matchedEntry.lastPageRead
                                Text(
                                    text = if (isSpoilerHidden) {
                                        "Spoiler hidden — read to page ${note.pageIndex + 1} (tap to jump)"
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
}

private fun String.stableId(): String =
    MessageDigest.getInstance("SHA-1").digest(toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
