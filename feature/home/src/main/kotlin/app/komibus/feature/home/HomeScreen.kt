package app.komibus.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.PullListDao
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.model.Entry
import app.komibus.core.model.PullReleaseItem
import app.komibus.core.model.ReadingGuide
import app.komibus.core.model.Work
import app.komibus.core.ui.components.KomibusEmptyStateCard
import app.komibus.core.ui.components.SectionHeader
import app.komibus.source.api.SourceRegistry
import app.komibus.source.api.WorkStub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContinueReadingItem(
    val entry: Entry,
    val sourceId: String,
    val workTitle: String,
)

data class HomeUiState(
    val continueReading: List<ContinueReadingItem> = emptyList(),
    val pullDrops: List<PullReleaseItem> = emptyList(),
    val pinnedGuides: List<ReadingGuide> = emptyList(),
    val discoveredWorks: List<WorkStub> = emptyList(),
    val activeSourceCount: Int = 0,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    entryDao: EntryDao,
    workDao: WorkDao,
    pullListDao: PullListDao,
    readingGuideDao: ReadingGuideDao,
    private val sourceRegistry: SourceRegistry,
) : ViewModel() {

    private val discoveredWorks = MutableStateFlow<List<WorkStub>>(emptyList())

    init {
        viewModelScope.launch {
            sourceRegistry.sources.collect { sources ->
                val aggregated = coroutineScope {
                    sources.take(5).map { src ->
                        async { runCatching { src.getPopular(1).items.take(8) }.getOrDefault(emptyList()) }
                    }.awaitAll().flatten()
                }
                discoveredWorks.value = aggregated.distinctBy { it.sourceId to it.sourceKey }
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        entryDao.observeContinueReading(),
        workDao.observeLibrary(),
        pullListDao.observeReleases(),
        readingGuideDao.observePinnedGuides(),
        combine(sourceRegistry.sources, discoveredWorks) { s, d -> s.size to d },
    ) { entries, libraryWorks, releases, guides, (sourceCount, discovered) ->
        val worksById: Map<String, Work> = libraryWorks.associate { it.id to it.toDomain() }
        val pullItems = releases.map { it.toDomain() }
            .sortedByDescending { it.matchedRuleId != null }
            .take(10)

        HomeUiState(
            continueReading = entries.mapNotNull { e ->
                val domainEntry = e.toDomain()
                val work = worksById[domainEntry.workId] ?: return@mapNotNull null
                ContinueReadingItem(
                    entry = domainEntry,
                    sourceId = work.sourceId,
                    workTitle = work.title,
                )
            },
            pullDrops = pullItems,
            pinnedGuides = guides.map { it.toDomain() },
            discoveredWorks = discovered,
            activeSourceCount = sourceCount,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenExtensions: () -> Unit,
    onOpenGuides: () -> Unit,
    onOpenPullList: () -> Unit = {},
    onOpenGuideDetail: (guideId: String) -> Unit = {},
    onOpenWorkDetail: (sourceId: String, workKey: String) -> Unit = { _, _ -> },
    onResumeEntry: (sourceId: String, workId: String, entryId: String, entryKey: String, title: String) -> Unit = { _, _, _, _, _ -> },
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = "Komibus",
                        fontWeight = FontWeight.ExtraBold,
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionHeader(title = "Continue Reading")
                if (state.continueReading.isEmpty()) {
                    KomibusEmptyStateCard(
                        icon = Icons.Rounded.AutoStories,
                        title = "Your reading desk is clear",
                        description = "Connect a local comic folder, Komga/Kavita server, or extension repository to start reading.",
                        ctaLabel = "Add Sources & Repos",
                        onCtaClick = onOpenExtensions,
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.continueReading, key = { it.entry.id }) { item ->
                            Card(
                                modifier = Modifier
                                    .width(260.dp)
                                    .clickable {
                                        onResumeEntry(
                                            item.sourceId,
                                            item.entry.workId,
                                            item.entry.id,
                                            item.entry.sourceKey,
                                            item.entry.title,
                                        )
                                    },
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = item.workTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = item.entry.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    LinearProgressIndicator(
                                        progress = { item.entry.progressFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.pullDrops.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "This Week on Your Pull List",
                        actionLabel = "Calendar",
                        onActionClick = onOpenPullList,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.pullDrops, key = { it.id }) { drop ->
                            Card(
                                modifier = Modifier
                                    .width(210.dp)
                                    .clickable { onOpenPullList() },
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = drop.releaseDateIso,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = drop.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Active Reading Guides",
                    actionLabel = "All Guides",
                    onActionClick = onOpenGuides,
                )
                if (state.pinnedGuides.isEmpty()) {
                    KomibusEmptyStateCard(
                        icon = Icons.Rounded.Explore,
                        title = "No pinned reading guides yet",
                        description = "Import community event reading orders and Komibus will resolve each issue across your local files and installed sources.",
                        ctaLabel = "Browse Guides",
                        onCtaClick = onOpenGuides,
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.pinnedGuides, key = { it.id }) { guide ->
                            Card(
                                modifier = Modifier
                                    .width(250.dp)
                                    .clickable { onOpenGuideDetail(guide.id) },
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = guide.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${guide.completedItems} / ${guide.totalItems} issues",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    LinearProgressIndicator(
                                        progress = { guide.progressFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Popular Across Your Sources (${state.activeSourceCount})",
                    actionLabel = "Manage",
                    onActionClick = onOpenExtensions,
                )
                if (state.discoveredWorks.isEmpty()) {
                    KomibusEmptyStateCard(
                        icon = Icons.Rounded.Extension,
                        title = "Clean-room by design",
                        description = "Komibus ships with zero bundled third-party sources. Add local folders, self-hosted OPDS/Komga/Kavita servers, Mihon repos, or QuickJS plugins anytime.",
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.discoveredWorks, key = { "${it.sourceId}::${it.sourceKey}" }) { stub ->
                            Card(
                                modifier = Modifier
                                    .width(170.dp)
                                    .clickable { onOpenWorkDetail(stub.sourceId, stub.sourceKey) },
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = stub.formatHint.name.replace('_', ' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    Text(
                                        text = stub.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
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
