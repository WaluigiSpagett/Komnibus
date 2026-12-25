package app.komnibus.feature.extensions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komnibus.core.model.ComicFormat
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.ComicPosterCard
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.SourceRegistry
import app.komnibus.source.api.WorkStub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SourceBrowseFeed {
    POPULAR,
    LATEST,
    SEARCH,
}

data class SourceBrowseUiState(
    val sourceName: String = "",
    val supportsLatest: Boolean = false,
    val supportsWebView: Boolean = false,
    val feed: SourceBrowseFeed = SourceBrowseFeed.POPULAR,
    val query: String = "",
    val items: List<WorkStub> = emptyList(),
    val currentPage: Int = 0,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SourceBrowseViewModel @Inject constructor(
    private val sourceRegistry: SourceRegistry,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourceBrowseUiState())
    val uiState: StateFlow<SourceBrowseUiState> = _uiState.asStateFlow()

    private var activeSource: ComicSource? = null
    private var loadJob: Job? = null

    fun bind(sourceId: String) {
        if (activeSource?.id == sourceId) return
        val source = sourceRegistry.getSourceById(sourceId)
        activeSource = source
        if (source == null) {
            _uiState.value = SourceBrowseUiState(error = "Source '$sourceId' is not installed.")
            return
        }
        _uiState.value = SourceBrowseUiState(
            sourceName = source.name,
            supportsLatest = SourceCapability.LATEST in source.capabilities,
            supportsWebView = SourceCapability.OFFLINE_LOCAL !in source.capabilities,
            feed = SourceBrowseFeed.POPULAR,
        )
        loadPage(page = 1, reset = true)
    }

    fun selectFeed(feed: SourceBrowseFeed) {
        if (_uiState.value.feed == feed && feed != SourceBrowseFeed.SEARCH) return
        _uiState.update { it.copy(feed = feed, error = null) }
        loadPage(page = 1, reset = true)
    }

    fun submitSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(query = "", feed = SourceBrowseFeed.POPULAR) }
            loadPage(page = 1, reset = true)
            return
        }
        _uiState.update { it.copy(query = cleaned, feed = SourceBrowseFeed.SEARCH, error = null) }
        loadPage(page = 1, reset = true)
    }

    fun loadNextPage() {
        val st = _uiState.value
        if (st.isLoading || !st.hasNextPage) return
        loadPage(page = st.currentPage + 1, reset = false)
    }

    fun retry() {
        val nextPage = if (_uiState.value.items.isEmpty()) 1 else _uiState.value.currentPage + 1
        loadPage(page = nextPage, reset = _uiState.value.items.isEmpty())
    }

    private fun loadPage(page: Int, reset: Boolean) {
        val source = activeSource ?: return
        loadJob?.cancel()
        val st = _uiState.value
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                items = if (reset) emptyList() else it.items,
            )
        }
        loadJob = viewModelScope.launch {
            runCatching {
                when (st.feed) {
                    SourceBrowseFeed.POPULAR -> source.getPopular(page)
                    SourceBrowseFeed.LATEST -> source.getLatest(page)
                    SourceBrowseFeed.SEARCH -> source.search(st.query, page = page)
                }
            }.onSuccess { result ->
                _uiState.update { current ->
                    val merged = if (reset) {
                        result.items
                    } else {
                        (current.items + result.items).distinctBy { it.sourceKey }
                    }
                    current.copy(
                        items = merged,
                        currentPage = page,
                        hasNextPage = result.hasNextPage,
                        isLoading = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = err.message ?: "Unable to load catalog page $page",
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceBrowseScreen(
    sourceId: String,
    onBack: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit,
    onOpenWebView: (url: String, title: String) -> Unit,
    viewModel: SourceBrowseViewModel = hiltViewModel(),
) {
    LaunchedEffect(sourceId) { viewModel.bind(sourceId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var searchExpanded by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var showWebUrlDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = searchExpanded) {
        searchInput = ""
        searchExpanded = false
        viewModel.submitSearch("")
    }

    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }

    LaunchedEffect(shouldLoadMore, state.hasNextPage, state.isLoading, state.error) {
        if (shouldLoadMore && state.hasNextPage && !state.isLoading && state.error == null) {
            viewModel.loadNextPage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searchExpanded) {
                        OutlinedTextField(
                            value = searchInput,
                            onValueChange = { searchInput = it },
                            placeholder = {
                                Text(
                                    text = "Search ${state.sourceName}...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch(searchInput) }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = state.sourceName.ifBlank { "Browse Source" },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (searchExpanded) {
                        IconButton(
                            onClick = {
                                searchInput = ""
                                searchExpanded = false
                                viewModel.submitSearch("")
                            },
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    } else {
                        IconButton(onClick = { searchExpanded = true }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search source")
                        }
                        if (state.supportsWebView) {
                            IconButton(onClick = { showWebUrlDialog = true }) {
                                Icon(Icons.Rounded.Language, contentDescription = "Open WebView session")
                            }
                        }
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
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.feed == SourceBrowseFeed.POPULAR,
                        onClick = { viewModel.selectFeed(SourceBrowseFeed.POPULAR) },
                        label = { Text("Popular", maxLines = 1, softWrap = false) },
                    )
                }
                if (state.supportsLatest) {
                    item {
                        FilterChip(
                            selected = state.feed == SourceBrowseFeed.LATEST,
                            onClick = { viewModel.selectFeed(SourceBrowseFeed.LATEST) },
                            label = { Text("Latest", maxLines = 1, softWrap = false) },
                        )
                    }
                }
                if (state.feed == SourceBrowseFeed.SEARCH) {
                    item {
                        FilterChip(
                            selected = true,
                            onClick = {
                                searchInput = ""
                                searchExpanded = false
                                viewModel.submitSearch("")
                            },
                            label = {
                                Text(
                                    text = "Query: ${state.query} ×",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            when {
                state.isLoading && state.items.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.error != null && state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = state.error.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                        )
                        Button(onClick = viewModel::retry, modifier = Modifier.padding(top = 12.dp)) {
                            Text("Retry")
                        }
                    }
                }
                state.items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No titles found in this catalog.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 136.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(state.items, key = { it.sourceKey }) { stub ->
                            ComicPosterCard(
                                title = stub.title,
                                subtitle = null,
                                coverUrl = stub.coverUrl,
                                badge = when (stub.formatHint) {
                                    ComicFormat.WESTERN_COMIC -> "Comic"
                                    ComicFormat.MANGA -> "Manga"
                                    ComicFormat.WEBTOON -> "Webtoon"
                                },
                                onClick = { onOpenWorkDetail(stub.sourceId, stub.sourceKey) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (state.isLoading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator()
                                }
                            }
                        } else if (state.error != null) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = state.error.orEmpty(),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Button(onClick = viewModel::retry) {
                                        Text("Retry Page")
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

    if (showWebUrlDialog) {
        var targetUrl by remember { mutableStateOf("https://") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showWebUrlDialog = false },
            title = { Text("Open In-App WebView") },
            text = {
                OutlinedTextField(
                    value = targetUrl,
                    onValueChange = { targetUrl = it },
                    label = { Text("Site URL to sign in or sync cookies") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                val trimmed = targetUrl.trim()
                val validUrl = (trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
                    android.net.Uri.parse(trimmed).host?.isNotBlank() == true
                androidx.compose.material3.TextButton(
                    enabled = validUrl,
                    onClick = {
                        showWebUrlDialog = false
                        onOpenWebView(trimmed, state.sourceName.ifBlank { "WebView Session" })
                    },
                ) {
                    Text("Open")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showWebUrlDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
