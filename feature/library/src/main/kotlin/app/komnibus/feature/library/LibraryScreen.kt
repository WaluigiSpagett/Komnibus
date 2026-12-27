package app.komnibus.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import app.komnibus.core.datastore.WorkMetadataOverrideStore
import app.komnibus.core.model.ReadingStatus
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.dao.WorkReadingStatsRow
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.datastore.UserPreferences
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ComicFormatClassifier
import app.komnibus.core.model.LibrarySortOrder
import app.komnibus.core.model.Work
import app.komnibus.core.network.NetworkConnectivityObserver
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.ComicPosterCard
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.KomnibusPageTitleBadge
import app.komnibus.engine.metadata.LibraryUpdateEngine
import app.komnibus.engine.metadata.LibraryUpdateItem
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.SourceRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val selectedFormat: ComicFormat? = null,
    val selectedShelf: String? = null,
    val multiFilter: LibraryMultiFilter = LibraryMultiFilter(),
    val metadataFacets: LibraryMetadataFacets = LibraryMetadataFacets(),
    val sortOrder: LibrarySortOrder = LibrarySortOrder.TITLE_ASC,
    val customShelves: List<String> = emptyList(),
    val lockedShelves: Set<String> = emptySet(),
    val hiddenShelvesUnlocked: Boolean = false,
    val workShelves: Map<String, Set<String>> = emptyMap(),
    val workReadingStatuses: Map<String, ReadingStatus> = emptyMap(),
    val works: List<Work> = emptyList(),
    val unreadByWorkId: Map<String, Int> = emptyMap(),
    val selectedWorkIds: Set<String> = emptySet(),
    val isOffline: Boolean = false,
    val downloadedOnlyFilter: Boolean = false,
    val offlineOverrideShowAll: Boolean = false,
    val totalLibraryCount: Int = 0,
    val offlineAvailableWorkIds: Set<String> = emptySet(),
) {
    val isFilteringDownloadedOnly: Boolean
        get() = (isOffline && !offlineOverrideShowAll) || downloadedOnlyFilter
    val isSelectionMode: Boolean
        get() = selectedWorkIds.isNotEmpty()
    val hasLockedShelves: Boolean
        get() = lockedShelves.isNotEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val metadataOverrideStore: WorkMetadataOverrideStore,
    private val sourceRegistry: SourceRegistry,
    private val libraryUpdateEngine: LibraryUpdateEngine,
    connectivityObserver: NetworkConnectivityObserver,
) : ViewModel() {
    val libraryUpdates: StateFlow<List<LibraryUpdateItem>> = libraryUpdateEngine.updates
    val isCheckingUpdates: StateFlow<Boolean> = libraryUpdateEngine.isChecking
    private val updateStatus = MutableStateFlow<String?>(null)
    val updateStatusMessage: StateFlow<String?> = updateStatus
    val autoUpdateEnabled: StateFlow<Boolean> = preferencesRepository.preferences
        .let { flow -> kotlinx.coroutines.flow.MutableStateFlow(false).also { mf ->
            viewModelScope.launch { flow.collect { mf.value = it.libraryAutoUpdateEnabled } }
        } }

    fun checkForUpdatesNow() {
        viewModelScope.launch {
            updateStatus.value = "Checking library sources for new chapters…"
            val res = libraryUpdateEngine.checkLibraryForUpdates(triggerAutoDownload = true, sendNotification = true)
            updateStatus.value = when {
                res.checkedSeriesCount == 0 -> "No remote library series to check."
                res.newChapterCount == 0 -> "Checked ${res.checkedSeriesCount} series — all up to date."
                else -> "Found ${res.newChapterCount} new chapter(s)" +
                    if (res.autoDownloadedCount > 0) " (${res.autoDownloadedCount} auto-downloading)." else "."
            }
        }
    }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch { libraryUpdateEngine.setAutoUpdateEnabled(enabled) }
    }

    fun clearUpdatesFeed() {
        libraryUpdateEngine.clearUpdatesFeed()
    }
    private val selectedFormat = MutableStateFlow<ComicFormat?>(null)
    private val selectedShelf = MutableStateFlow<String?>(null)
    private val selectedWorkIds = MutableStateFlow<Set<String>>(emptySet())
    private val manualDownloadedOnly = MutableStateFlow(false)
    private val offlineOverrideShowAll = MutableStateFlow(false)
    private val multiFilter = MutableStateFlow(LibraryMultiFilter())
    private val hiddenShelvesUnlockedFlow = MutableStateFlow(false)

    fun setHiddenShelvesUnlocked(unlocked: Boolean) {
        hiddenShelvesUnlockedFlow.value = unlocked
        if (!unlocked && selectedShelf.value != null && selectedShelf.value in uiState.value.lockedShelves) {
            selectedShelf.value = null
        }
    }

    init {
        viewModelScope.launch {
            val sourcesById = sourceRegistry.sources.value.associateBy { it.id }
            val libraryWorks = workDao.observeLibrary().first()
            for (entity in libraryWorks) {
                if (entity.format != ComicFormat.MANGA) continue
                val srcName = sourcesById[entity.sourceId]?.name
                val inferred = ComicFormatClassifier.classify(
                    sourceName = srcName,
                    title = entity.title,
                    publisher = entity.publisher,
                    genres = entity.genres,
                    summary = entity.summary,
                )
                if (inferred != ComicFormat.MANGA) {
                    workDao.updateFormat(entity.id, inferred)
                }
            }
        }
    }

    private val worksFlow = selectedFormat.flatMapLatest { format ->
        if (format == null) workDao.observeLibrary() else workDao.observeLibraryByFormat(format)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(selectedFormat, selectedShelf, selectedWorkIds, multiFilter, hiddenShelvesUnlockedFlow) { f, sh, sel, mf, unlocked ->
            listOf(f, sh, sel, mf, unlocked)
        },
        combine(worksFlow, metadataOverrideStore.overrides) { entities, overrides ->
            entities.map { entity ->
                val domain = entity.toDomain()
                app.komnibus.core.datastore.applyMetadataOverride(domain, overrides[domain.id])
            }
        },
        entryDao.observeWorkReadingStats(),
        entryDao.observeDownloadedWorkIds(),
        combine(
            preferencesRepository.preferences,
            connectivityObserver.isOnline,
            manualDownloadedOnly,
            offlineOverrideShowAll,
            sourceRegistry.sources,
        ) { prefs, online, manualDl, overrideAll, sources ->
            val localIds = sources
                .filter { SourceCapability.OFFLINE_LOCAL in it.capabilities }
                .map { it.id }
                .toSet()
            listOf(prefs, online, manualDl, overrideAll, localIds)
        },
    ) { filterMeta, allWorks, statsRows, downloadedWorkIds, meta ->
        val format = filterMeta[0] as ComicFormat?
        val shelf = filterMeta[1] as String?
        @Suppress("UNCHECKED_CAST")
        val selection = filterMeta[2] as Set<String>
        val activeMultiFilter = filterMeta[3] as LibraryMultiFilter
        val hiddenUnlocked = filterMeta[4] as Boolean

        val prefs = meta[0] as UserPreferences
        val isOnline = meta[1] as Boolean
        val manualDl = meta[2] as Boolean
        val overrideAll = meta[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val localSourceIds = meta[4] as Set<String>

        val statsByWork: Map<String, WorkReadingStatsRow> = statsRows.associateBy { it.workId }
        val unreadByWork = statsRows.associate { it.workId to it.unreadCount }

        val dlSet = downloadedWorkIds.toSet()
        val offlineReadyIds = allWorks
            .filter { w -> w.id in dlSet || w.sourceId in localSourceIds || w.sourceId.startsWith("local:") }
            .map { it.id }
            .toSet()

        val effectiveFilterOffline = (!isOnline && !overrideAll) || manualDl
        val activeShelf = shelf?.takeIf {
            it in prefs.customShelves && (hiddenUnlocked || it !in prefs.lockedShelves)
        }

        val visibleForFacets = allWorks.filterNot { w ->
            LibraryFilterEngine.isHiddenByLockedShelf(w.id, prefs.workShelves, prefs.lockedShelves, hiddenUnlocked)
        }
        val facets = LibraryFilterEngine.extractMetadataFacets(visibleForFacets)

        val combinedFilter = activeMultiFilter.copy(
            format = format,
            shelf = activeShelf,
            downloadedOnly = activeMultiFilter.downloadedOnly || manualDl,
        )
        val filtered = LibraryFilterEngine.filterWorks(
            works = allWorks,
            filter = combinedFilter,
            workShelves = prefs.workShelves,
            lockedShelves = prefs.lockedShelves,
            hiddenShelvesUnlocked = hiddenUnlocked,
            workReadingStatuses = prefs.workReadingStatuses,
            unreadByWorkId = unreadByWork,
            offlineAvailableWorkIds = offlineReadyIds,
            forceDownloadedOnly = effectiveFilterOffline,
        )

        val sorted = when (prefs.librarySortOrder) {
            LibrarySortOrder.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            LibrarySortOrder.RECENTLY_READ -> filtered.sortedWith(
                compareByDescending<Work> { statsByWork[it.id]?.lastReadAt ?: 0L }
                    .thenBy { it.title.lowercase() },
            )
            LibrarySortOrder.UNREAD_DESC -> filtered.sortedWith(
                compareByDescending<Work> { unreadByWork[it.id] ?: 0 }
                    .thenBy { it.title.lowercase() },
            )
            LibrarySortOrder.DATE_ADDED_DESC -> filtered.sortedWith(
                compareByDescending<Work> { it.addedAtEpochMs }
                    .thenBy { it.title.lowercase() },
            )
        }

        LibraryUiState(
            selectedFormat = format,
            selectedShelf = activeShelf,
            multiFilter = activeMultiFilter,
            metadataFacets = facets,
            sortOrder = prefs.librarySortOrder,
            customShelves = prefs.customShelves,
            lockedShelves = prefs.lockedShelves,
            hiddenShelvesUnlocked = hiddenUnlocked,
            workShelves = prefs.workShelves,
            workReadingStatuses = prefs.workReadingStatuses,
            works = sorted,
            unreadByWorkId = unreadByWork,
            selectedWorkIds = selection.intersect(allWorks.map { it.id }.toSet()),
            isOffline = !isOnline,
            downloadedOnlyFilter = manualDl,
            offlineOverrideShowAll = overrideAll,
            totalLibraryCount = visibleForFacets.size,
            offlineAvailableWorkIds = offlineReadyIds,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun selectFormat(format: ComicFormat?) {
        selectedFormat.value = format
    }

    fun selectShelf(shelf: String?) {
        selectedShelf.value = shelf
    }

    fun updateMultiFilter(transform: (LibraryMultiFilter) -> LibraryMultiFilter) {
        multiFilter.value = transform(multiFilter.value)
    }

    fun resetMultiFilters() {
        multiFilter.value = LibraryMultiFilter()
    }

    fun setShelfLocked(shelf: String, locked: Boolean) {
        if (locked && !hiddenShelvesUnlockedFlow.value && selectedShelf.value == shelf) {
            selectedShelf.value = null
        }
        viewModelScope.launch { preferencesRepository.setShelfLocked(shelf, locked) }
    }

    fun setSelectedReadingStatus(status: ReadingStatus) {
        val ids = selectedWorkIds.value
        if (ids.isEmpty()) return
        viewModelScope.launch {
            preferencesRepository.setWorksReadingStatus(ids, status)
            selectedWorkIds.value = emptySet()
        }
    }

    fun setSortOrder(order: LibrarySortOrder) {
        viewModelScope.launch { preferencesRepository.setLibrarySortOrder(order) }
    }

    fun createShelf(name: String) {
        viewModelScope.launch { preferencesRepository.createShelf(name) }
    }

    fun deleteShelf(name: String) {
        if (selectedShelf.value == name) selectedShelf.value = null
        viewModelScope.launch { preferencesRepository.deleteShelf(name) }
    }

    fun toggleSelection(workId: String) {
        val current = selectedWorkIds.value
        selectedWorkIds.value = if (workId in current) current - workId else current + workId
    }

    fun clearSelection() {
        selectedWorkIds.value = emptySet()
    }

    fun markSelectedRead(isRead: Boolean) {
        val ids = selectedWorkIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            entryDao.setReadStateForWorks(ids, isRead, System.currentTimeMillis())
            selectedWorkIds.value = emptySet()
        }
    }

    fun assignSelectedToShelf(shelfName: String, assign: Boolean) {
        val ids = selectedWorkIds.value
        if (ids.isEmpty()) return
        viewModelScope.launch {
            preferencesRepository.assignWorksToShelf(ids, shelfName, assign)
        }
    }

    fun removeSelectedFromLibrary() {
        val ids = selectedWorkIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            workDao.setInLibraryForIds(ids, inLibrary = false)
            selectedWorkIds.value = emptySet()
        }
    }

    fun toggleDownloadedOnly() {
        if (uiState.value.isOffline) {
            offlineOverrideShowAll.value = !offlineOverrideShowAll.value
        } else {
            manualDownloadedOnly.value = !manualDownloadedOnly.value
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    onOpenExtensions: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onOpenMigrationHub: () -> Unit = {},
    hiddenShelvesUnlocked: Boolean = false,
    onRequestUnlockHiddenShelves: () -> Unit = {},
    onRelockHiddenShelves: () -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    androidx.compose.runtime.LaunchedEffect(hiddenShelvesUnlocked) {
        viewModel.setHiddenShelvesUnlocked(hiddenShelvesUnlocked)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryUpdates by viewModel.libraryUpdates.collectAsStateWithLifecycle()
    val isCheckingUpdates by viewModel.isCheckingUpdates.collectAsStateWithLifecycle()
    val updateStatusMessage by viewModel.updateStatusMessage.collectAsStateWithLifecycle()
    val autoUpdateEnabled by viewModel.autoUpdateEnabled.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }
    var showStatusMenu by remember { mutableStateOf(false) }
    var showFiltersSheet by remember { mutableStateOf(false) }
    var showMetadataSheet by remember { mutableStateOf(false) }
    var showManageShelvesDialog by remember { mutableStateOf(false) }
    var showAssignShelfDialog by remember { mutableStateOf(false) }
    var showRemoveConfirmDialog by remember { mutableStateOf(false) }
    var showUpdatesSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = state.isSelectionMode) {
        viewModel.clearSelection()
    }

    Scaffold(
        topBar = {
            if (state.isSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = {
                        Text(
                            text = "${state.selectedWorkIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                        )
                    },
                    actions = {
                        IconButton(onClick = { viewModel.markSelectedRead(true) }) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = "Mark read")
                        }
                        IconButton(onClick = { viewModel.markSelectedRead(false) }) {
                            Icon(Icons.Rounded.RemoveDone, contentDescription = "Mark unread")
                        }
                        Box {
                            IconButton(onClick = { showStatusMenu = true }) {
                                Icon(Icons.Rounded.Category, contentDescription = "Set reading status")
                            }
                            DropdownMenu(expanded = showStatusMenu, onDismissRequest = { showStatusMenu = false }) {
                                ReadingStatus.entries.forEach { status ->
                                    DropdownMenuItem(
                                        text = { Text(status.label) },
                                        onClick = {
                                            viewModel.setSelectedReadingStatus(status)
                                            showStatusMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showAssignShelfDialog = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = "Assign shelf")
                        }
                        IconButton(onClick = { showRemoveConfirmDialog = true }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove from library")
                        }
                    },
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    title = { KomnibusPageTitleBadge(title = "Library", tag = "VAULT") },
                    actions = {
                        if (state.hasLockedShelves) {
                            IconButton(
                                onClick = {
                                    if (state.hiddenShelvesUnlocked) onRelockHiddenShelves() else onRequestUnlockHiddenShelves()
                                },
                            ) {
                                Icon(
                                    imageVector = if (state.hiddenShelvesUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = if (state.hiddenShelvesUnlocked) "Lock hidden shelves" else "Unlock hidden shelves",
                                    tint = if (state.hiddenShelvesUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        IconButton(onClick = { showMetadataSheet = true }) {
                            Icon(Icons.Rounded.Category, contentDescription = "Browse by metadata")
                        }
                        IconButton(onClick = { showFiltersSheet = true }) {
                            val activeCount = state.multiFilter.activeFacetCount
                            if (activeCount > 0) {
                                BadgedBox(badge = { Badge { Text("$activeCount") } }) {
                                    Icon(Icons.Rounded.FilterList, contentDescription = "Filter library")
                                }
                            } else {
                                Icon(Icons.Rounded.FilterList, contentDescription = "Filter library")
                            }
                        }
                        IconButton(onClick = { showUpdatesSheet = true }) {
                            Icon(
                                Icons.Rounded.NewReleases,
                                contentDescription = "Library updates",
                                tint = if (libraryUpdates.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort library")
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                listOf(
                                    LibrarySortOrder.TITLE_ASC to "Title (A–Z)",
                                    LibrarySortOrder.RECENTLY_READ to "Recently Read",
                                    LibrarySortOrder.UNREAD_DESC to "Most Unread",
                                    LibrarySortOrder.DATE_ADDED_DESC to "Date Added",
                                ).forEach { (order, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        leadingIcon = {
                                            if (state.sortOrder == order) {
                                                Icon(Icons.Rounded.Check, contentDescription = null)
                                            }
                                        },
                                        onClick = {
                                            viewModel.setSortOrder(order)
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showManageShelvesDialog = true }) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Manage shelves")
                        }
                        if (state.works.isNotEmpty()) {
                            IconButton(onClick = onOpenMigrationHub) {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = "Migrate library sources",
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            ComicPaperBackdrop(topHeightDp = 200f)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (state.isOffline) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                                text = if (state.offlineOverrideShowAll) {
                                    "Offline — showing all saved titles"
                                } else {
                                    "Offline — showing downloaded & local comics only"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::toggleDownloadedOnly) {
                                Text(
                                    text = if (state.offlineOverrideShowAll) "Downloaded" else "Show All",
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                // Format + Downloaded filter chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = state.isFilteringDownloadedOnly,
                            onClick = viewModel::toggleDownloadedOnly,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DownloadDone,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text("Downloaded", maxLines = 1, softWrap = false) },
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedFormat == null,
                            onClick = { viewModel.selectFormat(null) },
                            label = { Text("All") },
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedFormat == ComicFormat.WESTERN_COMIC,
                            onClick = { viewModel.selectFormat(ComicFormat.WESTERN_COMIC) },
                            label = { Text("Comics") },
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedFormat == ComicFormat.MANGA,
                            onClick = { viewModel.selectFormat(ComicFormat.MANGA) },
                            label = { Text("Manga") },
                        )
                    }
                    item {
                        FilterChip(
                            selected = state.selectedFormat == ComicFormat.WEBTOON,
                            onClick = { viewModel.selectFormat(ComicFormat.WEBTOON) },
                            label = { Text("Webtoons") },
                        )
                    }
                }

                // Custom Shelves row
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.customShelves.isNotEmpty()) {
                        item {
                            FilterChip(
                                selected = state.selectedShelf == null,
                                onClick = { viewModel.selectShelf(null) },
                                label = { Text("All Shelves", maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    items(
                        state.customShelves.filter { state.hiddenShelvesUnlocked || it !in state.lockedShelves },
                        key = { "shelf_$it" },
                    ) { shelf ->
                        FilterChip(
                            selected = state.selectedShelf == shelf,
                            onClick = {
                                viewModel.selectShelf(if (state.selectedShelf == shelf) null else shelf)
                            },
                            leadingIcon = if (shelf in state.lockedShelves) {
                                { Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            label = { Text(shelf, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { showManageShelvesDialog = true },
                            leadingIcon = {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Shelf", maxLines = 1, softWrap = false) },
                        )
                    }
                }

                if (state.multiFilter.activeFacetCount > 0) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.multiFilter.unreadOnly) {
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(unreadOnly = false) } },
                                    label = { Text("Unread ✕") },
                                )
                            }
                        }
                        if (state.multiFilter.downloadedOnly) {
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(downloadedOnly = false) } },
                                    label = { Text("Downloaded ✕") },
                                )
                            }
                        }
                        state.multiFilter.readingStatus?.let { st ->
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(readingStatus = null) } },
                                    label = { Text("${st.label} ✕") },
                                )
                            }
                        }
                        state.multiFilter.publisher?.let { pub ->
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(publisher = null) } },
                                    label = { Text("Pub: $pub ✕") },
                                )
                            }
                        }
                        state.multiFilter.creator?.let { cr ->
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(creator = null) } },
                                    label = { Text("Creator: $cr ✕") },
                                )
                            }
                        }
                        state.multiFilter.character?.let { ch ->
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(character = null) } },
                                    label = { Text("Char: $ch ✕") },
                                )
                            }
                        }
                        state.multiFilter.genre?.let { g ->
                            item {
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.updateMultiFilter { it.copy(genre = null) } },
                                    label = { Text("$g ✕") },
                                )
                            }
                        }
                        item {
                            TextButton(onClick = viewModel::resetMultiFilters) {
                                Text("Clear All")
                            }
                        }
                    }
                }

                if (state.works.isEmpty()) {
                    when {
                        state.selectedShelf != null -> {
                            KomnibusEmptyStateCard(
                                icon = Icons.AutoMirrored.Rounded.Label,
                                title = "Shelf \"${state.selectedShelf}\" is empty",
                                description = "Long-press any comic in your library to select it and assign it to this shelf.",
                                ctaLabel = "Show All Shelves",
                                onCtaClick = { viewModel.selectShelf(null) },
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                        state.isFilteringDownloadedOnly && state.totalLibraryCount > 0 -> {
                            KomnibusEmptyStateCard(
                                icon = Icons.Rounded.CloudOff,
                                title = if (state.isOffline) "No downloaded comics offline" else "No downloaded comics yet",
                                description = "Download issues for offline reading or add a local CBZ/CBR/PDF folder to read anytime without internet.",
                                ctaLabel = "Show All Titles",
                                onCtaClick = viewModel::toggleDownloadedOnly,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                        else -> {
                            KomnibusEmptyStateCard(
                                icon = Icons.Rounded.CollectionsBookmark,
                                title = "Your library is empty",
                                description = "Comics, manga, and webtoons you add from local storage, self-hosted servers, or extension repos will appear here.",
                                ctaLabel = "Configure Sources",
                                onCtaClick = onOpenExtensions,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                } else {
                    PullToRefreshBox(
                        isRefreshing = isCheckingUpdates,
                        onRefresh = viewModel::checkForUpdatesNow,
                        modifier = Modifier.weight(1f),
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 140.dp),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                        items(state.works, key = { it.id }) { work ->
                            val isSelected = work.id in state.selectedWorkIds
                            val unread = state.unreadByWorkId[work.id] ?: 0
                            ComicPosterCard(
                                title = work.title,
                                subtitle = listOfNotNull(work.publisher, work.startYear?.toString()).joinToString(" • ").ifBlank { null },
                                coverUrl = work.coverUrl,
                                badge = when (work.format) {
                                    ComicFormat.WESTERN_COMIC -> "Comic"
                                    ComicFormat.MANGA -> "Manga"
                                    ComicFormat.WEBTOON -> "Webtoon"
                                },
                                unreadCount = unread.takeIf { it > 0 },
                                isSelected = isSelected,
                                onLongClick = { viewModel.toggleSelection(work.id) },
                                onClick = {
                                    if (state.isSelectionMode) {
                                        viewModel.toggleSelection(work.id)
                                    } else {
                                        onOpenWorkDetail(work.sourceId, work.sourceKey)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    if (showUpdatesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showUpdatesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Library Updates", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    TextButton(enabled = !isCheckingUpdates, onClick = viewModel::checkForUpdatesNow) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isCheckingUpdates) "Checking…" else "Check Now")
                    }
                }
                if (!updateStatusMessage.isNullOrBlank()) {
                    Text(updateStatusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Check Every 12h (Wi-Fi)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text("Also auto-downloads armed Pull List rules.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoUpdateEnabled, onCheckedChange = viewModel::setAutoUpdateEnabled)
                    }
                }
                if (libraryUpdates.isEmpty()) {
                    Text(
                        text = "No new chapters found yet. Pull down on your Library or tap Check Now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = viewModel::clearUpdatesFeed) { Text("Clear Feed") }
                    }
                    libraryUpdates.take(15).forEach { item ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showUpdatesSheet = false
                                    onOpenWorkDetail(item.sourceId, item.workKey)
                                },
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.workTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = item.entryTitle + if (item.autoDownloaded) " • Auto-downloading" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManageShelvesDialog) {
        var newShelfName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManageShelvesDialog = false },
            title = { Text("Custom Shelves") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newShelfName,
                        onValueChange = { newShelfName = it },
                        label = { Text("New shelf name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = newShelfName.isNotBlank(),
                        onClick = {
                            viewModel.createShelf(newShelfName)
                            newShelfName = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Shelf")
                    }
                    val visibleManageShelves = state.customShelves.filter {
                        state.hiddenShelvesUnlocked || it !in state.lockedShelves
                    }
                    if (visibleManageShelves.isNotEmpty()) {
                        visibleManageShelves.forEach { shelf ->
                            val isLocked = shelf in state.lockedShelves
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (isLocked) "$shelf (Locked)" else shelf,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(onClick = { viewModel.setShelfLocked(shelf, !isLocked) }) {
                                    Icon(
                                        imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                        contentDescription = if (isLocked) "Unlock shelf $shelf" else "Lock and hide shelf $shelf",
                                        tint = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteShelf(shelf) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete $shelf")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageShelvesDialog = false }) {
                    Text("Done")
                }
            },
        )
    }

    if (showAssignShelfDialog) {
        val selectedIds = state.selectedWorkIds
        var quickShelfName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAssignShelfDialog = false },
            title = { Text("Assign ${selectedIds.size} title(s) to shelf") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val visibleAssignShelves = state.customShelves.filter {
                        state.hiddenShelvesUnlocked || it !in state.lockedShelves
                    }
                    if (visibleAssignShelves.isEmpty()) {
                        Text(
                            "Create a shelf below to organize your library.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        visibleAssignShelves.forEach { shelf ->
                            val allInShelf = selectedIds.all { state.workShelves[it]?.contains(shelf) == true }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.assignSelectedToShelf(shelf, assign = !allInShelf) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = allInShelf,
                                    onCheckedChange = { checked -> viewModel.assignSelectedToShelf(shelf, assign = checked) },
                                )
                                Text(shelf, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = quickShelfName,
                            onValueChange = { quickShelfName = it },
                            label = { Text("New shelf") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = quickShelfName.isNotBlank(),
                            onClick = {
                                val trimmed = quickShelfName.trim()
                                viewModel.createShelf(trimmed)
                                viewModel.assignSelectedToShelf(trimmed, assign = true)
                                quickShelfName = ""
                            },
                        ) {
                            Text("Add")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAssignShelfDialog = false
                        viewModel.clearSelection()
                    },
                ) {
                    Text("Done")
                }
            },
        )
    }

    if (showFiltersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFiltersSheet = false },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Filter Library", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    TextButton(onClick = viewModel::resetMultiFilters) { Text("Reset All") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = state.multiFilter.unreadOnly,
                        onClick = { viewModel.updateMultiFilter { it.copy(unreadOnly = !it.unreadOnly) } },
                        label = { Text("Unread Only") },
                    )
                    FilterChip(
                        selected = state.multiFilter.downloadedOnly,
                        onClick = { viewModel.updateMultiFilter { it.copy(downloadedOnly = !it.downloadedOnly) } },
                        label = { Text("Downloaded Only") },
                    )
                }
                Text("Reading Status", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = state.multiFilter.readingStatus == null,
                        onClick = { viewModel.updateMultiFilter { it.copy(readingStatus = null) } },
                        label = { Text("Any") },
                    )
                    ReadingStatus.entries.filter { it != ReadingStatus.NONE }.forEach { status ->
                        FilterChip(
                            selected = state.multiFilter.readingStatus == status,
                            onClick = {
                                viewModel.updateMultiFilter {
                                    it.copy(readingStatus = if (it.readingStatus == status) null else status)
                                }
                            },
                            label = { Text(status.label) },
                        )
                    }
                }
                if (state.metadataFacets.publishers.isNotEmpty()) {
                    Text("Publisher", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.metadataFacets.publishers.take(12).forEach { (pub, count) ->
                            FilterChip(
                                selected = state.multiFilter.publisher.equals(pub, ignoreCase = true),
                                onClick = {
                                    viewModel.updateMultiFilter {
                                        it.copy(publisher = if (it.publisher.equals(pub, ignoreCase = true)) null else pub)
                                    }
                                },
                                label = { Text("$pub ($count)") },
                            )
                        }
                    }
                }
                if (state.metadataFacets.genres.isNotEmpty()) {
                    Text("Genre", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.metadataFacets.genres.take(16).forEach { (genre, count) ->
                            FilterChip(
                                selected = state.multiFilter.genre.equals(genre, ignoreCase = true),
                                onClick = {
                                    viewModel.updateMultiFilter {
                                        it.copy(genre = if (it.genre.equals(genre, ignoreCase = true)) null else genre)
                                    }
                                },
                                label = { Text("$genre ($count)") },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMetadataSheet) {
        var metaTab by remember { mutableStateOf(0) }
        val tabs = listOf("Publishers", "Writers", "Artists", "Characters", "Genres")
        val itemsForTab = when (metaTab) {
            0 -> state.metadataFacets.publishers
            1 -> state.metadataFacets.writers
            2 -> state.metadataFacets.artists
            3 -> state.metadataFacets.characters
            else -> state.metadataFacets.genres
        }
        ModalBottomSheet(
            onDismissRequest = { showMetadataSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    "Browse by Metadata",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                androidx.compose.material3.ScrollableTabRow(selectedTabIndex = metaTab, edgePadding = 16.dp) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(selected = metaTab == idx, onClick = { metaTab = idx }, text = { Text(label) })
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (itemsForTab.isEmpty()) {
                        Text("No ${tabs[metaTab].lowercase()} metadata in your library yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsForTab.forEach { (value, count) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        viewModel.updateMultiFilter { f ->
                                            when (metaTab) {
                                                0 -> f.copy(publisher = value)
                                                1, 2 -> f.copy(creator = value)
                                                3 -> f.copy(character = value)
                                                else -> f.copy(genre = value)
                                            }
                                        }
                                        showMetadataSheet = false
                                    },
                                    label = { Text("$value ($count)") },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRemoveConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirmDialog = false },
            title = { Text("Remove ${state.selectedWorkIds.size} title(s)?") },
            text = { Text("These titles will be removed from your library. You can re-add them anytime from their source.") },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveConfirmDialog = false
                        viewModel.removeSelectedFromLibrary()
                    },
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirmDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
