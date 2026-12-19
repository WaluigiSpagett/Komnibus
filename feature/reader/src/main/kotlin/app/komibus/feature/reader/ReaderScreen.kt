package app.komibus.feature.reader

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.komibus.core.database.dao.EntryDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.datastore.UserPreferencesRepository
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.Entry
import app.komibus.core.model.PanelBox
import app.komibus.core.model.ReadingMode
import app.komibus.engine.downloader.KomibusDownloadManager
import app.komibus.engine.reader.DecodedPage
import app.komibus.engine.reader.PageBitmapPipeline
import app.komibus.engine.reader.PageDimensions
import app.komibus.engine.reader.PageSpreadPlanner
import app.komibus.engine.reader.ReaderSpread
import app.komibus.engine.reader.pageCurlEffect
import app.komibus.engine.smartpanel.HybridSmartPanelEngine
import app.komibus.source.api.ComicSource
import app.komibus.source.api.EntryStub
import app.komibus.source.api.FilterList
import app.komibus.source.api.ImageStream
import app.komibus.source.api.PageSource
import app.komibus.source.api.PagedResult
import app.komibus.source.api.SourceCapability
import app.komibus.source.api.SourceRegistry
import app.komibus.source.api.WorkDetails
import app.komibus.source.api.WorkStub
import app.komibus.source.local.CbzArchiveReader
import java.io.File
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

data class ReaderUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val sourceId: String = "",
    val workId: String = "",
    val title: String = "",
    val pages: List<PageSource> = emptyList(),
    val currentPageIndex: Int = 0,
    val currentPanelIndex: Int = 0,
    val activePagePanelCount: Int = 0,
    val readingMode: ReadingMode = ReadingMode.SINGLE_PAGE_LTR,
    val pageCurlEnabled: Boolean = true,
    val autoDetectSpreads: Boolean = true,
    val keepScreenOn: Boolean = true,
    val volumeKeyNavigation: Boolean = false,
    val previousEntry: Entry? = null,
    val nextEntry: Entry? = null,
    val dimensionsByPage: Map<Int, PageDimensions> = emptyMap(),
) {
    val spreads: List<ReaderSpread>
        get() = PageSpreadPlanner.plan(
            pageCount = pages.size,
            mode = readingMode,
            dimensionsByPage = dimensionsByPage,
            autoDetectSpreads = autoDetectSpreads,
            soloCoverPage = true,
        )
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val sourceRegistry: SourceRegistry,
    private val workDao: WorkDao,
    private val entryDao: EntryDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val downloadManager: KomibusDownloadManager,
    private val smartPanelEngine: HybridSmartPanelEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    var pipeline: PageBitmapPipeline? = null
        private set

    private var activeEntryId: String? = null

    fun open(
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
    ) {
        if (activeEntryId == entryId && pipeline != null) return
        activeEntryId = entryId
        pipeline?.clear()
        pipeline = null

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, sourceId = sourceId, workId = workId, title = title) }
            val offlineArchive = downloadManager.getOfflineArchive(workId, entryId)
            val source: ComicSource? = if (offlineArchive != null) {
                OfflineCbzSource(offlineArchive)
            } else {
                sourceRegistry.getSourceById(sourceId)
            }
            if (source == null) {
                _uiState.update { it.copy(isLoading = false, error = "Source '$sourceId' unavailable.") }
                return@launch
            }

            runCatching {
                val prefs = preferencesRepository.preferences.first()
                val work = workDao.observeWork(workId).firstOrNull()
                val siblings = entryDao.observeEntriesForWork(workId).first().map { it.toDomain() }
                val siblingIdx = siblings.indexOfFirst { it.id == entryId }
                val prevEntry = if (siblingIdx > 0) siblings[siblingIdx - 1] else null
                val nextEntry = if (siblingIdx >= 0 && siblingIdx + 1 < siblings.size) siblings[siblingIdx + 1] else null

                val savedEntry = entryDao.getById(entryId)
                val mode = work?.readingModeOverride ?: prefs.defaultWesternReadingMode
                val pageList = source.getPageList(entryKey)
                val resumePage = (savedEntry?.lastPageRead ?: 0).coerceIn(0, (pageList.size - 1).coerceAtLeast(0))
                val newPipeline = PageBitmapPipeline(
                    source = source,
                    pages = pageList,
                    scope = viewModelScope,
                )
                pipeline = newPipeline
                newPipeline.prefetchAround(resumePage, radius = 2, sliceForWebtoon = mode.isVertical)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        pages = pageList,
                        currentPageIndex = resumePage,
                        readingMode = mode,
                        pageCurlEnabled = prefs.pageCurlEnabled,
                        autoDetectSpreads = prefs.autoDetectSpreads,
                        keepScreenOn = prefs.keepScreenOn,
                        volumeKeyNavigation = prefs.volumeKeyNavigation,
                        previousEntry = prevEntry,
                        nextEntry = nextEntry,
                    )
                }
                if (pageList.isNotEmpty()) {
                    entryDao.updateProgress(
                        entryId = entryId,
                        page = resumePage,
                        totalPages = pageList.size,
                        panelIndex = 0,
                        isRead = resumePage >= pageList.size - 1,
                        timestampMs = System.currentTimeMillis(),
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Unable to open issue.") }
            }
        }
    }

    suspend fun loadDecodedPage(pageIndex: Int): DecodedPage? {
        val pipe = pipeline ?: return null
        val isVertical = _uiState.value.readingMode.isVertical
        val decoded = pipe.loadPage(pageIndex, sliceForWebtoon = isVertical)
        if (decoded != null) {
            _uiState.update { state ->
                if (state.dimensionsByPage[pageIndex] == decoded.dimensions) {
                    state
                } else {
                    state.copy(dimensionsByPage = state.dimensionsByPage + (pageIndex to decoded.dimensions))
                }
            }
        }
        return decoded
    }

    suspend fun loadPanelsForPage(pageIndex: Int, decoded: DecodedPage, isRtl: Boolean): List<PanelBox> {
        val entryId = activeEntryId ?: return emptyList()
        val bmp = decoded.slices.firstOrNull() ?: return emptyList()
        return smartPanelEngine.detectPanels(entryId, pageIndex, bmp, isRtl)
    }

    fun onPanelStateUpdated(panelIndex: Int, totalPanels: Int) {
        _uiState.update { it.copy(currentPanelIndex = panelIndex, activePagePanelCount = totalPanels) }
        val entryId = activeEntryId ?: return
        val page = _uiState.value.currentPageIndex
        val totalPages = _uiState.value.pages.size
        if (totalPages <= 0) return
        viewModelScope.launch {
            entryDao.updateProgress(
                entryId = entryId,
                page = page,
                totalPages = totalPages,
                panelIndex = panelIndex,
                isRead = page >= totalPages - 1 && panelIndex >= (totalPanels - 1).coerceAtLeast(0),
                timestampMs = System.currentTimeMillis(),
            )
        }
    }

    fun onPageSelected(pageIndex: Int) {
        val total = _uiState.value.pages.size
        if (total <= 0) return
        val clamped = pageIndex.coerceIn(0, total - 1)
        _uiState.update { it.copy(currentPageIndex = clamped, currentPanelIndex = 0) }
        pipeline?.prefetchAround(clamped, radius = 2, sliceForWebtoon = _uiState.value.readingMode.isVertical)

        val entryId = activeEntryId ?: return
        viewModelScope.launch {
            entryDao.updateProgress(
                entryId = entryId,
                page = clamped,
                totalPages = total,
                panelIndex = 0,
                isRead = clamped >= total - 1,
                timestampMs = System.currentTimeMillis(),
            )
        }
    }

    fun setReadingMode(mode: ReadingMode) {
        _uiState.update { it.copy(readingMode = mode) }
    }

    fun setPageCurlEnabled(enabled: Boolean) {
        _uiState.update { it.copy(pageCurlEnabled = enabled) }
        viewModelScope.launch { preferencesRepository.setPageCurlEnabled(enabled) }
    }

    fun setAutoDetectSpreads(enabled: Boolean) {
        _uiState.update { it.copy(autoDetectSpreads = enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenOn = enabled) }
        viewModelScope.launch { preferencesRepository.setKeepScreenOn(enabled) }
    }

    fun setVolumeKeyNavigation(enabled: Boolean) {
        _uiState.update { it.copy(volumeKeyNavigation = enabled) }
        viewModelScope.launch { preferencesRepository.setVolumeKeyNavigation(enabled) }
    }

    fun openSibling(entry: Entry) {
        val st = _uiState.value
        open(
            sourceId = st.sourceId,
            workId = st.workId,
            entryId = entry.id,
            entryKey = entry.sourceKey,
            title = entry.title,
        )
    }

    override fun onCleared() {
        pipeline?.clear()
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    sourceId: String,
    workId: String,
    entryId: String,
    entryKey: String,
    title: String,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    LaunchedEffect(sourceId, workId, entryId, entryKey) {
        viewModel.open(sourceId, workId, entryId, entryKey, title)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showHud by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(state.keepScreenOn, view) {
        val window = (view.context as? Activity)?.window
        if (state.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(state.volumeKeyNavigation) {
        if (state.volumeKeyNavigation) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (state.volumeKeyNavigation && keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.VolumeDown -> {
                            viewModel.onPageSelected(state.currentPageIndex + 1)
                            true
                        }
                        Key.VolumeUp -> {
                            viewModel.onPageSelected(state.currentPageIndex - 1)
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        when {
            state.isLoading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            state.error != null -> {
                Text(
                    text = state.error ?: "Reader error",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
            }
            state.pages.isEmpty() -> {
                Text(
                    text = "No readable pages found in this issue.",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            state.readingMode.isVertical -> {
                WebtoonVerticalReader(
                    pageCount = state.pages.size,
                    loadPage = viewModel::loadDecodedPage,
                    onCurrentPageChanged = viewModel::onPageSelected,
                    onToggleHud = { showHud = !showHud },
                )
            }
            state.readingMode.isSmartPanel -> {
                SmartPanelGuidedReader(
                    pageCount = state.pages.size,
                    currentPageIndex = state.currentPageIndex,
                    isRtl = state.readingMode.isRtl,
                    loadPage = viewModel::loadDecodedPage,
                    loadPanels = viewModel::loadPanelsForPage,
                    onPageSelected = viewModel::onPageSelected,
                    onPanelChanged = viewModel::onPanelStateUpdated,
                    onToggleHud = { showHud = !showHud },
                )
            }
            else -> {
                PagedSpreadReader(
                    spreads = state.spreads,
                    currentPageIndex = state.currentPageIndex,
                    isRtl = state.readingMode.isRtl,
                    pageCurlEnabled = state.pageCurlEnabled,
                    loadPage = viewModel::loadDecodedPage,
                    onPageSelected = viewModel::onPageSelected,
                    onToggleHud = { showHud = !showHud },
                )
            }
        }

        // Top HUD (dark scrim extends cleanly behind the status bar)
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(90)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TopAppBar(
                    modifier = Modifier.statusBarsPadding(),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White,
                    ),
                title = {
                    Column {
                        Text(state.title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = state.readingMode.displayLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Reader Settings")
                    }
                },
                )
            }
        }

        // Bottom Scrubber HUD
        AnimatedVisibility(
            visible = showHud && state.pages.isNotEmpty(),
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(90)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.82f),
                contentColor = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (state.readingMode.isSmartPanel && state.activePagePanelCount > 0) {
                                "Page ${state.currentPageIndex + 1} / ${state.pages.size}  •  Panel ${state.currentPanelIndex + 1} / ${state.activePagePanelCount}"
                            } else {
                                "Page ${state.currentPageIndex + 1} / ${state.pages.size}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (state.readingMode.isSmartPanel) {
                            Text(
                                text = "Smart Panel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (state.pageCurlEnabled && !state.readingMode.isVertical) {
                            Text(
                                text = "AGSL Curl Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Slider(
                        value = state.currentPageIndex.toFloat(),
                        onValueChange = { viewModel.onPageSelected(it.roundToInt()) },
                        valueRange = 0f..(state.pages.lastIndex.coerceAtLeast(1)).toFloat(),
                    )
                    if (state.previousEntry != null || state.nextEntry != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.previousEntry != null) {
                                IconButton(onClick = { viewModel.openSibling(state.previousEntry!!) }) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Issue", tint = Color.White)
                                }
                            } else {
                                Spacer(modifier = Modifier.height(1.dp))
                            }
                            if (state.nextEntry != null) {
                                androidx.compose.material3.TextButton(
                                    onClick = { viewModel.openSibling(state.nextEntry!!) },
                                ) {
                                    Text("Next: ${state.nextEntry!!.title}", maxLines = 1, color = Color.White)
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next Issue", tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Reading Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val modes = listOf(
                    ReadingMode.SINGLE_PAGE_LTR,
                    ReadingMode.SINGLE_PAGE_RTL,
                    ReadingMode.TWO_PAGE_SPREAD_LTR,
                    ReadingMode.TWO_PAGE_SPREAD_RTL,
                    ReadingMode.SMART_PANEL_LTR,
                    ReadingMode.SMART_PANEL_RTL,
                    ReadingMode.WEBTOON_VERTICAL,
                )
                modes.chunked(2).forEach { rowModes ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowModes.forEach { mode ->
                            FilterChip(
                                selected = state.readingMode == mode,
                                onClick = { viewModel.setReadingMode(mode) },
                                label = { Text(mode.displayLabel()) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("GPU Page-Curl Transition (AGSL)")
                    Switch(
                        checked = state.pageCurlEnabled,
                        onCheckedChange = viewModel::setPageCurlEnabled,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-Detect Double-Page Splashes")
                    Switch(
                        checked = state.autoDetectSpreads,
                        onCheckedChange = viewModel::setAutoDetectSpreads,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Keep Screen Awake While Reading")
                    Switch(
                        checked = state.keepScreenOn,
                        onCheckedChange = viewModel::setKeepScreenOn,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Volume Keys Turn Pages")
                    Switch(
                        checked = state.volumeKeyNavigation,
                        onCheckedChange = viewModel::setVolumeKeyNavigation,
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun PagedSpreadReader(
    spreads: List<ReaderSpread>,
    currentPageIndex: Int,
    isRtl: Boolean,
    pageCurlEnabled: Boolean,
    loadPage: suspend (Int) -> DecodedPage?,
    onPageSelected: (Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    if (spreads.isEmpty()) return
    val currentSpreadIdx = PageSpreadPlanner.spreadIndexForPage(spreads, currentPageIndex)
    val activeSpread = spreads[currentSpreadIdx]
    val nextSpread = spreads.getOrNull(currentSpreadIdx + 1)

    val scope = rememberCoroutineScope()
    val curlProgress = remember { Animatable(0f) }
    var zoomScale by remember(currentSpreadIdx) { mutableFloatStateOf(1f) }
    var panOffset by remember(currentSpreadIdx) { mutableStateOf(Offset.Zero) }

    fun goNext() {
        val next = spreads.getOrNull(currentSpreadIdx + 1) ?: return
        if (pageCurlEnabled) {
            scope.launch {
                curlProgress.animateTo(1f, animationSpec = tween(145))
                onPageSelected(next.primaryPageIndex)
                curlProgress.snapTo(0f)
            }
        } else {
            onPageSelected(next.primaryPageIndex)
        }
    }

    fun goPrev() {
        val prev = spreads.getOrNull(currentSpreadIdx - 1) ?: return
        onPageSelected(prev.primaryPageIndex)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(currentSpreadIdx, isRtl, zoomScale) {
                detectTapGestures(
                    onDoubleTap = {
                        zoomScale = if (zoomScale > 1.05f) 1f else 2.2f
                        if (zoomScale == 1f) panOffset = Offset.Zero
                    },
                    onTap = { tapOffset ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val fraction = tapOffset.x / width
                        when {
                            fraction < 0.26f -> if (isRtl) goNext() else goPrev()
                            fraction > 0.74f -> if (isRtl) goPrev() else goNext()
                            else -> onToggleHud()
                        }
                    },
                )
            }
            .pointerInput(currentSpreadIdx, zoomScale) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextZoom = (zoomScale * zoom).coerceIn(1f, 4f)
                    zoomScale = nextZoom
                    panOffset = if (nextZoom > 1.02f) panOffset + pan else Offset.Zero
                }
            }
            .pointerInput(currentSpreadIdx, isRtl, pageCurlEnabled, zoomScale) {
                if (zoomScale <= 1.02f) {
                    var dragAccum = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragAccum += dragAmount
                            if (pageCurlEnabled) {
                                val directional = if (isRtl) dragAccum else -dragAccum
                                if (directional > 0f && nextSpread != null) {
                                    val p = (directional / (size.width * 0.75f)).coerceIn(0f, 1f)
                                    scope.launch { curlProgress.snapTo(p) }
                                }
                            }
                        },
                        onDragEnd = {
                            val directional = if (isRtl) dragAccum else -dragAccum
                            val threshold = size.width * 0.2f
                            when {
                                directional > threshold -> goNext()
                                directional < -threshold -> {
                                    scope.launch { curlProgress.snapTo(0f) }
                                    goPrev()
                                }
                                else -> scope.launch { curlProgress.animateTo(0f, tween(95)) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { curlProgress.animateTo(0f, tween(95)) }
                        },
                    )
                }
            },
    ) {
        // Underlying next spread revealed underneath the AGSL page curl
        if (pageCurlEnabled && nextSpread != null && curlProgress.value > 0.001f) {
            SpreadContentView(
                spread = nextSpread,
                loadPage = loadPage,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Active spread with GPU page curl + pinch-zoom transform
        SpreadContentView(
            spread = activeSpread,
            loadPage = loadPage,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                    translationX = panOffset.x
                    translationY = panOffset.y
                }
                .then(
                    if (pageCurlEnabled) {
                        Modifier.pageCurlEffect(
                            progress = curlProgress.value,
                            curlFromRight = !isRtl,
                        )
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

@Composable
private fun SpreadContentView(
    spread: ReaderSpread,
    loadPage: suspend (Int) -> DecodedPage?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.background(Color.Black),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        spread.visualPageIndices.forEach { pageIdx ->
            var decoded by remember(pageIdx) { mutableStateOf<DecodedPage?>(null) }
            LaunchedEffect(pageIdx) {
                decoded = loadPage(pageIdx)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = decoded?.slices?.firstOrNull()
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page ${pageIdx + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun WebtoonVerticalReader(
    pageCount: Int,
    loadPage: suspend (Int) -> DecodedPage?,
    onCurrentPageChanged: (Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    val listState = rememberLazyListState()
    val firstVisible by remember { derivedStateOf { listState.firstVisibleItemIndex } }

    LaunchedEffect(firstVisible) {
        onCurrentPageChanged(firstVisible)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onToggleHud() })
            },
    ) {
        items((0 until pageCount).toList(), key = { it }) { pageIdx ->
            var decoded by remember(pageIdx) { mutableStateOf<DecodedPage?>(null) }
            LaunchedEffect(pageIdx) {
                decoded = loadPage(pageIdx)
            }
            val current = decoded
            if (current != null) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    current.slices.forEach { slice ->
                        Image(
                            bitmap = slice.asImageBitmap(),
                            contentDescription = "Strip page ${pageIdx + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun SmartPanelGuidedReader(
    pageCount: Int,
    currentPageIndex: Int,
    isRtl: Boolean,
    loadPage: suspend (Int) -> DecodedPage?,
    loadPanels: suspend (Int, DecodedPage, Boolean) -> List<PanelBox>,
    onPageSelected: (Int) -> Unit,
    onPanelChanged: (panelIndex: Int, totalPanels: Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    var decoded by remember(currentPageIndex) { mutableStateOf<DecodedPage?>(null) }
    var panels by remember(currentPageIndex, isRtl) { mutableStateOf<List<PanelBox>>(emptyList()) }
    var panelIndex by remember(currentPageIndex, isRtl) { mutableIntStateOf(0) }

    LaunchedEffect(currentPageIndex, isRtl) {
        val loaded = loadPage(currentPageIndex)
        decoded = loaded
        if (loaded != null) {
            val detected = loadPanels(currentPageIndex, loaded, isRtl)
            panels = detected
            panelIndex = 0
            onPanelChanged(0, detected.size)
        }
    }

    fun stepForward() {
        if (panelIndex + 1 < panels.size) {
            panelIndex += 1
            onPanelChanged(panelIndex, panels.size)
        } else if (currentPageIndex + 1 < pageCount) {
            onPageSelected(currentPageIndex + 1)
        }
    }

    fun stepBackward() {
        if (panelIndex > 0) {
            panelIndex -= 1
            onPanelChanged(panelIndex, panels.size)
        } else if (currentPageIndex > 0) {
            onPageSelected(currentPageIndex - 1)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(currentPageIndex, panelIndex, panels.size, isRtl) {
                detectTapGestures(
                    onTap = { tap ->
                        val frac = tap.x / size.width.toFloat().coerceAtLeast(1f)
                        when {
                            frac < 0.28f -> if (isRtl) stepForward() else stepBackward()
                            frac > 0.72f -> if (isRtl) stepBackward() else stepForward()
                            else -> onToggleHud()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = decoded?.slices?.firstOrNull()
        if (bmp == null) {
            CircularProgressIndicator()
            return@BoxWithConstraints
        }

        val viewW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val imgAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
        val viewAspect = viewW / viewH

        val fittedW = if (imgAspect > viewAspect) viewW else viewH * imgAspect
        val fittedH = if (imgAspect > viewAspect) viewW / imgAspect else viewH

        val activePanel = panels.getOrNull(panelIndex)
        val targetScale = if (activePanel != null) {
            val panelPxW = (activePanel.width * fittedW).coerceAtLeast(1f)
            val panelPxH = (activePanel.height * fittedH).coerceAtLeast(1f)
            minOf((viewW * 0.92f) / panelPxW, (viewH * 0.86f) / panelPxH).coerceIn(1f, 3.6f)
        } else {
            1f
        }
        val targetTx = if (activePanel != null) {
            (0.5f - activePanel.centerX) * fittedW * targetScale
        } else {
            0f
        }
        val targetTy = if (activePanel != null) {
            (0.5f - activePanel.centerY) * fittedH * targetScale
        } else {
            0f
        }

        val animSpec = spring<Float>(dampingRatio = 0.90f, stiffness = Spring.StiffnessHigh)
        val scale by animateFloatAsState(targetScale, animSpec, label = "panelScale")
        val tx by animateFloatAsState(targetTx, animSpec, label = "panelTx")
        val ty by animateFloatAsState(targetTy, animSpec, label = "panelTy")

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = tx
                    translationY = ty
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Smart Panel Page ${currentPageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            // Subtle dim mask outside the active panel so the focused panel pops cleanly
            if (activePanel != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val leftOff = (size.width - fittedW) * 0.5f
                    val topOff = (size.height - fittedH) * 0.5f
                    val pL = leftOff + activePanel.left * fittedW
                    val pT = topOff + activePanel.top * fittedH
                    val pR = leftOff + activePanel.right * fittedW
                    val pB = topOff + activePanel.bottom * fittedH
                    val scrim = Color.Black.copy(alpha = 0.62f)
                    drawRect(scrim, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(size.width, pT.coerceAtLeast(0f)))
                    drawRect(scrim, topLeft = Offset(0f, pB), size = androidx.compose.ui.geometry.Size(size.width, (size.height - pB).coerceAtLeast(0f)))
                    drawRect(scrim, topLeft = Offset(0f, pT), size = androidx.compose.ui.geometry.Size(pL.coerceAtLeast(0f), (pB - pT).coerceAtLeast(0f)))
                    drawRect(scrim, topLeft = Offset(pR, pT), size = androidx.compose.ui.geometry.Size((size.width - pR).coerceAtLeast(0f), (pB - pT).coerceAtLeast(0f)))
                }
            }
        }
    }
}

private fun ReadingMode.displayLabel(): String = when (this) {
    ReadingMode.SINGLE_PAGE_LTR -> "Single Page (LTR)"
    ReadingMode.SINGLE_PAGE_RTL -> "Single Page (RTL)"
    ReadingMode.TWO_PAGE_SPREAD_LTR -> "2-Page Spread (LTR)"
    ReadingMode.TWO_PAGE_SPREAD_RTL -> "2-Page Spread (RTL)"
    ReadingMode.WEBTOON_VERTICAL -> "Webtoon Vertical"
    ReadingMode.SMART_PANEL_LTR -> "Smart Panel (LTR)"
    ReadingMode.SMART_PANEL_RTL -> "Smart Panel (RTL)"
}

private class OfflineCbzSource(private val archive: File) : ComicSource {
    override val id: String = "offline:cbz"
    override val driverId: String = "offline"
    override val name: String = "Offline Archive"
    override val language: String = "all"
    override val formatHints: Set<ComicFormat> = setOf(ComicFormat.WESTERN_COMIC)
    override val capabilities: Set<SourceCapability> = setOf(SourceCapability.OFFLINE_LOCAL)
    override suspend fun getPopular(page: Int) = PagedResult<WorkStub>(emptyList(), false)
    override suspend fun getLatest(page: Int) = PagedResult<WorkStub>(emptyList(), false)
    override suspend fun search(query: String, filters: FilterList, page: Int) = PagedResult<WorkStub>(emptyList(), false)
    override suspend fun getWorkDetails(workKey: String) = WorkDetails(id, workKey, archive.nameWithoutExtension)
    override suspend fun getEntries(workKey: String) = emptyList<EntryStub>()
    override suspend fun getPageList(entryKey: String): List<PageSource> = CbzArchiveReader.listPages(archive)
    override suspend fun fetchPageStream(page: PageSource): ImageStream {
        val entryName = page.archiveEntryPath?.substringAfter("::")
            ?: throw IllegalArgumentException("Missing archive entry")
        return CbzArchiveReader.openPageStream(archive, entryName)
    }
}
