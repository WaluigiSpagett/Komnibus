package app.komnibus.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.komnibus.core.database.dao.EntryDao
import app.komnibus.core.database.dao.WorkDao
import app.komnibus.core.database.entity.toDomain
import app.komnibus.core.model.Work
import app.komnibus.core.ui.components.ComicPaperBackdrop
import app.komnibus.core.ui.components.HalftoneDotBackdrop
import app.komnibus.core.ui.components.HalftoneFadeDirection
import app.komnibus.core.ui.components.KomnibusEmptyStateCard
import app.komnibus.core.ui.components.SectionHeader
import app.komnibus.engine.resolver.BatchMigrationProgress
import app.komnibus.engine.resolver.BatchMigrationSummary
import app.komnibus.engine.resolver.MigrationCandidate
import app.komnibus.engine.resolver.MigrationOptions
import app.komnibus.engine.resolver.MigrationResult
import app.komnibus.engine.resolver.SourceMigrationEngine
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.SourceRegistry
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
// 1. Library Migration Hub (Single + Batch Multi-Select Migration!)
// =============================================================================

data class MigrationSourceGroup(
    val sourceId: String,
    val sourceName: String,
    val isInstalled: Boolean,
    val works: List<Work>,
)

data class LibraryMigrationHubUiState(
    val groups: List<MigrationSourceGroup> = emptyList(),
    val installedSources: List<ComicSource> = emptyList(),
    val selectedSourceId: String? = null,
    val selectedWorkIds: Set<String> = emptySet(),
    val isBatchRunning: Boolean = false,
    val batchProgress: BatchMigrationProgress? = null,
    val batchSummary: BatchMigrationSummary? = null,
) {
    val installedSourceCount: Int get() = installedSources.size
    val isSelectionMode: Boolean get() = selectedWorkIds.isNotEmpty()
    val visibleGroups: List<MigrationSourceGroup>
        get() = if (selectedSourceId == null) groups else groups.filter { it.sourceId == selectedSourceId }
    val visibleWorks: List<Work>
        get() = visibleGroups.flatMap { it.works }
}

@HiltViewModel
class LibraryMigrationHubViewModel @Inject constructor(
    workDao: WorkDao,
    sourceRegistry: SourceRegistry,
    private val migrationEngine: SourceMigrationEngine,
) : ViewModel() {
    private val selectedSourceId = MutableStateFlow<String?>(null)
    private val selectedWorkIds = MutableStateFlow<Set<String>>(emptySet())
    private val isBatchRunning = MutableStateFlow(false)
    private val batchProgress = MutableStateFlow<BatchMigrationProgress?>(null)
    private val batchSummary = MutableStateFlow<BatchMigrationSummary?>(null)

    private val batchMetaFlow = combine(
        selectedWorkIds,
        isBatchRunning,
        batchProgress,
        batchSummary,
    ) { sel, running, progress, summary ->
        BatchStateHolder(sel, running, progress, summary)
    }

    private data class BatchStateHolder(
        val selectedIds: Set<String>,
        val isRunning: Boolean,
        val progress: BatchMigrationProgress?,
        val summary: BatchMigrationSummary?,
    )

    val uiState: StateFlow<LibraryMigrationHubUiState> = combine(
        workDao.observeLibrary(),
        sourceRegistry.sources,
        selectedSourceId,
        batchMetaFlow,
    ) { workEntities, installedSources, selectedId, batch ->
        val sourceMap = installedSources.associateBy { it.id }
        val works = workEntities.map { it.toDomain() }
        val validIds = works.map { it.id }.toSet()
        val groups = works.groupBy { it.sourceId }.map { (srcId, groupWorks) ->
            val installed = sourceMap[srcId]
            MigrationSourceGroup(
                sourceId = srcId,
                sourceName = installed?.name ?: "Missing Source ($srcId)",
                isInstalled = installed != null,
                works = groupWorks.sortedBy { it.title.lowercase() },
            )
        }.sortedWith(
            compareBy<MigrationSourceGroup> { it.isInstalled }
                .thenByDescending { it.works.size }
                .thenBy { it.sourceName.lowercase() },
        )
        LibraryMigrationHubUiState(
            groups = groups,
            installedSources = installedSources,
            selectedSourceId = selectedId,
            selectedWorkIds = batch.selectedIds.intersect(validIds),
            isBatchRunning = batch.isRunning,
            batchProgress = batch.progress,
            batchSummary = batch.summary,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryMigrationHubUiState())

    fun selectSource(sourceId: String?) {
        selectedSourceId.value = sourceId
    }

    fun toggleSelectWork(workId: String) {
        selectedWorkIds.update { current ->
            if (workId in current) current - workId else current + workId
        }
    }

    fun selectAllVisible() {
        val visible = uiState.value.visibleWorks.map { it.id }.toSet()
        selectedWorkIds.value = visible
    }

    fun selectAllMissingSources() {
        val missing = uiState.value.groups.filter { !it.isInstalled }.flatMap { it.works }.map { it.id }.toSet()
        if (missing.isNotEmpty()) {
            selectedWorkIds.value = missing
        }
    }

    fun clearSelection() {
        selectedWorkIds.value = emptySet()
    }

    fun dismissBatchSummary() {
        batchSummary.value = null
    }

    fun runBatchMigration(
        targetSourceIds: Set<String>,
        options: MigrationOptions,
    ) {
        val ids = uiState.value.selectedWorkIds.toList()
        if (ids.isEmpty() || isBatchRunning.value) return
        viewModelScope.launch {
            isBatchRunning.value = true
            batchSummary.value = null
            batchProgress.value = BatchMigrationProgress(0, ids.size, "Starting...", 0, 0)
            val summary = migrationEngine.batchMigrateWorks(
                workIds = ids,
                targetSourceIds = targetSourceIds,
                options = options,
                onProgress = { prog -> batchProgress.value = prog },
            )
            isBatchRunning.value = false
            batchProgress.value = null
            selectedWorkIds.value = emptySet()
            batchSummary.value = summary
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryMigrationHubScreen(
    onBack: () -> Unit,
    onMigrateWork: (workId: String) -> Unit,
    onOpenExtensions: () -> Unit,
    viewModel: LibraryMigrationHubViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showBatchConfigSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = state.isSelectionMode && !state.isBatchRunning) {
        viewModel.clearSelection()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (state.isSelectionMode) {
                            "${state.selectedWorkIds.size} Selected"
                        } else {
                            "Migrate Library Sources"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.isSelectionMode) viewModel.clearSelection() else onBack()
                        },
                    ) {
                        Icon(
                            imageVector = if (state.isSelectionMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (state.isSelectionMode) "Clear selection" else "Back",
                        )
                    }
                },
                actions = {
                    if (state.groups.isNotEmpty() && !state.isBatchRunning) {
                        if (state.isSelectionMode) {
                            TextButton(onClick = viewModel::selectAllVisible) {
                                Text("Select All")
                            }
                        } else {
                            IconButton(onClick = viewModel::selectAllVisible) {
                                Icon(Icons.Rounded.Checklist, contentDescription = "Batch select comics")
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (state.isSelectionMode && !state.isBatchRunning) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = viewModel::clearSelection) {
                            Text("Clear", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = { showBatchConfigSheet = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Batch Migrate (${state.selectedWorkIds.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            ComicPaperBackdrop(topHeightDp = 180f)
            if (state.groups.isEmpty()) {
                KomnibusEmptyStateCard(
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
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                if (state.isBatchRunning && state.batchProgress != null) {
                    val prog = state.batchProgress!!
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Batch Migrating (${prog.completedCount} / ${prog.totalCount})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "Matching: ${prog.currentTitle}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                LinearProgressIndicator(
                                    progress = {
                                        if (prog.totalCount > 0) prog.completedCount.toFloat() / prog.totalCount else 0f
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                state.batchSummary?.let { summary ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Batch Migration Complete",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    TextButton(onClick = viewModel::dismissBatchSummary) {
                                        Text("Dismiss")
                                    }
                                }
                                Text(
                                    text = "${summary.succeededCount} migrated • ${summary.skippedCount} skipped • ${summary.totalReadTransferred} read chapters carried over.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                val skipped = summary.outcomes.filter { !it.succeeded }
                                if (skipped.isNotEmpty()) {
                                    Text(
                                        text = "Needs manual match: ${skipped.take(4).joinToString(", ") { it.title }}${if (skipped.size > 4) "…" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Transfer one comic or batch-migrate your entire library",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Check multiple comics (or tap Select All) to migrate many at once, or tap Migrate on any single comic for manual search. ${state.installedSourceCount} active source(s) available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = viewModel::selectAllVisible,
                                    enabled = !state.isBatchRunning,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Select All (${state.visibleWorks.size})", maxLines = 1, softWrap = false)
                                }
                                val missingCount = state.groups.filter { !it.isInstalled }.sumOf { it.works.size }
                                if (missingCount > 0) {
                                    OutlinedButton(
                                        onClick = viewModel::selectAllMissingSources,
                                        enabled = !state.isBatchRunning,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text("Select Missing ($missingCount)", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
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

                state.visibleGroups.forEach { group ->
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
                        val isChecked = work.id in state.selectedWorkIds
                        ListItem(
                            modifier = Modifier.clickable {
                                if (state.isSelectionMode) {
                                    viewModel.toggleSelectWork(work.id)
                                } else {
                                    onMigrateWork(work.id)
                                }
                            },
                            leadingContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { viewModel.toggleSelectWork(work.id) },
                                        enabled = !state.isBatchRunning,
                                    )
                                    WorkThumb(coverUrl = work.coverUrl, title = work.title)
                                }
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
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (group.isInstalled) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                    )
                                }
                            },
                            trailingContent = {
                                if (!state.isSelectionMode) {
                                    FilledTonalButton(
                                        onClick = { onMigrateWork(work.id) },
                                        enabled = !state.isBatchRunning,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.SwapHoriz,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Migrate", maxLines = 1, softWrap = false)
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

    if (showBatchConfigSheet) {
        val preferredSources = remember(state.installedSources) {
            state.installedSources.filter {
                it.language.equals("en", ignoreCase = true) || it.language.equals("all", ignoreCase = true)
            }.ifEmpty { state.installedSources }.take(24)
        }
        var selectedTargetId by remember { mutableStateOf<String?>(null) }
        var copyProgress by remember { mutableStateOf(true) }
        var copyReadingMode by remember { mutableStateOf(true) }
        var rebindGuides by remember { mutableStateOf(true) }
        var removeOld by remember { mutableStateOf(true) }

        ModalBottomSheet(onDismissRequest = { showBatchConfigSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Batch Migrate ${state.selectedWorkIds.size} Comics",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Choose a target source (or auto-match across all active English/All sources):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedTargetId == null,
                            onClick = { selectedTargetId = null },
                            label = { Text("Auto-Match Best Source") },
                        )
                    }
                    items(preferredSources, key = { it.id }) { src ->
                        FilterChip(
                            selected = selectedTargetId == src.id,
                            onClick = { selectedTargetId = src.id },
                            label = { Text(src.name) },
                        )
                    }
                }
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
                    label = "Remove old source copies after transfer",
                    checked = removeOld,
                    onCheckedChange = { removeOld = it },
                )
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = {
                        showBatchConfigSheet = false
                        viewModel.runBatchMigration(
                            targetSourceIds = selectedTargetId?.let { setOf(it) } ?: emptySet(),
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
                    Text("Start Batch Migration (${state.selectedWorkIds.size})")
                }
                Spacer(modifier = Modifier.height(16.dp))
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
                title = {
                    Text(
                        text = "Migrate Source",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
                state.sourceWork?.let { work ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            HalftoneDotBackdrop(
                                modifier = Modifier.matchParentSize(),
                                dotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                spacingDp = 10f,
                                fadeDirection = HalftoneFadeDirection.CORNER_RADIAL,
                                maxDotRadiusDp = 1.6f,
                            )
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
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${state.currentSourceName} • ${state.readEntriesCount}/${state.totalEntriesCount} read",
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
                    KomnibusEmptyStateCard(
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
                    .verticalScroll(rememberScrollState())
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
