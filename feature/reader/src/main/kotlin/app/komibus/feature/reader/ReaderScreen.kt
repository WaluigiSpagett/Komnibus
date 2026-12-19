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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import app.komibus.core.database.dao.ReadingGuideDao
import app.komibus.core.database.dao.WorkDao
import app.komibus.core.database.entity.toDomain
import app.komibus.core.datastore.UserPreferencesRepository
import app.komibus.core.model.ComicFormat
import app.komibus.core.model.Entry
import app.komibus.core.model.PanelBox
import app.komibus.core.model.ReaderColorFilter
import app.komibus.core.model.ReadingGuideItem
import app.komibus.core.model.ReadingMode
import app.komibus.engine.downloader.KomibusDownloadManager
import app.komibus.engine.reader.DecodedPage
import app.komibus.engine.reader.PageBitmapPipeline
import app.komibus.engine.reader.PageDimensions
import app.komibus.engine.reader.PageSpreadPlanner
import app.komibus.engine.reader.ReaderSpread
import app.komibus.engine.reader.pageCurlEffect
import app.komibus.engine.resolver.ResolvedIssueCandidate
import app.komibus.engine.resolver.SmartSourceResolver
import app.komibus.engine.smartpanel.HybridSmartPanelEngine
import app.komibus.engine.smartpanel.MlModelStatus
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

data class GuideEventContext(
    val guideId: String,
    val guideTitle: String,
    val currentItem: ReadingGuideItem,
    val nextItem: ReadingGuideItem?,
    val currentStepNumber: Int,
    val totalSteps: Int,
    val isResolvingNext: Boolean = false,
    val nextCandidate: ResolvedIssueCandidate? = null,
    val nextResolveAttempted: Boolean = false,
)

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
    val cropBorders: Boolean = false,
    val cropGeneration: Int = 0,
    val colorFilter: ReaderColorFilter = ReaderColorFilter.NONE,
    val brightnessDim: Float = 0f,
    val smartPanelMlEnabled: Boolean = false,
    val previousEntry: Entry? = null,
    val nextEntry: Entry? = null,
    val guideContext: GuideEventContext? = null,
    val showEndOfIssueBanner: Boolean = false,
    val dimensionsByPage: Map<Int, PageDimensions> = emptyMap(),
) {
    val isOnLastPage: Boolean
        get() = pages.isNotEmpty() && currentPageIndex >= pages.lastIndex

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
    private val readingGuideDao: ReadingGuideDao,
    private val smartSourceResolver: SmartSourceResolver,
    private val preferencesRepository: UserPreferencesRepository,
    private val downloadManager: KomibusDownloadManager,
    private val smartPanelEngine: HybridSmartPanelEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val mlModelStatus: StateFlow<MlModelStatus> = smartPanelEngine.mlModelStatus

    var pipeline: PageBitmapPipeline? = null
        private set

    private var activeEntryId: String? = null
    private var completedGuideItemIds = mutableSetOf<String>()

    fun open(
        sourceId: String,
        workId: String,
        entryId: String,
        entryKey: String,
        title: String,
        guideId: String? = null,
        guideItemId: String? = null,
    ) {
        if (activeEntryId == entryId && pipeline != null && _uiState.value.guideContext?.currentItem?.id == guideItemId) return
        activeEntryId = entryId
        pipeline?.clear()
        pipeline = null

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    sourceId = sourceId,
                    workId = workId,
                    title = title,
                    showEndOfIssueBanner = false,
                    dimensionsByPage = emptyMap(),
                )
            }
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

                val guideCtx = if (guideId != null && guideItemId != null) {
                    loadGuideEventContext(guideId, guideItemId, entryId)
                } else {
                    null
                }

                val savedEntry = entryDao.getById(entryId)
                val mode = work?.readingModeOverride ?: prefs.defaultWesternReadingMode
                val pageList = source.getPageList(entryKey)
                val resumePage = (savedEntry?.lastPageRead ?: 0).coerceIn(0, (pageList.size - 1).coerceAtLeast(0))
                val newPipeline = PageBitmapPipeline(
                    source = source,
                    pages = pageList,
                    scope = viewModelScope,
                    cropBorders = prefs.cropBorders,
                )
                pipeline = newPipeline
                newPipeline.prefetchAround(resumePage, radius = 2, sliceForWebtoon = mode.isVertical)

                val onFinalPage = pageList.isNotEmpty() && resumePage >= pageList.lastIndex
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
                        cropBorders = prefs.cropBorders,
                        colorFilter = prefs.readerColorFilter,
                        brightnessDim = prefs.readerBrightnessDim,
                        smartPanelMlEnabled = prefs.smartPanelMlEnabled,
                        previousEntry = prevEntry,
                        nextEntry = nextEntry,
                        guideContext = guideCtx,
                        showEndOfIssueBanner = onFinalPage && (guideCtx != null || nextEntry != null),
                    )
                }
                if (pageList.isNotEmpty()) {
                    entryDao.updateProgress(
                        entryId = entryId,
                        page = resumePage,
                        totalPages = pageList.size,
                        panelIndex = 0,
                        isRead = onFinalPage,
                        timestampMs = System.currentTimeMillis(),
                    )
                    if (onFinalPage) {
                        markActiveGuideStepCompleted()
                    }
                    if (guideCtx?.nextItem != null && resumePage >= (pageList.lastIndex - 1).coerceAtLeast(0)) {
                        resolveNextGuideStep()
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, error = err.message ?: "Unable to open issue.") }
            }
        }
    }

    private suspend fun loadGuideEventContext(
        guideId: String,
        guideItemId: String,
        entryId: String,
    ): GuideEventContext? {
        val guide = readingGuideDao.observeGuide(guideId).firstOrNull()?.toDomain() ?: return null
        val orderedItems = readingGuideDao.observeGuideItems(guideId).first().map { it.toDomain() }
        val idx = orderedItems.indexOfFirst { it.id == guideItemId }
        if (idx < 0) return null
        runCatching { readingGuideDao.bindEntry(guideItemId, entryId) }
        return GuideEventContext(
            guideId = guide.id,
            guideTitle = guide.title,
            currentItem = orderedItems[idx],
            nextItem = orderedItems.getOrNull(idx + 1),
            currentStepNumber = idx + 1,
            totalSteps = orderedItems.size,
        )
    }

    private fun markActiveGuideStepCompleted() {
        val ctx = _uiState.value.guideContext ?: return
        if (!completedGuideItemIds.add(ctx.currentItem.id)) return
        viewModelScope.launch {
            runCatching {
                readingGuideDao.setItemCompleted(ctx.currentItem.id, true)
                readingGuideDao.recomputeProgress(ctx.guideId)
            }
        }
    }

    fun resolveNextGuideStep(force: Boolean = false) {
        val ctx = _uiState.value.guideContext ?: return
        val next = ctx.nextItem ?: return
        if (!force && (ctx.isResolvingNext || ctx.nextResolveAttempted)) return

        _uiState.update { state ->
            state.copy(
                guideContext = state.guideContext?.copy(
                    isResolvingNext = true,
                    nextResolveAttempted = true,
                ),
            )
        }
        viewModelScope.launch {
            val best = runCatching { smartSourceResolver.resolve(next.canonical).firstOrNull() }.getOrNull()
            _uiState.update { state ->
                val cur = state.guideContext ?: return@update state
                if (cur.nextItem?.id != next.id) return@update state
                state.copy(
                    guideContext = cur.copy(
                        isResolvingNext = false,
                        nextCandidate = best,
                        nextResolveAttempted = true,
                    ),
                )
            }
        }
    }

    fun openNextInEvent() {
        val ctx = _uiState.value.guideContext ?: return
        val nextItem = ctx.nextItem ?: return
        val candidate = ctx.nextCandidate ?: return
        markActiveGuideStepCompleted()
        val resolvedWorkId = candidate.existingWorkId ?: "${candidate.sourceId}::${candidate.workKey}"
        val resolvedEntryId = candidate.existingEntryId ?: "${resolvedWorkId}::${candidate.entryKey}"
        open(
            sourceId = candidate.sourceId,
            workId = resolvedWorkId,
            entryId = resolvedEntryId,
            entryKey = candidate.entryKey,
            title = candidate.entryTitle,
            guideId = ctx.guideId,
            guideItemId = nextItem.id,
        )
    }

    fun dismissEndOfIssueBanner() {
        _uiState.update { it.copy(showEndOfIssueBanner = false) }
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
        val reachedLast = clamped >= total - 1
        _uiState.update { state ->
            state.copy(
                currentPageIndex = clamped,
                currentPanelIndex = 0,
                showEndOfIssueBanner = reachedLast && (state.guideContext != null || state.nextEntry != null),
            )
        }
        pipeline?.prefetchAround(clamped, radius = 2, sliceForWebtoon = _uiState.value.readingMode.isVertical)

        if (reachedLast) {
            markActiveGuideStepCompleted()
        }
        if (clamped >= (total - 2).coerceAtLeast(0) && _uiState.value.guideContext?.nextItem != null) {
            resolveNextGuideStep()
        }

        val entryId = activeEntryId ?: return
        viewModelScope.launch {
            entryDao.updateProgress(
                entryId = entryId,
                page = clamped,
                totalPages = total,
                panelIndex = 0,
                isRead = reachedLast,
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

    suspend fun loadThumbnail(pageIndex: Int): android.graphics.Bitmap? =
        pipeline?.loadThumbnail(pageIndex)

    fun setCropBorders(enabled: Boolean) {
        pipeline?.let { pipe ->
            pipe.cropBorders = enabled
            pipe.invalidatePages()
        }
        _uiState.update {
            it.copy(
                cropBorders = enabled,
                cropGeneration = it.cropGeneration + 1,
                dimensionsByPage = emptyMap(),
            )
        }
        pipeline?.prefetchAround(_uiState.value.currentPageIndex, radius = 2, sliceForWebtoon = _uiState.value.readingMode.isVertical)
        viewModelScope.launch { preferencesRepository.setCropBorders(enabled) }
    }

    fun setColorFilter(filter: ReaderColorFilter) {
        _uiState.update { it.copy(colorFilter = filter) }
        viewModelScope.launch { preferencesRepository.setReaderColorFilter(filter) }
    }

    fun setBrightnessDim(dim: Float) {
        val clamped = dim.coerceIn(0f, 0.75f)
        _uiState.update { it.copy(brightnessDim = clamped) }
        viewModelScope.launch { preferencesRepository.setReaderBrightnessDim(clamped) }
    }

    fun setSmartPanelMlEnabled(enabled: Boolean) {
        _uiState.update { it.copy(smartPanelMlEnabled = enabled, cropGeneration = it.cropGeneration + 1) }
        viewModelScope.launch {
            preferencesRepository.setSmartPanelMlEnabled(enabled)
            smartPanelEngine.clearCache()
        }
    }

    fun downloadMlModel(url: String) {
        viewModelScope.launch {
            val res = smartPanelEngine.downloadMlModel(url)
            if (res.isSuccess) {
                _uiState.update { it.copy(smartPanelMlEnabled = true, cropGeneration = it.cropGeneration + 1) }
            }
        }
    }

    fun deleteMlModel() {
        viewModelScope.launch {
            smartPanelEngine.deleteMlModel()
            _uiState.update { it.copy(smartPanelMlEnabled = false, cropGeneration = it.cropGeneration + 1) }
        }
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
    guideId: String? = null,
    guideItemId: String? = null,
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    LaunchedEffect(sourceId, workId, entryId, entryKey, guideId, guideItemId) {
        viewModel.open(sourceId, workId, entryId, entryKey, title, guideId, guideItemId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val mlModelStatus by viewModel.mlModelStatus.collectAsStateWithLifecycle()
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
                    cropGeneration = state.cropGeneration,
                    colorFilter = state.colorFilter.toComposeColorFilter(),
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
                    cropGeneration = state.cropGeneration,
                    colorFilter = state.colorFilter.toComposeColorFilter(),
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
                    cropGeneration = state.cropGeneration,
                    colorFilter = state.colorFilter.toComposeColorFilter(),
                    loadPage = viewModel::loadDecodedPage,
                    onPageSelected = viewModel::onPageSelected,
                    onToggleHud = { showHud = !showHud },
                )
            }
        }

        // Night dimmer overlay sits above comic pages and below HUD controls
        if (state.brightnessDim > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = state.brightnessDim)),
            )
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
                        val subtitle = state.guideContext?.let { ctx ->
                            "EVENT ${ctx.currentStepNumber}/${ctx.totalSteps} • ${ctx.guideTitle}"
                        } ?: state.readingMode.displayLabel()
                        Text(
                            text = subtitle,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.guideContext != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White.copy(alpha = 0.75f)
                            },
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

        // "Next in Event" / End-of-Issue Cross-Series Transition Overlay
        AnimatedVisibility(
            visible = state.showEndOfIssueBanner && (state.guideContext != null || state.nextEntry != null),
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(90)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = if (showHud) 224.dp else 32.dp,
                )
                .navigationBarsPadding(),
        ) {
            EndOfIssueTransitionCard(
                guideContext = state.guideContext,
                nextEntry = state.nextEntry,
                onOpenNextInEvent = viewModel::openNextInEvent,
                onRetryResolve = { viewModel.resolveNextGuideStep(force = true) },
                onOpenNextSibling = { entry -> viewModel.openSibling(entry) },
                onBackToGuide = onBack,
                onDismiss = viewModel::dismissEndOfIssueBanner,
            )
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
                    PageThumbnailScrubberStrip(
                        pageCount = state.pages.size,
                        currentPageIndex = state.currentPageIndex,
                        loadThumbnail = viewModel::loadThumbnail,
                        onSelectPage = viewModel::onPageSelected,
                    )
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
                    .verticalScroll(rememberScrollState())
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-Crop Uniform Page Margins")
                    Switch(
                        checked = state.cropBorders,
                        onCheckedChange = viewModel::setCropBorders,
                    )
                }

                Text("Color Filter", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ReaderColorFilter.entries) { filter ->
                        FilterChip(
                            selected = state.colorFilter == filter,
                            onClick = { viewModel.setColorFilter(filter) },
                            label = { Text(filter.shortLabel()) },
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Night Brightness Dimmer")
                        Text(
                            text = "${(state.brightnessDim * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = state.brightnessDim,
                        onValueChange = viewModel::setBrightnessDim,
                        valueRange = 0f..0.75f,
                    )
                }

                HorizontalDivider()
                Text(
                    text = "Smart Panel ML Detector (Optional ONNX)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                var modelUrlInput by remember { mutableStateOf("") }
                when (val ml = mlModelStatus) {
                    is MlModelStatus.NotInstalled -> {
                        Text(
                            text = "Fast Classic CV (~15ms) is active. Optionally install any YOLOv8/v11 comic-panel .onnx model for borderless spreads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = modelUrlInput,
                            onValueChange = { modelUrlInput = it },
                            label = { Text("ONNX Model URL (.onnx)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = modelUrlInput.isNotBlank(),
                            onClick = { viewModel.downloadMlModel(modelUrlInput) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Download & Verify ONNX Model")
                        }
                    }
                    is MlModelStatus.Downloading -> {
                        Text(
                            text = "Downloading ONNX model... ${(ml.progressFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(
                            progress = { ml.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is MlModelStatus.Installed -> {
                        val mb = "%.1f MB".format(ml.fileSizeBytes / (1024f * 1024f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Use ONNX ML for Borderless Pages")
                                Text(
                                    text = "Model installed ($mb)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Switch(
                                checked = state.smartPanelMlEnabled,
                                onCheckedChange = viewModel::setSmartPanelMlEnabled,
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::deleteMlModel,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Remove ONNX Model")
                        }
                    }
                    is MlModelStatus.Error -> {
                        Text(
                            text = ml.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedTextField(
                            value = modelUrlInput,
                            onValueChange = { modelUrlInput = it },
                            label = { Text("ONNX Model URL (.onnx)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = modelUrlInput.isNotBlank(),
                            onClick = { viewModel.downloadMlModel(modelUrlInput) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Retry Download")
                        }
                    }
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
    cropGeneration: Int,
    colorFilter: ColorFilter?,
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
    var targetZoom by remember(currentSpreadIdx) { mutableFloatStateOf(1f) }
    var panOffset by remember(currentSpreadIdx) { mutableStateOf(Offset.Zero) }
    val animatedZoom by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh),
        label = "pageZoom",
    )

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
            .pointerInput(currentSpreadIdx, isRtl, targetZoom) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        if (targetZoom > 1.05f) {
                            targetZoom = 1f
                            panOffset = Offset.Zero
                        } else {
                            val newZoom = 2.4f
                            val maxX = (size.width * (newZoom - 1f)) * 0.5f
                            val maxY = (size.height * (newZoom - 1f)) * 0.5f
                            val dx = ((size.width * 0.5f - tapOffset.x) * (newZoom - 1f)).coerceIn(-maxX, maxX)
                            val dy = ((size.height * 0.5f - tapOffset.y) * (newZoom - 1f)).coerceIn(-maxY, maxY)
                            targetZoom = newZoom
                            panOffset = Offset(dx, dy)
                        }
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
            .pointerInput(currentSpreadIdx) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextZoom = (targetZoom * zoom).coerceIn(1f, 4.5f)
                    targetZoom = nextZoom
                    panOffset = if (nextZoom > 1.02f) {
                        val maxX = (size.width * (nextZoom - 1f)) * 0.5f
                        val maxY = (size.height * (nextZoom - 1f)) * 0.5f
                        Offset(
                            x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                            y = (panOffset.y + pan.y).coerceIn(-maxY, maxY),
                        )
                    } else {
                        Offset.Zero
                    }
                }
            }
            .pointerInput(currentSpreadIdx, isRtl, pageCurlEnabled, targetZoom) {
                if (targetZoom <= 1.02f) {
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
                cropGeneration = cropGeneration,
                colorFilter = colorFilter,
                loadPage = loadPage,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Active spread with GPU page curl + bounded pinch/double-tap zoom
        SpreadContentView(
            spread = activeSpread,
            cropGeneration = cropGeneration,
            colorFilter = colorFilter,
            loadPage = loadPage,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedZoom
                    scaleY = animatedZoom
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
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    loadPage: suspend (Int) -> DecodedPage?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.background(Color.Black),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        spread.visualPageIndices.forEach { pageIdx ->
            var decoded by remember(pageIdx, cropGeneration) { mutableStateOf<DecodedPage?>(null) }
            LaunchedEffect(pageIdx, cropGeneration) {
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
                        colorFilter = colorFilter,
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
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    loadPage: suspend (Int) -> DecodedPage?,
    onCurrentPageChanged: (Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    val listState = rememberLazyListState()
    val firstVisible by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    var targetZoom by remember { mutableFloatStateOf(1f) }
    val zoomScale by animateFloatAsState(
        targetValue = targetZoom,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessHigh),
        label = "webtoonZoom",
    )

    LaunchedEffect(firstVisible) {
        onCurrentPageChanged(firstVisible)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = zoomScale
                scaleY = zoomScale
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { targetZoom = if (targetZoom > 1.05f) 1f else 2.0f },
                    onTap = { onToggleHud() },
                )
            },
    ) {
        items((0 until pageCount).toList(), key = { it }) { pageIdx ->
            var decoded by remember(pageIdx, cropGeneration) { mutableStateOf<DecodedPage?>(null) }
            LaunchedEffect(pageIdx, cropGeneration) {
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
                            colorFilter = colorFilter,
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
    cropGeneration: Int,
    colorFilter: ColorFilter?,
    loadPage: suspend (Int) -> DecodedPage?,
    loadPanels: suspend (Int, DecodedPage, Boolean) -> List<PanelBox>,
    onPageSelected: (Int) -> Unit,
    onPanelChanged: (panelIndex: Int, totalPanels: Int) -> Unit,
    onToggleHud: () -> Unit,
) {
    var decoded by remember(currentPageIndex, cropGeneration) { mutableStateOf<DecodedPage?>(null) }
    var panels by remember(currentPageIndex, isRtl, cropGeneration) { mutableStateOf<List<PanelBox>>(emptyList()) }
    var panelIndex by remember(currentPageIndex, isRtl, cropGeneration) { mutableIntStateOf(0) }

    LaunchedEffect(currentPageIndex, isRtl, cropGeneration) {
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
                colorFilter = colorFilter,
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

@Composable
private fun EndOfIssueTransitionCard(
    guideContext: GuideEventContext?,
    nextEntry: Entry?,
    onOpenNextInEvent: () -> Unit,
    onRetryResolve: () -> Unit,
    onOpenNextSibling: (Entry) -> Unit,
    onBackToGuide: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0E1322).copy(alpha = 0.96f),
        contentColor = Color.White,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (guideContext != null) {
                val nextItem = guideContext.nextItem
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (nextItem != null) Icons.Rounded.AutoAwesome else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (nextItem != null) {
                            "UP NEXT IN ${guideContext.guideTitle.uppercase()} (${guideContext.currentStepNumber}/${guideContext.totalSteps})"
                        } else {
                            "EVENT COMPLETE • ${guideContext.guideTitle.uppercase()}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }

                if (nextItem != null) {
                    Text(
                        text = "${nextItem.canonical.seriesTitle} #${nextItem.canonical.issueNumber}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    nextItem.note?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 2,
                        )
                    }
                    when {
                        guideContext.isResolvingNext -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = "Resolving across your sources...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                )
                            }
                        }
                        guideContext.nextCandidate != null -> {
                            val cand = guideContext.nextCandidate
                            Text(
                                text = "Ready via ${cand.sourceName} (${(cand.confidence * 100).toInt()}% match)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF22D3EE),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onOpenNextInEvent,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("READ NEXT IN EVENT", fontWeight = FontWeight.Black)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(Icons.Rounded.SkipNext, contentDescription = null)
                                }
                                OutlinedButton(onClick = onDismiss) {
                                    Text("Stay", color = Color.White)
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = "Not found in your current sources yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onRetryResolve,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Retry Search", color = Color.White)
                                }
                                OutlinedButton(onClick = onBackToGuide) {
                                    Text("Guide", color = Color.White)
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "You finished every issue in this Reading Guide!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Button(
                        onClick = onBackToGuide,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("BACK TO READING GUIDE", fontWeight = FontWeight.Black)
                    }
                }
            } else if (nextEntry != null) {
                Text(
                    text = "END OF ISSUE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Up Next: ${nextEntry.title}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onOpenNextSibling(nextEntry) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("READ NEXT ISSUE", fontWeight = FontWeight.Black)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                    }
                    OutlinedButton(onClick = onDismiss) {
                        Text("Stay", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun PageThumbnailScrubberStrip(
    pageCount: Int,
    currentPageIndex: Int,
    loadThumbnail: suspend (Int) -> android.graphics.Bitmap?,
    onSelectPage: (Int) -> Unit,
) {
    if (pageCount <= 1) return
    val listState = rememberLazyListState()
    LaunchedEffect(currentPageIndex) {
        runCatching { listState.animateScrollToItem((currentPageIndex - 2).coerceAtLeast(0)) }
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items((0 until pageCount).toList(), key = { it }) { pageIdx ->
            val isSelected = pageIdx == currentPageIndex
            var thumb by remember(pageIdx) { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(pageIdx) {
                thumb = loadThumbnail(pageIdx)
            }
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1A2033))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(6.dp),
                    )
                    .clickable { onSelectPage(pageIdx) },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Thumbnail page ${pageIdx + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                            else Color.Black.copy(alpha = 0.68f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${pageIdx + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.White,
                    )
                }
            }
        }
    }
}

private fun ReaderColorFilter.shortLabel(): String = when (this) {
    ReaderColorFilter.NONE -> "None"
    ReaderColorFilter.WARM_SEPIA -> "Warm"
    ReaderColorFilter.HIGH_CONTRAST -> "Contrast"
    ReaderColorFilter.GRAYSCALE -> "Gray"
    ReaderColorFilter.INVERTED -> "Invert"
}

private fun ReaderColorFilter.toComposeColorFilter(): ColorFilter? = when (this) {
    ReaderColorFilter.NONE -> null
    ReaderColorFilter.WARM_SEPIA -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                1.04f, 0.04f, 0.0f, 0f, 8f,
                0.02f, 0.98f, 0.0f, 0f, 4f,
                0.0f, 0.0f, 0.84f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    ReaderColorFilter.HIGH_CONTRAST -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                1.28f, 0f, 0f, 0f, -26f,
                0f, 1.28f, 0f, 0f, -26f,
                0f, 0f, 1.28f, 0f, -26f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    ReaderColorFilter.GRAYSCALE -> ColorFilter.colorMatrix(
        ColorMatrix().apply { setToSaturation(0f) },
    )
    ReaderColorFilter.INVERTED -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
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
