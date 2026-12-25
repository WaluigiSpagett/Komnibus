package app.komnibus.engine.smartpanel

import android.content.Context
import android.graphics.Bitmap
import app.komnibus.core.database.dao.PanelCacheDao
import app.komnibus.core.database.entity.PanelCacheEntity
import app.komnibus.core.datastore.UserPreferencesRepository
import app.komnibus.core.model.PanelBox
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

        val mlEnabled = runCatching { preferencesRepository.preferences.first().smartPanelMlEnabled }.getOrDefault(true)
        val mlActive = mlEnabled && mlDetector.isModelInstalled

        // 1. SQLite cache hit (respects ML toggle and auto-upgrades legacy pre-v4.1 neural cache entries)
        panelCacheDao.getPanels(cacheKey, pageIndex)
            ?.takeIf { cached ->
                cached.panels.isNotEmpty() && when {
                    cached.detectorVersion == "sidecar-v1" -> true
                    mlActive -> cached.detectorVersion.startsWith("onnx-yolo13n-v4.1")
                    else -> cached.detectorVersion.startsWith("cv-v3") || cached.detectorVersion == "fallback-quadrant"
                }
            }
            ?.let { return@withContext it.panels }

        val isDoubleSpread = bitmap.width > bitmap.height * 1.15f

        // 2. Sidecar JSON override
        loadSidecarPanels(entryId, pageIndex, isRtl, isDoubleSpread)?.let { sidecarPanels ->
            cachePanels(cacheKey, pageIndex, sidecarPanels, "sidecar-v1")
            return@withContext sidecarPanels
        }

        // 3. Primary Neural Comic Panel + Speech-Bubble Detector + Hybrid Pixel-Gutter CV Refinement
        if (mlActive) {
            val rawMl = mlDetector.detectRaw(bitmap)
            if (rawMl != null && rawMl.first.isNotEmpty()) {
                val (rawPanels, avgConf) = rawMl
                val refined = refineWithPixels(bitmap, rawPanels)
                val squared = ClassicCvPanelDetector.squareAndAlignBoxes(refined)
                val ordered = PanelOrderSorter.sort(squared, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
                val isSingleFullSplash = ordered.size == 1 &&
                    (ordered[0].width * ordered[0].height) >= 0.65f
                if (ordered.size >= 2 || pageIndex == 0 || isSingleFullSplash) {
                    val resultToStore = if (pageIndex == 0 && ordered.size == 1) {
                        PanelDetectionResult(
                            panels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = avgConf)),
                            confidence = avgConf,
                            detectorId = "onnx-yolo13n-v4.1-cover",
                        )
                    } else {
                        PanelDetectionResult(
                            panels = ordered,
                            confidence = avgConf,
                            detectorId = "onnx-yolo13n-v4.1",
                        )
                    }
                    cachePanels(cacheKey, pageIndex, resultToStore.panels, resultToStore.detectorId)
                    return@withContext resultToStore.panels
                }
            }
        }

        // 4. Fast Pure-Kotlin CV Fallback (cv-v3) if ONNX is disabled or returns no panels
        val softwareBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val scaled = downscaleForAnalysis(softwareBmp, maxEdge = 720)
        if (softwareBmp !== bitmap && softwareBmp !== scaled) {
            softwareBmp.recycle()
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

        val isSplashOrCover = pageIndex == 0 && cvResult.panels.size < 2
        val finalResult = when {
            cvResult.confidence >= 0.7f && cvResult.panels.size >= 2 -> cvResult
            isSplashOrCover -> PanelDetectionResult(
                panels = listOf(PanelBox(0f, 0f, 1f, 1f, orderIndex = 0, confidence = 0.9f)),
                confidence = 0.9f,
                detectorId = "cv-v3-cover",
            )
            else -> PanelDetectionResult(
                panels = PanelOrderSorter.fallbackQuadrants(bitmap.width > bitmap.height * 1.15f, isRtl),
                confidence = 0.5f,
                detectorId = "fallback-quadrant",
            )
        }

        cachePanels(cacheKey, pageIndex, finalResult.panels, finalResult.detectorId)
        finalResult.panels
    }

    private fun refineWithPixels(bitmap: Bitmap, rawPanels: List<PanelBox>): List<PanelBox> {
        val softwareBmp = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val scaled = downscaleForAnalysis(softwareBmp, maxEdge = 480)
        if (softwareBmp !== bitmap && softwareBmp !== scaled) {
            softwareBmp.recycle()
        }
        return try {
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            ClassicCvPanelDetector.refineMlPanelsWithPixels(
                pixels = pixels,
                width = scaled.width,
                height = scaled.height,
                mlPanels = rawPanels,
            )
        } catch (_: Throwable) {
            rawPanels
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun loadSidecarPanels(
        entryId: String,
        pageIndex: Int,
        isRtl: Boolean,
        isDoubleSpread: Boolean,
    ): List<PanelBox>? {
        val safeId = entryId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(sidecarDir, "$safeId.json")
        if (!file.exists()) return null
        return runCatching {
            val map = json.decodeFromString<SidecarPanelMap>(file.readText())
            map.pages[pageIndex]?.takeIf { it.isNotEmpty() }?.let {
                PanelOrderSorter.sort(it, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
            }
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
