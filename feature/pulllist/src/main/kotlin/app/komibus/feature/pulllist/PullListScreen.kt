package app.komibus.feature.pulllist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Job
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.database.entity.toEntity
import app.komibus.core.model.PullReleaseItem
import app.komibus.core.model.PullRule
import app.komibus.core.model.PullRuleKind
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.SectionHeader
import app.komibus.engine.metadata.CommunityRepoSyncEngine
import app.komibus.engine.resolver.ResolvedIssueCandidate
import app.komibus.engine.resolver.SmartSourceResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

enum class PullListTab {
    RELEASES,
    RULES,
}

data class PullListUiState(
    val selectedTab: PullListTab = PullListTab.RELEASES,
    val onlyMatchedReleases: Boolean = false,
    val rules: List<PullRule> = emptyList(),
    val releases: List<PullReleaseItem> = emptyList(),
    val isSyncing: Boolean = false,
) {
    val visibleReleases: List<PullReleaseItem>
        get() = if (onlyMatchedReleases) releases.filter { it.matchedRuleId != null } else releases
}

data class ResolveSheetState(
    val release: PullReleaseItem? = null,
    val isResolving: Boolean = false,
    val candidates: List<ResolvedIssueCandidate> = emptyList(),
)

@HiltViewModel
class PullListViewModel @Inject constructor(
    private val pullListDao: PullListDao,
    private val syncEngine: CommunityRepoSyncEngine,
    private val resolver: SmartSourceResolver,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(PullListTab.RELEASES)
    private val onlyMatched = MutableStateFlow(false)
    private val isSyncing = MutableStateFlow(false)

    val uiState: StateFlow<PullListUiState> = combine(
        selectedTab,
        onlyMatched,
        pullListDao.observeRules(),
        pullListDao.observeReleases(),
        isSyncing,
    ) { tab, matchedOnly, rules, releases, syncing ->
        PullListUiState(
            selectedTab = tab,
            onlyMatchedReleases = matchedOnly,
            rules = rules.map { it.toDomain() },
            releases = releases.map { it.toDomain() },
            isSyncing = syncing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PullListUiState())

    private val _resolveState = MutableStateFlow(ResolveSheetState())
    val resolveState: StateFlow<ResolveSheetState> = _resolveState.asStateFlow()
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()
    private var resolveJob: Job? = null

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun selectTab(tab: PullListTab) {
        selectedTab.value = tab
    }

    fun toggleOnlyMatched() {
        onlyMatched.value = !onlyMatched.value
    }

    fun syncMetadataRepos() {
        viewModelScope.launch {
            isSyncing.value = true
            runCatching { syncEngine.syncMetadataRepos() }
                .onSuccess { count ->
                    _statusMessage.value = if (count > 0) "Synced $count weekly release(s)." else "No new releases found in subscribed metadata repos."
                }
                .onFailure { err ->
                    _statusMessage.value = "Calendar sync failed: ${err.message}"
                }
            isSyncing.value = false
        }
    }

    fun addRule(kind: PullRuleKind, target: String, autoDownload: Boolean) {
        val cleaned = target.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            pullListDao.upsertRule(
                PullRule(
                    id = UUID.randomUUID().toString(),
                    kind = kind,
                    targetKey = cleaned.lowercase(),
                    displayName = cleaned,
                    autoDownload = autoDownload,
                    createdAtEpochMs = System.currentTimeMillis(),
                ).toEntity(),
            )
            runCatching { syncEngine.rematchCachedReleases() }
            runCatching { syncEngine.syncMetadataRepos() }
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            pullListDao.deleteRule(ruleId)
            runCatching { syncEngine.rematchCachedReleases() }
        }
    }

    fun resolveRelease(release: PullReleaseItem) {
        resolveJob?.cancel()
        _resolveState.value = ResolveSheetState(release = release, isResolving = true)
        resolveJob = viewModelScope.launch {
            val matches = runCatching { resolver.resolve(release.canonical) }.getOrDefault(emptyList())
            _resolveState.value = ResolveSheetState(
                release = release,
                isResolving = false,
                candidates = matches,
            )
        }
    }

    fun dismissResolve() {
        _resolveState.value = ResolveSheetState()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullListScreen(
    onOpenExtensions: () -> Unit,
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    viewModel: PullListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resolveState by viewModel.resolveState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddRuleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Pull List", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = viewModel::syncMetadataRepos, enabled = !state.isSyncing) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Sync calendar repos")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddRuleDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Follow series, character, or creator")
            }
        },
    ) { innerPadding ->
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
                        selected = state.selectedTab == PullListTab.RELEASES,
                        onClick = { viewModel.selectTab(PullListTab.RELEASES) },
                        label = { Text("Calendar (${state.releases.size})") },
                    )
                }
                item {
                    FilterChip(
                        selected = state.selectedTab == PullListTab.RULES,
                        onClick = { viewModel.selectTab(PullListTab.RULES) },
                        label = { Text("Following (${state.rules.size})") },
                    )
                }
                if (state.selectedTab == PullListTab.RELEASES && state.releases.isNotEmpty()) {
                    item {
                        FilterChip(
                            selected = state.onlyMatchedReleases,
                            onClick = viewModel::toggleOnlyMatched,
                            label = { Text("My Pulls Only") },
                        )
                    }
                }
            }

            when (state.selectedTab) {
                PullListTab.RELEASES -> {
                    val items = state.visibleReleases
                    if (items.isEmpty()) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.CalendarMonth,
                            title = "Track upcoming comic & manga drops",
                            description = "Subscribe to a community metadata & weekly calendar repository, then tap + to follow series, characters, or creators.",
                            ctaLabel = "Add Metadata Repo",
                            onCtaClick = onOpenExtensions,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(items, key = { it.id }) { release ->
                                ListItem(
                                    modifier = Modifier.clickable { viewModel.resolveRelease(release) },
                                    headlineContent = {
                                        Text(release.title, fontWeight = FontWeight.SemiBold)
                                    },
                                    supportingContent = {
                                        Text(
                                            listOfNotNull(
                                                release.canonical.publisher,
                                                "Releases ${release.releaseDateIso}",
                                            ).joinToString(" • "),
                                        )
                                    },
                                    trailingContent = {
                                        if (release.matchedRuleId != null) {
                                            AssistChip(onClick = { viewModel.resolveRelease(release) }, label = { Text("Pulled") })
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                PullListTab.RULES -> {
                    if (state.rules.isEmpty()) {
                        KomibusEmptyStateCard(
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Not following anything yet",
                            description = "Follow a series (e.g., Daredevil), character (e.g., Spider-Man), creator (e.g., Jonathan Hickman), or publisher to build your weekly Pull List.",
                            ctaLabel = "Add Pull Rule",
                            onCtaClick = { showAddRuleDialog = true },
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 88.dp),
                        ) {
                            item { SectionHeader(title = "Followed Series, Characters & Creators") }
                            items(state.rules, key = { it.id }) { rule ->
                                ListItem(
                                    headlineContent = { Text(rule.displayName, fontWeight = FontWeight.SemiBold) },
                                    supportingContent = {
                                        Text(
                                            buildString {
                                                append(rule.kind.name)
                                                if (rule.autoDownload) append(" • Auto-Download")
                                            },
                                        )
                                    },
                                    trailingContent = {
                                        IconButton(onClick = { viewModel.deleteRule(rule.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Unfollow")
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

    if (resolveState.release != null) {
        ModalBottomSheet(onDismissRequest = viewModel::dismissResolve) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = resolveState.release?.title.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                when {
                    resolveState.isResolving -> {
                        CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                    }
                    resolveState.candidates.isEmpty() -> {
                        Text(
                            text = "No matching issue found across your enabled local or extension sources yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 24.dp),
                        )
                    }
                    else -> {
                        resolveState.candidates.forEach { candidate ->
                            ListItem(
                                modifier = Modifier.clickable {
                                    viewModel.dismissResolve()
                                    onOpenWorkDetail(candidate.sourceId, candidate.workKey)
                                },
                                headlineContent = { Text(candidate.entryTitle, fontWeight = FontWeight.SemiBold) },
                                supportingContent = {
                                    Text("${candidate.sourceName} • ${candidate.workTitle} (${(candidate.confidence * 100).toInt()}% match)")
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddRuleDialog) {
        AddPullRuleDialog(
            onDismiss = { showAddRuleDialog = false },
            onConfirm = { kind, target, autoDownload ->
                viewModel.addRule(kind, target, autoDownload)
                showAddRuleDialog = false
            },
        )
    }
}

@Composable
private fun AddPullRuleDialog(
    onDismiss: () -> Unit,
    onConfirm: (PullRuleKind, String, Boolean) -> Unit,
) {
    var selectedKind by remember { mutableStateOf(PullRuleKind.SERIES) }
    var target by remember { mutableStateOf("") }
    var autoDownload by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Pull List") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PullRuleKind.SERIES, PullRuleKind.CHARACTER).forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PullRuleKind.CREATOR, PullRuleKind.PUBLISHER).forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Name (e.g. Daredevil, Jonathan Hickman)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-download when available")
                    Switch(checked = autoDownload, onCheckedChange = { autoDownload = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = target.isNotBlank(),
                onClick = { onConfirm(selectedKind, target, autoDownload) },
            ) {
                Text("Follow")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
