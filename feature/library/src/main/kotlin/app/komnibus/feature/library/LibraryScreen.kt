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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
    val sortOrder: LibrarySortOrder = LibrarySortOrder.TITLE_ASC,
    val customShelves: List<String> = emptyList(),
    val workShelves: Map<String, Set<String>> = emptyMap(),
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
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val sourceRegistry: SourceRegistry,
    connectivityObserver: NetworkConnectivityObserver,
) : ViewModel() {
    private val selectedFormat = MutableStateFlow<ComicFormat?>(null)
    private val selectedShelf = MutableStateFlow<String?>(null)
    private val selectedWorkIds = MutableStateFlow<Set<String>>(emptySet())
    private val manualDownloadedOnly = MutableStateFlow(false)
    private val offlineOverrideShowAll = MutableStateFlow(false)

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
        combine(selectedFormat, selectedShelf, selectedWorkIds) { f, sh, sel -> Triple(f, sh, sel) },
        worksFlow,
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
    ) { (format, shelf, selection), entities, statsRows, downloadedWorkIds, meta ->
        val prefs = meta[0] as UserPreferences
        val isOnline = meta[1] as Boolean
        val manualDl = meta[2] as Boolean
        val overrideAll = meta[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val localSourceIds = meta[4] as Set<String>

        val allWorks = entities.map { it.toDomain() }
        val statsByWork: Map<String, WorkReadingStatsRow> = statsRows.associateBy { it.workId }
        val unreadByWork = statsRows.associate { it.workId to it.unreadCount }

        val dlSet = downloadedWorkIds.toSet()
        val offlineReadyIds = allWorks
            .filter { w -> w.id in dlSet || w.sourceId in localSourceIds || w.sourceId.startsWith("local:") }
            .map { it.id }
            .toSet()

        val effectiveFilterOffline = (!isOnline && !overrideAll) || manualDl
        val activeShelf = shelf?.takeIf { it in prefs.customShelves }

        val filtered = allWorks.filter { w ->
            val passOffline = !effectiveFilterOffline || w.id in offlineReadyIds
            val passShelf = activeShelf == null || (prefs.workShelves[w.id]?.contains(activeShelf) == true)
            passOffline && passShelf
        }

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
            sortOrder = prefs.librarySortOrder,
            customShelves = prefs.customShelves,
            workShelves = prefs.workShelves,
            works = sorted,
            unreadByWorkId = unreadByWork,
            selectedWorkIds = selection.intersect(allWorks.map { it.id }.toSet()),
            isOffline = !isOnline,
            downloadedOnlyFilter = manualDl,
            offlineOverrideShowAll = overrideAll,
            totalLibraryCount = allWorks.size,
            offlineAvailableWorkIds = offlineReadyIds,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun selectFormat(format: ComicFormat?) {
        selectedFormat.value = format
    }

    fun selectShelf(shelf: String?) {
        selectedShelf.value = shelf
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenExtensions: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onOpenMigrationHub: () -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }
    var showManageShelvesDialog by remember { mutableStateOf(false) }
    var showAssignShelfDialog by remember { mutableStateOf(false) }
    var showRemoveConfirmDialog by remember { mutableStateOf(false) }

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
                    items(state.customShelves, key = { "shelf_$it" }) { shelf ->
                        FilterChip(
                            selected = state.selectedShelf == shelf,
                            onClick = {
                                viewModel.selectShelf(if (state.selectedShelf == shelf) null else shelf)
                            },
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
                    if (state.customShelves.isNotEmpty()) {
                        state.customShelves.forEach { shelf ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(shelf, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    if (state.customShelves.isEmpty()) {
                        Text(
                            "Create a shelf below to organize your library.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.customShelves.forEach { shelf ->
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
