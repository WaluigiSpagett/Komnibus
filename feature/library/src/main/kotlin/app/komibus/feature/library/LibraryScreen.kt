package app.komibus.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.Work
import app.komibus.core.ui.components.ComicPosterCard
import app.komibus.core.ui.components.KomibusEmptyStateCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class LibraryUiState(
    val selectedFormat: ComicFormat? = null,
    val works: List<Work> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val workDao: WorkDao,
) : ViewModel() {
    private val selectedFormat = MutableStateFlow<ComicFormat?>(null)

    private val worksFlow = selectedFormat.flatMapLatest { format ->
        if (format == null) workDao.observeLibrary() else workDao.observeLibraryByFormat(format)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        selectedFormat,
        worksFlow,
    ) { format, entities ->
        LibraryUiState(
            selectedFormat = format,
            works = entities.map { it.toDomain() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun selectFormat(format: ComicFormat?) {
        selectedFormat.value = format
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
                title = { Text("Library", fontWeight = FontWeight.Bold) },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                KomibusEmptyStateCard(
                    icon = Icons.Rounded.CollectionsBookmark,
                    title = "Your library is empty",
                    description = "Comics, manga, and webtoons you add from local storage, self-hosted servers, or extension repos will appear here.",
                    ctaLabel = "Configure Sources",
                    onCtaClick = onOpenExtensions,
                    modifier = Modifier.padding(top = 16.dp),
                )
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
