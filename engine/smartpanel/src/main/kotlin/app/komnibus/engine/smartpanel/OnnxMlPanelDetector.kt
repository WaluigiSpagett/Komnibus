package app.komnibus.engine.smartpanel

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface MlModelStatus {
    data object NotInstalled : MlModelStatus
    data class Downloading(val progressFraction: Float) : MlModelStatus
    data class Installed(val fileSizeBytes: Long, val sha256Prefix: String) : MlModelStatus
    data class Error(val message: String) : MlModelStatus
}

/**
 * Optional downloadable ONNX Runtime Mobile comic-panel detector.
 * - Zero memory footprint until the user installs an `.onnx` model and enables ML mode.
 * - Supports standard YOLOv8 / YOLOv11 comic-panel detection ONNX models (NCHW float32 input).
 * - Downloads atomically with progress reporting and optional SHA-256 verification.
 */
@Singleton
class DefaultMlPanelDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) : OptionalMlPanelDetector {

    private val modelDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val modelFile: File
        get() = File(modelDir, "comic_panel_detector.onnx")

    private val bundledModelFile: File
        get() = File(modelDir, "bundled_yolo13n_v1.onnx")

    private val sessionMutex = Mutex()
    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var cachedInputName: String = "images"
    private var cachedInputSize: Int = 640

    private val _status = MutableStateFlow<MlModelStatus>(computeInstalledStatusLightweight())
    val status: StateFlow<MlModelStatus> = _status.asStateFlow()

    override val isModelInstalled: Boolean
        get() = (modelFile.exists() && modelFile.length() > 1024L) ||
            (bundledModelFile.exists() && bundledModelFile.length() > 1024L) ||
            hasBundledAsset()

    private fun hasBundledAsset(): Boolean = runCatching {
        context.assets.list("models")?.contains("comic_panel_detector.onnx") == true
    }.getOrDefault(false)

    private fun resolveActiveModelFile(): File? {
        if (modelFile.exists() && modelFile.length() > 1024L) return modelFile
        val bundled = bundledModelFile
        if (bundled.exists() && bundled.length() > 1024L) return bundled
        return runCatching {
            val tmp = File(modelDir, "bundled_yolo13n_v1.onnx.tmp.${System.nanoTime()}")
            context.assets.open(BUNDLED_ASSET_PATH).use { input ->
                tmp.outputStream().use { out -> input.copyTo(out) }
            }
            if (!tmp.renameTo(bundled)) {
                tmp.copyTo(bundled, overwrite = true)
                tmp.delete()
            }
            bundled.takeIf { it.exists() && it.length() > 1024L }
        }.getOrNull()
    }

    fun refreshStatus() {
        _status.value = computeInstalledStatusLightweight()
    }

    suspend fun downloadModel(
        url: String,
        expectedSha256: String? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            val err = IllegalArgumentException("Model URL must start with https:// or http://")
            _status.value = MlModelStatus.Error(err.message ?: "Invalid URL")
            return@withContext Result.failure(err)
        }
        _status.value = MlModelStatus.Downloading(0f)
        val tmpFile = File(modelDir, "comic_panel_detector.onnx.tmp")
        runCatching {
            val request = Request.Builder().url(cleanUrl).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} downloading ONNX model")
                }
                val body = response.body ?: error("Empty response body")
                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L

                tmpFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            downloaded += read
                            if (downloaded > 100L * 1024L * 1024L) {
                                error("ONNX model exceeds 100 MB safety limit")
                            }
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            if (totalBytes > 0L) {
                                _status.value = MlModelStatus.Downloading(
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f),
                                )
                            }
                        }
                    }
                }

                if (downloaded < 1024L) {
                    error("Downloaded file is too small to be a valid ONNX model")
                }

                val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!expectedSha256.isNullOrBlank() && !shaHex.equals(expectedSha256.trim(), ignoreCase = true)) {
                    error("SHA-256 mismatch for ONNX model")
                }

                // Validate that ONNX Runtime can load the downloaded file before committing it
                val env = OrtEnvironment.getEnvironment()
                OrtSession.SessionOptions().use { opts ->
                    env.createSession(tmpFile.absolutePath, opts).use { /* valid */ }
                }

                sessionMutex.withLock {
                    closeSessionLocked()
                    if (modelFile.exists()) modelFile.delete()
                    if (!tmpFile.renameTo(modelFile)) {
                        tmpFile.copyTo(modelFile, overwrite = true)
                        tmpFile.delete()
                    }
                }
                _status.value = MlModelStatus.Installed(
                    fileSizeBytes = modelFile.length(),
                    sha256Prefix = shaHex.take(12),
                )
            }
        }.onFailure { err ->
            tmpFile.delete()
            _status.value = MlModelStatus.Error(err.message ?: "Failed to install ONNX model")
        }
    }

    suspend fun deleteModel() = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            closeSessionLocked()
            if (modelFile.exists()) modelFile.delete()
        }
        _status.value = computeInstalledStatusLightweight()
    }

    override suspend fun detect(bitmap: Bitmap, isRtl: Boolean): PanelDetectionResult? =
        withContext(Dispatchers.Default) {
            val isDoubleSpread = bitmap.width > bitmap.height * 1.15f
            val (rawPanels, avgConf) = detectRaw(bitmap, isDoubleSpread = isDoubleSpread) ?: return@withContext null
            val squared = ClassicCvPanelDetector.squareAndAlignBoxes(rawPanels)
            val cleaned = OnnxYoloPanelPostProcessor.deduplicateAndUnwrap(squared, isDoubleSpread = isDoubleSpread)
            val ordered = PanelOrderSorter.sort(cleaned, isRtl = isRtl, isDoubleSpread = isDoubleSpread)
            PanelDetectionResult(
                panels = ordered,
                confidence = avgConf,
                detectorId = "onnx-yolo13n-v4",
            )
        }

    suspend fun detectRaw(
        bitmap: Bitmap,
        isDoubleSpread: Boolean = bitmap.width > bitmap.height * 1.15f,
    ): Pair<List<app.komnibus.core.model.PanelBox>, Float>? =
        detectRawWithMetadata(bitmap, isDoubleSpread = isDoubleSpread)?.let { it.panels to it.avgConfidence }

    suspend fun detectRawWithMetadata(
        bitmap: Bitmap,
        isDoubleSpread: Boolean = bitmap.width > bitmap.height * 1.15f,
    ): RawMlDetection? =
        withContext(Dispatchers.Default) {
            if (!isModelInstalled) return@withContext null
            sessionMutex.withLock {
                runCatching {
                    val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
                    val session = ortSession ?: createSessionLocked(env)
                    val inputSize = cachedInputSize
                    val transform = LetterboxTransform.compute(bitmap.width, bitmap.height, inputSize)
                    val inputBuffer = bitmapToLetterboxNchwFloatBuffer(bitmap, transform)
                    val shape = longArrayOf(1, 3, inputSize.toLong(), inputSize.toLong())

                    OnnxTensor.createTensor(env, inputBuffer, shape).use { inputTensor ->
                        session.run(mapOf(cachedInputName to inputTensor)).use { results ->
                            val rawOutput = results.firstOrNull()?.value?.value ?: return@runCatching null
                            val matrix = extractFirstBatchMatrix(rawOutput) ?: return@runCatching null
                            OnnxYoloPanelPostProcessor.decodeRawDetections(
                                matrix = matrix,
                                transform = transform,
                                isDoubleSpread = isDoubleSpread,
                            )
                        }
                    }
                }.getOrNull()
            }
        }

    private fun createSessionLocked(env: OrtEnvironment): OrtSession {
        val activeFile = resolveActiveModelFile() ?: error("No ONNX panel detector model available")
        val session = OrtSession.SessionOptions().use { opts ->
            opts.setIntraOpNumThreads(2)
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            env.createSession(activeFile.absolutePath, opts)
        }
        ortSession = session
        session.inputInfo.entries.firstOrNull()?.let { (name, info) ->
            cachedInputName = name
            val tensorInfo = info.info as? TensorInfo
            val shape = tensorInfo?.shape
            if (shape != null && shape.size == 4 && shape[2] > 64 && shape[2] <= 1280) {
                cachedInputSize = shape[2].toInt()
            }
        }
        return session
    }

    private fun closeSessionLocked() {
        runCatching { ortSession?.close() }
        ortSession = null
    }

    private fun computeInstalledStatusLightweight(): MlModelStatus {
        if (modelFile.exists() && modelFile.length() > 1024L) {
            return MlModelStatus.Installed(fileSizeBytes = modelFile.length(), sha256Prefix = "custom")
        }
        if (bundledModelFile.exists() && bundledModelFile.length() > 1024L) {
            return MlModelStatus.Installed(fileSizeBytes = bundledModelFile.length(), sha256Prefix = "bundled-yolo13n")
        }
        if (hasBundledAsset()) {
            val size = runCatching { context.assets.openFd(BUNDLED_ASSET_PATH).use { it.length } }.getOrDefault(9_800_000L)
            return MlModelStatus.Installed(fileSizeBytes = size, sha256Prefix = "bundled-yolo13n")
        }
        return MlModelStatus.NotInstalled
    }

    private fun bitmapToLetterboxNchwFloatBuffer(
        source: Bitmap,
        t: LetterboxTransform,
    ): FloatBuffer {
        val safeSrc = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val size = t.inputSize
        val letterboxed = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(letterboxed)
        canvas.drawColor(Color.rgb(114, 114, 114))
        val destW = safeSrc.width * t.scale
        val destH = safeSrc.height * t.scale
        val dstRect = RectF(t.padX, t.padY, t.padX + destW, t.padY + destH)
        canvas.drawBitmap(safeSrc, null, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
        if (safeSrc !== source) safeSrc.recycle()

        val pixels = IntArray(size * size)
        letterboxed.getPixels(pixels, 0, size, 0, 0, size, size)
        letterboxed.recycle()

        val planeSize = size * size
        val data = FloatArray(3 * planeSize)
        val inv255 = 1f / 255f
        for (i in 0 until planeSize) {
            val px = pixels[i]
            data[i] = ((px shr 16) and 0xFF) * inv255
            data[planeSize + i] = ((px shr 8) and 0xFF) * inv255
            data[2 * planeSize + i] = (px and 0xFF) * inv255
        }
        return FloatBuffer.wrap(data)
    }

    @Suppress("UNCHECKED_CAST")
    private fun extractFirstBatchMatrix(raw: Any): Array<FloatArray>? = when (raw) {
        is Array<*> -> when (val first = raw.firstOrNull()) {
            is Array<*> -> first as? Array<FloatArray>
            is FloatArray -> raw as? Array<FloatArray>
            else -> null
        }
        else -> null
    }

    companion object {
        private const val BUNDLED_ASSET_PATH = "models/comic_panel_detector.onnx"
    }
}
