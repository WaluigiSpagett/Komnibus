package app.komnibus.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.database.dao.ReadingGuideDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.Work
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.ComicPosterCard
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.SectionHeader
import app.komnibus.source.api.SourceRegistry
import app.komnibus.source.api.WorkStub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SourceSearchGroup(
    val sourceId: String,
    val sourceName: String,
    val items: List<WorkStub>,
)

data class GlobalSearchUiState(
    val query: String = "",
    val hasSearched: Boolean = false,
    val isSearching: Boolean = false,
    val libraryMatches: List<Work> = emptyList(),
    val guideMatches: List<ReadingGuide> = emptyList(),
    val sourceGroups: List<SourceSearchGroup> = emptyList(),
)

@HiltViewModel
class GlobalSearchViewModel @Inject constructor(
    private val workDao: WorkDao,
    private val readingGuideDao: ReadingGuideDao,
    private val preferencesRepository: app.komnibus.core.datastore.UserPreferencesRepository,
    private val sourceRegistry: SourceRegistry,
) : ViewModel() {

    private var hiddenShelvesUnlocked = false

    fun setHiddenShelvesUnlocked(unlocked: Boolean) {
        hiddenShelvesUnlocked = unlocked
    }

    private val _uiState = MutableStateFlow(GlobalSearchUiState())
    val uiState: StateFlow<GlobalSearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(query: String) {
        searchJob?.cancel()
        _uiState.update { it.copy(query = query, hasSearched = false, isSearching = false) }
        if (query.isBlank()) {
            _uiState.value = GlobalSearchUiState()
        }
    }

    fun executeSearch() {
        val needle = _uiState.value.query.trim()
        if (needle.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, hasSearched = true) }
            val lower = needle.lowercase()

            val prefs = preferencesRepository.preferences.first()
            val localWorks = workDao.observeLibrary().first()
                .map { it.toDomain() }
                .filter { w ->
                    val hidden = !hiddenShelvesUnlocked &&
                        prefs.lockedShelves.isNotEmpty() &&
                        (prefs.workShelves[w.id]?.any { it in prefs.lockedShelves } == true)
                    !hidden && (
                        w.title.lowercase().contains(lower) ||
                            w.publisher?.lowercase()?.contains(lower) == true ||
                            w.authors.any { a -> a.lowercase().contains(lower) } ||
                            w.artists.any { a -> a.lowercase().contains(lower) } ||
                            w.characters.any { c -> c.lowercase().contains(lower) } ||
                            w.genres.any { g -> g.lowercase().contains(lower) }
                        )
                }

            val guides = readingGuideDao.observeGuides().first()
                .map { it.toDomain() }
                .filter {
                    it.title.lowercase().contains(lower) ||
                        it.subtitle?.lowercase()?.contains(lower) == true ||
                        it.tags.any { t -> t.lowercase().contains(lower) }
                }

            _uiState.update { it.copy(libraryMatches = localWorks, guideMatches = guides) }

            val groups = coroutineScope {
                sourceRegistry.sources.value.map { src ->
                    async {
                        val items = try {
                            kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                                src.search(needle, page = 1).items
                                    .distinctBy { it.sourceId to it.sourceKey }
                                    .take(10)
                            }.orEmpty()
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            emptyList()
                        }
                        if (items.isNotEmpty()) SourceSearchGroup(src.id, src.name, items) else null
                    }
                }.awaitAll().filterNotNull()
            }

            _uiState.update {
                it.copy(
                    isSearching = false,
                    sourceGroups = groups,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(
    initialQuery: String = "",
    hiddenShelvesUnlocked: Boolean = false,
    onBack: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit,
    onOpenGuideDetail: (guideId: String) -> Unit,
    viewModel: GlobalSearchViewModel = hiltViewModel(),
) {
    androidx.compose.runtime.LaunchedEffect(hiddenShelvesUnlocked) {
        viewModel.setHiddenShelvesUnlocked(hiddenShelvesUnlocked)
    }
    var lastAppliedInitialQuery by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && initialQuery != lastAppliedInitialQuery) {
            lastAppliedInitialQuery = initialQuery
            viewModel.onQueryChanged(initialQuery)
            viewModel.executeSearch()
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChanged,
                        placeholder = {
                            Text(
                                text = "Search library, guides & all sources...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { viewModel.executeSearch() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChanged("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                    IconButton(onClick = viewModel::executeSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search")
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            ComicPaperBackdrop(topHeightDp = 180f)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
            if (state.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            val hasResults = state.libraryMatches.isNotEmpty() ||
                state.guideMatches.isNotEmpty() ||
                state.sourceGroups.isNotEmpty()

            if (!hasResults && !state.isSearching) {
                KomnibusEmptyStateCard(
                    icon = Icons.Rounded.Search,
                    title = if (!state.hasSearched) "Search across your entire archive" else "No matches found",
                    description = if (!state.hasSearched) {
                        "Find comics, manga, webtoons, creators, characters, or Reading Guides across your Library and all enabled sources at once."
                    } else {
                        "Try another series title, creator, or enable more sources."
                    },
                    modifier = Modifier.padding(top = 24.dp),
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.libraryMatches.isNotEmpty()) {
                        item {
                            SectionHeader(title = "In Your Library (${state.libraryMatches.size})")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(state.libraryMatches, key = { it.id }) { work ->
                                    ComicPosterCard(
                                        title = work.title,
                                        subtitle = work.publisher,
                                        coverUrl = work.coverUrl,
                                        badge = work.format.shortLabel(),
                                        onClick = { onOpenWorkDetail(work.sourceId, work.sourceKey) },
                                        modifier = Modifier.width(138.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (state.guideMatches.isNotEmpty()) {
                        item { SectionHeader(title = "Reading Guides (${state.guideMatches.size})") }
                        items(state.guideMatches, key = { it.id }) { guide ->
                            ListItem(
                                modifier = Modifier.clickable { onOpenGuideDetail(guide.id) },
                                leadingContent = { Icon(Icons.Rounded.Map, contentDescription = null) },
                                headlineContent = {
                                    Text(
                                        text = guide.title,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = guide.subtitle?.substringBefore("\n\n") ?: "${guide.totalItems} issues",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }

                    items(state.sourceGroups, key = { it.sourceId }) { group ->
                        SectionHeader(title = "${group.sourceName} (${group.items.size})")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(group.items, key = { "${it.sourceId}::${it.sourceKey}" }) { stub ->
                                ComicPosterCard(
                                    title = stub.title,
                                    subtitle = null,
                                    coverUrl = stub.coverUrl,
                                    badge = stub.formatHint.shortLabel(),
                                    onClick = { onOpenWorkDetail(stub.sourceId, stub.sourceKey) },
                                    modifier = Modifier.width(138.dp),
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

private fun ComicFormat.shortLabel(): String = when (this) {
    ComicFormat.WESTERN_COMIC -> "Comic"
    ComicFormat.MANGA -> "Manga"
    ComicFormat.WEBTOON -> "Webtoon"
}
