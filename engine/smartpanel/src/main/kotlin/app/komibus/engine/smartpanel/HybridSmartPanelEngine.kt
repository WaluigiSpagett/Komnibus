package app.komibus.engine.smartpanel

import android.content.Context
import android.graphics.Bitmap
import app.komibus.core.database.dao.PanelCacheDao
import app.komibus.core.database.entity.PanelCacheEntity
import app.komibus.core.datastore.UserPreferencesRepository
import app.komibus.core.model.PanelBox
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional community/user JSON sidecar schema for exact authored panel coordinates.
 */
@Serializable
data class SidecarPanelMap(
    val schemaVersion: Int = 1,
    val pages: Map<Int, List<PanelBox>> = emptyMap(),
)

/**
 * Extension point for the optional downloadable ONNX / LiteRT comic-panel object detector.
 * Zero memory overhead by default; activates automatically when enabled and a model file is present.
 */
interface OptionalMlPanelDetector {
    val isModelInstalled: Boolean
    suspend fun detect(bitmap: Bitmap, isRtl: Boolean): PanelDetectionResult?
}

/**
 * Hybrid Smart Panel Pipeline:
 * 1. Room SQLite PanelCache hit (instant)
 * 2. Optional JSON sidecar override
 * 3. Fast Pure-Kotlin CV Gutter/X-Y Cut detector (~15ms)
 * 4. Optional downloadable ONNX ML detector (when enabled, installed, & CV confidence is low)
 * 5. Smart Quadrant / Wide-Splash fallback
 */
@Singleton
class HybridSmartPanelEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val panelCacheDao: PanelCacheDao,
    private val mlDetector: DefaultMlPanelDetector,
    private val preferencesRepository: UserPreferencesRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val sidecarDir: File by lazy { File(context.filesDir, "panel_sidecars").apply { mkdirs() } }

    val mlModelStatus: StateFlow<MlModelStatus> = mlDetector.status

    suspend fun downloadMlModel(url: String, expectedSha256: String? = null): Result<Unit> {
        val result = mlDetector.downloadModel(url, expectedSha256)
        if (result.isSuccess) {
            preferencesRepository.setSmartPanelMlEnabled(true)
            panelCacheDao.clearAll()
        }
        return result
    }

    suspend fun deleteMlModel() {
        mlDetector.deleteModel()
        preferencesRepository.setSmartPanelMlEnabled(false)
        panelCacheDao.clearAll()
    }

    suspend fun clearCache() {
        panelCacheDao.clearAll()
    }

    suspend fun detectPanels(
        entryId: String,
        pageIndex: Int,
        bitmap: Bitmap,
        isRtl: Boolean,
    ): List<PanelBox> = withContext(Dispatchers.Default) {
        val cacheKey = if (isRtl) "${entryId}:rtl" else "${entryId}:ltr"

        // 1. SQLite cache hit (auto-ignore legacy cv-v1/cv-v2 cache so cv-v3 squared bounds run fresh)
        panelCacheDao.getPanels(cacheKey, pageIndex)
            ?.takeIf {
                it.panels.isNotEmpty() &&
                    it.detectorVersion != "cv-v1" &&
                    it.detectorVersion != "cv-v2" &&
                    it.detectorVersion != "cv-v2-cover"
            }
            ?.let { return@withContext it.panels }

        // 2. Sidecar JSON override
        loadSidecarPanels(entryId, pageIndex, isRtl)?.let { sidecarPanels ->
            cachePanels(cacheKey, pageIndex, sidecarPanels, "sidecar-v1")
            return@withContext sidecarPanels
        }

        // 3. Downscale to ~720px max edge and run Fast Classic CV (safe for HARDWARE bitmaps & exceptions)
        val softwareBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val scaled = try {
            downscaleForAnalysis(softwareBmp, maxEdge = 720)
        } finally {
            if (softwareBmp !== bitmap) softwareBmp.recycle()
        }
        val cvResult = try {
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            ClassicCvPanelDetector.detectFromPixels(
                pixels = pixels,
                width = scaled.width,
                height = scaled.height,
                isRtl = isRtl,
            )
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }

        val mlEnabled = runCatching { preferencesRepository.preferences.first().smartPanelMlEnabled }.getOrDefault(false)
        val isSplashOrCover = pageIndex == 0 && cvResult.panels.size < 2
        val finalResult = when {
            cvResult.confidence >= 0.7f && cvResult.panels.size >= 2 -> cvResult
            isSplashOrCover -> PanelDetectionResult(
                panels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = 0.9f)),
                confidence = 0.9f,
                detectorId = "cv-v3-cover",
            )
            mlEnabled && mlDetector.isModelInstalled -> {
                mlDetector.detect(bitmap, isRtl)
                    ?: PanelDetectionResult(
                        panels = PanelOrderSorter.fallbackQuadrants(bitmap.width > bitmap.height * 1.15f, isRtl),
                        confidence = 0.5f,
                        detectorId = "fallback-quadrant",
                    )
            }
            else -> PanelDetectionResult(
                panels = PanelOrderSorter.fallbackQuadrants(bitmap.width > bitmap.height * 1.15f, isRtl),
                confidence = 0.5f,
                detectorId = "fallback-quadrant",
            )
        }

        cachePanels(cacheKey, pageIndex, finalResult.panels, finalResult.detectorId)
        finalResult.panels
    }

    private fun loadSidecarPanels(entryId: String, pageIndex: Int, isRtl: Boolean): List<PanelBox>? {
        val safeId = entryId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(sidecarDir, "$safeId.json")
        if (!file.exists()) return null
        return runCatching {
            val map = json.decodeFromString<SidecarPanelMap>(file.readText())
            map.pages[pageIndex]?.takeIf { it.isNotEmpty() }?.let { PanelOrderSorter.sort(it, isRtl) }
        }.getOrNull()
    }

    private suspend fun cachePanels(cacheKey: String, pageIndex: Int, panels: List<PanelBox>, detector: String) {
        panelCacheDao.putPanels(
            PanelCacheEntity(
                entryId = cacheKey,
                pageIndex = pageIndex,
                panels = panels,
                detectorVersion = detector,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    private fun downscaleForAnalysis(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / largest.toFloat()
        val w = (bitmap.width * scale).toInt().coerceAtLeast(32)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(32)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
