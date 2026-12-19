package app.komibus.feature.library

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.model.Work
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.SectionHeader
import app.komibus.engine.resolver.MigrationCandidate
import app.komibus.engine.resolver.MigrationOptions
import app.komibus.engine.resolver.MigrationResult
import app.komibus.engine.resolver.SourceMigrationEngine
import app.komibus.source.api.ComicSource
import app.komibus.source.api.SourceRegistry
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// =============================================================================
// 1. Library Migration Hub (Grouped by Source — highlights missing sources!)
// =============================================================================

data class MigrationSourceGroup(
    val sourceId: String,
    val sourceName: String,
    val isInstalled: Boolean,
    val works: List<Work>,
)

data class LibraryMigrationHubUiState(
    val groups: List<MigrationSourceGroup> = emptyList(),
    val installedSourceCount: Int = 0,
    val selectedSourceId: String? = null,
) {
    val visibleWorks: List<Work>
        get() = if (selectedSourceId == null) {
            groups.flatMap { it.works }
        } else {
            groups.firstOrNull { it.sourceId == selectedSourceId }?.works.orEmpty()
        }
}

@HiltViewModel
class LibraryMigrationHubViewModel @Inject constructor(
    workDao: WorkDao,
    sourceRegistry: SourceRegistry,
) : ViewModel() {
    private val selectedSourceId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryMigrationHubUiState> = combine(
        workDao.observeLibrary(),
        sourceRegistry.sources,
        selectedSourceId,
    ) { workEntities, installedSources, selectedId ->
        val sourceMap = installedSources.associateBy { it.id }
        val works = workEntities.map { it.toDomain() }
        val groups = works.groupBy { it.sourceId }.map { (srcId, groupWorks) ->
            val installed = sourceMap[srcId]
            MigrationSourceGroup(
                sourceId = srcId,
                sourceName = installed?.name ?: "Missing Source ($srcId)",
                isInstalled = installed != null,
                works = groupWorks.sortedBy { it.title.lowercase() },
            )
        }.sortedWith(
            // Put missing/uninstalled sources (e.g. from .tachibk backups) first!
            compareBy<MigrationSourceGroup> { it.isInstalled }
                .thenByDescending { it.works.size }
                .thenBy { it.sourceName.lowercase() },
        )
        LibraryMigrationHubUiState(
            groups = groups,
            installedSourceCount = installedSources.size,
            selectedSourceId = selectedId,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryMigrationHubUiState())

    fun selectSource(sourceId: String?) {
        selectedSourceId.value = sourceId
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryMigrationHubScreen(
    onBack: () -> Unit,
    onMigrateWork: (workId: String) -> Unit,
    onOpenExtensions: () -> Unit,
    viewModel: LibraryMigrationHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Migrate Library Sources", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.groups.isEmpty()) {
            KomibusEmptyStateCard(
                icon = Icons.Rounded.SwapHoriz,
                title = "No library comics to migrate",
                description = "Add comics to your Library (or import a Tachiyomi/Mihon .tachibk backup) to transfer them between sources while keeping all read progress.",
                ctaLabel = "Configure Sources",
                onCtaClick = onOpenExtensions,
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(top = 16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Transfer any saved comic to another source",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "Read history, page bookmarks, reading modes, and Reading Guide links move automatically. ${state.installedSourceCount} active source(s) available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            val totalCount = state.groups.sumOf { it.works.size }
                            FilterChip(
                                selected = state.selectedSourceId == null,
                                onClick = { viewModel.selectSource(null) },
                                label = { Text("All ($totalCount)") },
                            )
                        }
                        items(state.groups, key = { it.sourceId }) { group ->
                            FilterChip(
                                selected = state.selectedSourceId == group.sourceId,
                                onClick = { viewModel.selectSource(group.sourceId) },
                                label = {
                                    Text(
                                        text = if (group.isInstalled) {
                                            "${group.sourceName} (${group.works.size})"
                                        } else {
                                            "Missing (${group.works.size})"
                                        },
                                    )
                                },
                            )
                        }
                    }
                }

                val visibleGroups = if (state.selectedSourceId == null) {
                    state.groups
                } else {
                    state.groups.filter { it.sourceId == state.selectedSourceId }
                }

                visibleGroups.forEach { group ->
                    item(key = "header_${group.sourceId}") {
                        SectionHeader(
                            title = if (group.isInstalled) {
                                "${group.sourceName} (${group.works.size})"
                            } else {
                                "Source Not Installed • ${group.sourceId} (${group.works.size})"
                            },
                        )
                    }
                    items(group.works, key = { it.id }) { work ->
                        ListItem(
                            modifier = Modifier.clickable { onMigrateWork(work.id) },
                            leadingContent = {
                                WorkThumb(coverUrl = work.coverUrl, title = work.title)
                            },
                            headlineContent = {
                                Text(
                                    text = work.title,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (!group.isInstalled) {
                                        Icon(
                                            Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    Text(
                                        text = if (group.isInstalled) {
                                            group.sourceName
                                        } else {
                                            "Needs migration • source unavailable"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (group.isInstalled) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                    )
                                }
                            },
                            trailingContent = {
                                FilledTonalButton(
                                    onClick = { onMigrateWork(work.id) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Migrate")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// 2. Single-Work Migration Flow (Search targets, pick options, transfer!)
// =============================================================================

data class MigrateSingleWorkUiState(
    val sourceWork: Work? = null,
    val currentSourceName: String = "",
    val readEntriesCount: Int = 0,
    val totalEntriesCount: Int = 0,
    val installedSources: List<ComicSource> = emptyList(),
    val selectedTargetSourceId: String? = null,
    val query: String = "",
    val isSearching: Boolean = false,
    val candidates: List<MigrationCandidate> = emptyList(),
    val isMigrating: Boolean = false,
    val error: String? = null,
    val completedResult: MigrationResult? = null,
)

@HiltViewModel
class MigrateSingleWorkViewModel @Inject constructor(
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val sourceRegistry: SourceRegistry,
    private val migrationEngine: SourceMigrationEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MigrateSingleWorkUiState())
    val uiState: StateFlow<MigrateSingleWorkUiState> = _uiState.asStateFlow()

    private var loadedWorkId: String? = null
    private var searchJob: Job? = null

    fun load(workId: String) {
        if (loadedWorkId == workId) return
        loadedWorkId = workId

        viewModelScope.launch {
            val work = workDao.observeWork(workId).firstOrNull()?.toDomain()
            if (work == null) {
                _uiState.update { it.copy(error = "Comic not found in database.") }
                return@launch
            }
            val entries = entryDao.observeEntriesForWork(workId).first()
            val sources = sourceRegistry.sources.value
            val currentSource = sources.firstOrNull { it.id == work.sourceId }
            val cleanQuery = work.title
                .replace(Regex("\\s*\\((?:19|20)\\d{2}(?:-\\d{0,4})?\\)\\s*$"), "")
                .trim()
                .ifEmpty { work.title }

            _uiState.update {
                it.copy(
                    sourceWork = work,
                    currentSourceName = currentSource?.name ?: "Missing Source (${work.sourceId})",
                    readEntriesCount = entries.count { e -> e.isRead },
                    totalEntriesCount = entries.size,
                    installedSources = sources,
                    query = cleanQuery,
                    error = null,
                )
            }
            searchTargets(customQuery = cleanQuery)
        }
    }

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
    }

    fun selectTargetSource(sourceId: String?) {
        _uiState.update { it.copy(selectedTargetSourceId = sourceId) }
        searchTargets()
    }

    fun searchTargets(customQuery: String? = null) {
        val work = _uiState.value.sourceWork ?: return
        val effectiveQuery = (customQuery ?: _uiState.value.query).trim()
        if (effectiveQuery.isEmpty()) return

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, error = null) }
            val targetIds = _uiState.value.selectedTargetSourceId?.let { setOf(it) }
            val results = runCatching {
                migrationEngine.searchCandidates(
                    sourceWork = work,
                    customQuery = effectiveQuery,
                    targetSourceIds = targetIds,
                )
            }.getOrElse { err ->
                _uiState.update { it.copy(isSearching = false, error = err.message ?: "Search failed") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    isSearching = false,
                    candidates = results,
                    installedSources = sourceRegistry.sources.value,
                )
            }
        }
    }

    fun confirmMigration(
        candidate: MigrationCandidate,
        options: MigrationOptions,
    ) {
        val work = _uiState.value.sourceWork ?: return
        if (_uiState.value.isMigrating) return

        viewModelScope.launch {
            _uiState.update { it.copy(isMigrating = true, error = null) }
            migrationEngine.migrateWork(
                sourceWorkId = work.id,
                target = candidate,
                options = options,
            ).onSuccess { result ->
                _uiState.update { it.copy(isMigrating = false, completedResult = result) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isMigrating = false,
                        error = err.message ?: "Migration failed",
                    )
                }
            }
        }
    }

    fun consumeCompletedResult() {
        _uiState.update { it.copy(completedResult = null) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MigrateSingleWorkScreen(
    workId: String,
    onBack: () -> Unit,
    onMigrated: (newSourceId: String, newWorkKey: String) -> Unit,
    onOpenExtensions: () -> Unit,
    viewModel: MigrateSingleWorkViewModel = hiltViewModel(),
) {
    LaunchedEffect(workId) { viewModel.load(workId) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingCandidate by remember { mutableStateOf<MigrationCandidate?>(null) }

    LaunchedEffect(state.completedResult) {
        val result = state.completedResult ?: return@LaunchedEffect
        viewModel.consumeCompletedResult()
        onMigrated(result.newSourceId, result.newWorkKey)
    }

    LaunchedEffect(state.error) {
        val err = state.error ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Migrate Source", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
            state.sourceWork?.let { work ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WorkThumb(coverUrl = work.coverUrl, title = work.title)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MIGRATING FROM",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = work.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${state.currentSourceName} • ${state.readEntriesCount}/${state.totalEntriesCount} read",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::updateQuery,
                    label = { Text("Search target sources") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.searchTargets() }),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { viewModel.searchTargets() },
                    enabled = !state.isSearching && state.query.isNotBlank(),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search")
                }
            }

            if (state.installedSources.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = state.selectedTargetSourceId == null,
                            onClick = { viewModel.selectTargetSource(null) },
                            label = { Text("All Sources (${state.installedSources.size})") },
                        )
                    }
                    items(state.installedSources, key = { it.id }) { source ->
                        FilterChip(
                            selected = state.selectedTargetSourceId == source.id,
                            onClick = { viewModel.selectTargetSource(source.id) },
                            label = { Text(source.name) },
                        )
                    }
                }
            }

            when {
                state.installedSources.isEmpty() -> {
                    KomibusEmptyStateCard(
                        icon = Icons.Rounded.SwapHoriz,
                        title = "No target sources installed",
                        description = "Install and trust at least one source extension (or add a local folder / Komga server) to migrate this comic.",
                        ctaLabel = "Open Sources",
                        onCtaClick = onOpenExtensions,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                state.isSearching || state.isMigrating -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = if (state.isMigrating) {
                                    "Transferring comic, chapters & read progress..."
                                } else {
                                    "Searching installed sources..."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                state.candidates.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "No matches found for \"${state.query}\"",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Try shortening the title (for example removing volume/year suffixes) or installing another extension in Sources.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        item {
                            SectionHeader(title = "Matching Targets (${state.candidates.size})")
                        }
                        items(state.candidates, key = { "${it.sourceId}::${it.workKey}" }) { candidate ->
                            ListItem(
                                modifier = Modifier.clickable { pendingCandidate = candidate },
                                leadingContent = {
                                    WorkThumb(coverUrl = candidate.coverUrl, title = candidate.title)
                                },
                                headlineContent = {
                                    Text(
                                        text = candidate.title,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = listOfNotNull(
                                            candidate.sourceName,
                                            candidate.sourceLanguage.uppercase().takeIf { it.isNotBlank() },
                                            candidate.startYear?.toString(),
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                },
                                trailingContent = {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = "${(candidate.similarity * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingCandidate?.let { candidate ->
        var copyProgress by remember(candidate) { mutableStateOf(true) }
        var copyReadingMode by remember(candidate) { mutableStateOf(true) }
        var rebindGuides by remember(candidate) { mutableStateOf(true) }
        var removeOld by remember(candidate) { mutableStateOf(true) }

        ModalBottomSheet(onDismissRequest = { pendingCandidate = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Migrate to ${candidate.sourceName}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                MigrationOptionRow(
                    label = "Transfer read history & page bookmarks",
                    checked = copyProgress,
                    onCheckedChange = { copyProgress = it },
                )
                MigrationOptionRow(
                    label = "Keep per-series reading mode override",
                    checked = copyReadingMode,
                    onCheckedChange = { copyReadingMode = it },
                )
                MigrationOptionRow(
                    label = "Update Reading Guide issue links",
                    checked = rebindGuides,
                    onCheckedChange = { rebindGuides = it },
                )
                MigrationOptionRow(
                    label = "Remove old source copy from library",
                    checked = removeOld,
                    onCheckedChange = { removeOld = it },
                )
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = {
                        pendingCandidate = null
                        viewModel.confirmMigration(
                            candidate = candidate,
                            options = MigrationOptions(
                                copyReadProgress = copyProgress,
                                copyReadingMode = copyReadingMode,
                                rebindReadingGuides = rebindGuides,
                                removeOldWork = removeOld,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Migrate Now")
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MigrationOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun WorkThumb(coverUrl: String?, title: String) {
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 64.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Rounded.AutoStories,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
