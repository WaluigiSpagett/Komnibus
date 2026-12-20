package app.komibus.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.ComicFormatClassifier
import app.komibus.core.model.Work
import app.komibus.core.network.NetworkConnectivityObserver
import app.komibus.core.ui.components.ComicPaperBackdrop
import app.komibus.core.ui.components.ComicPosterCard
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.KomibusPageTitleBadge
import app.komibus.source.api.SourceCapability
import app.komibus.source.api.SourceRegistry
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
    val works: List<Work> = emptyList(),
    val isOffline: Boolean = false,
    val downloadedOnlyFilter: Boolean = false,
    val offlineOverrideShowAll: Boolean = false,
    val totalLibraryCount: Int = 0,
    val offlineAvailableWorkIds: Set<String> = emptySet(),
) {
    val isFilteringDownloadedOnly: Boolean
        get() = (isOffline && !offlineOverrideShowAll) || downloadedOnlyFilter
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val workDao: WorkDao,
    entryDao: EntryDao,
    private val sourceRegistry: SourceRegistry,
    connectivityObserver: NetworkConnectivityObserver,
) : ViewModel() {
    private val selectedFormat = MutableStateFlow<ComicFormat?>(null)
    private val manualDownloadedOnly = MutableStateFlow(false)
    private val offlineOverrideShowAll = MutableStateFlow(false)

    init {
        // Auto-repair previously misclassified default-MANGA entries (e.g. Western comics or Webtoons)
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
        selectedFormat,
        worksFlow,
        entryDao.observeDownloadedWorkIds(),
        combine(
            connectivityObserver.isOnline,
            manualDownloadedOnly,
            offlineOverrideShowAll,
            sourceRegistry.sources,
        ) { online, manualDl, overrideAll, sources ->
            val localIds = sources
                .filter { SourceCapability.OFFLINE_LOCAL in it.capabilities }
                .map { it.id }
                .toSet()
            listOf(online, manualDl, overrideAll, localIds)
        },
    ) { format, entities, downloadedWorkIds, meta ->
        val isOnline = meta[0] as Boolean
        val manualDl = meta[1] as Boolean
        val overrideAll = meta[2] as Boolean
        @Suppress("UNCHECKED_CAST")
        val localSourceIds = meta[3] as Set<String>

        val allWorks = entities.map { it.toDomain() }
        val dlSet = downloadedWorkIds.toSet()
        val offlineReadyIds = allWorks
            .filter { w -> w.id in dlSet || w.sourceId in localSourceIds || w.sourceId.startsWith("local:") }
            .map { it.id }
            .toSet()

        val effectiveFilterOffline = (!isOnline && !overrideAll) || manualDl
        val visibleWorks = if (effectiveFilterOffline) {
            allWorks.filter { it.id in offlineReadyIds }
        } else {
            allWorks
        }

        LibraryUiState(
            selectedFormat = format,
            works = visibleWorks,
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

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { KomibusPageTitleBadge(title = "Library", tag = "VAULT") },
                actions = {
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

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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

                if (state.works.isEmpty()) {
                    if (state.isFilteringDownloadedOnly && state.totalLibraryCount > 0) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.CloudOff,
                            title = if (state.isOffline) "No downloaded comics offline" else "No downloaded comics yet",
                            description = "Download issues for offline reading or add a local CBZ/CBR/PDF folder to read anytime without internet.",
                            ctaLabel = "Show All Titles",
                            onCtaClick = viewModel::toggleDownloadedOnly,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    } else {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.CollectionsBookmark,
                            title = "Your library is empty",
                            description = "Comics, manga, and webtoons you add from local storage, self-hosted servers, or extension repos will appear here.",
                            ctaLabel = "Configure Sources",
                            onCtaClick = onOpenExtensions,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 140.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(state.works, key = { it.id }) { work ->
                            ComicPosterCard(
                                title = work.title,
                                subtitle = listOfNotNull(work.publisher, work.startYear?.toString()).joinToString(" • ").ifBlank { null },
                                coverUrl = work.coverUrl,
                                badge = when (work.format) {
                                    ComicFormat.WESTERN_COMIC -> "Comic"
                                    ComicFormat.MANGA -> "Manga"
                                    ComicFormat.WEBTOON -> "Webtoon"
                                },
                                onClick = { onOpenWorkDetail(work.sourceId, work.sourceKey) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}
