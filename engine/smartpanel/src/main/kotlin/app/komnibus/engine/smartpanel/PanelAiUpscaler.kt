package app.komnibus.engine.smartpanel

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import app.komnibus.core.model.PanelBox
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
import kotlin.math.roundToInt

/**
 * Pure-Kotlin planning and tensor conversion helpers for [PanelAiUpscaler].
 * Directly unit-testable on the JVM without Android Bitmap or ONNX Runtime.
 */
object PanelUpscalePlanner {

    data class CropRegion(
        val leftPx: Int,
        val topPx: Int,
        val widthPx: Int,
        val heightPx: Int,
        val inputWidth: Int,
        val inputHeight: Int,
    )

    fun planCrop(
        srcWidth: Int,
        srcHeight: Int,
        box: PanelBox,
        skipIfMaxEdgeAtLeast: Int = 1200,
        maxInputEdge: Int = 448,
    ): CropRegion? {
        if (srcWidth < 32 || srcHeight < 32) return null
        val l = (box.left * srcWidth).toInt().coerceIn(0, srcWidth - 1)
        val t = (box.top * srcHeight).toInt().coerceIn(0, srcHeight - 1)
        val r = (box.right * srcWidth).toInt().coerceIn(l + 1, srcWidth)
        val b = (box.bottom * srcHeight).toInt().coerceIn(t + 1, srcHeight)
        val cw = r - l
        val ch = b - t
        if (cw < 32 || ch < 32) return null
        val maxEdge = maxOf(cw, ch)
        if (maxEdge >= skipIfMaxEdgeAtLeast) return null

        val (inW, inH) = if (maxEdge > maxInputEdge) {
            val scale = maxInputEdge.toFloat() / maxEdge.toFloat()
            (cw * scale).roundToInt().coerceAtLeast(32) to (ch * scale).roundToInt().coerceAtLeast(32)
        } else {
            cw to ch
        }
        return CropRegion(
            leftPx = l,
            topPx = t,
            widthPx = cw,
            heightPx = ch,
            inputWidth = inW,
            inputHeight = inH,
        )
    }

    fun bitmapPixelsToNchwFloat(pixels: IntArray, width: Int, height: Int): FloatArray {
        val plane = width * height
        val out = FloatArray(3 * plane)
        val inv = 1f / 255f
        for (i in 0 until plane) {
            val p = pixels[i]
            out[i] = ((p shr 16) and 0xFF) * inv
            out[plane + i] = ((p shr 8) and 0xFF) * inv
            out[2 * plane + i] = (p and 0xFF) * inv
        }
        return out
    }

    fun nchwFloatToArgbPixels(nchw: FloatArray, width: Int, height: Int): IntArray {
        val plane = width * height
        val out = IntArray(plane)
        for (i in 0 until plane) {
            val r = (nchw[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            val g = (nchw[plane + i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            val b = (nchw[2 * plane + i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }
}

/**
 * Optional, opt-in ONNX Runtime super-resolution upscaler for zoomed comic panels.
 * - Zero APK bloat: user downloads the verified 2.4 MB BSD-3-Clause `RealESR-AnimeVideo-v3`
 *   `.onnx` model on demand (or supplies any custom 2×/4× NCHW `.onnx` super-res URL).
 * - Automatically skips panels that are already native HD (`maxEdge >= 1200px`).
 * - Caches upscaled panel bitmaps in a bounded 24 MB LRU cache for instant revisits & prefetch.
 */
@Singleton
class PanelAiUpscaler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val modelDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val modelFile: File
        get() = File(modelDir, "panel_upscaler.onnx")

    private val sessionMutex = Mutex()
    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var cachedInputName: String = "input"

    private val panelCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private val _status = MutableStateFlow(computeInstalledStatusLightweight())
    val status: StateFlow<MlModelStatus> = _status.asStateFlow()

    val isModelInstalled: Boolean
        get() = modelFile.exists() && modelFile.length() > 1024L

    fun clearCache() {
        panelCache.evictAll()
    }

    suspend fun downloadModel(
        url: String = DEFAULT_MODEL_URL,
        expectedSha256: String? = DEFAULT_MODEL_SHA256,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            val err = IllegalArgumentException("Model URL must start with https:// or http://")
            _status.value = MlModelStatus.Error(err.message ?: "Invalid URL")
            return@withContext Result.failure(err)
        }
        _status.value = MlModelStatus.Downloading(0f)
        val tmpFile = File(modelDir, "panel_upscaler.onnx.tmp.${System.nanoTime()}")
        runCatching {
            val request = Request.Builder().url(cleanUrl).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} downloading upscaler model")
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
                                error("Upscaler model exceeds 100 MB safety limit")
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
                    error("SHA-256 mismatch for upscaler model")
                }

                val env = OrtEnvironment.getEnvironment()
                OrtSession.SessionOptions().use { opts ->
                    env.createSession(tmpFile.absolutePath, opts).use { /* validate loadable */ }
                }

                sessionMutex.withLock {
                    closeSessionLocked()
                    if (modelFile.exists()) modelFile.delete()
                    if (!tmpFile.renameTo(modelFile)) {
                        tmpFile.copyTo(modelFile, overwrite = true)
                        tmpFile.delete()
                    }
                    panelCache.evictAll()
                }
                _status.value = MlModelStatus.Installed(modelFile.length(), shaHex.take(12))
            }
        }.onFailure { err ->
            runCatching { tmpFile.delete() }
            _status.value = MlModelStatus.Error(err.message ?: "Upscaler download failed")
        }
    }

    suspend fun deleteModel() = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            closeSessionLocked()
            runCatching { modelFile.delete() }
            panelCache.evictAll()
        }
        _status.value = MlModelStatus.NotInstalled
    }

    suspend fun upscalePanel(
        cacheKey: String,
        sourceBitmap: Bitmap,
        panelBox: PanelBox,
    ): Bitmap? = withContext(Dispatchers.Default) {
        panelCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        if (!isModelInstalled) return@withContext null

        val plan = PanelUpscalePlanner.planCrop(
            srcWidth = sourceBitmap.width,
            srcHeight = sourceBitmap.height,
            box = panelBox,
        ) ?: return@withContext null

        val softwareSource = if (sourceBitmap.config == Bitmap.Config.HARDWARE) {
            sourceBitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            sourceBitmap
        }
        val cropped = runCatching {
            Bitmap.createBitmap(softwareSource, plan.leftPx, plan.topPx, plan.widthPx, plan.heightPx)
        }.getOrNull() ?: run {
            if (softwareSource !== sourceBitmap) softwareSource.recycle()
            return@withContext null
        }
        if (softwareSource !== sourceBitmap) softwareSource.recycle()

        val inputBmp = if (cropped.width != plan.inputWidth || cropped.height != plan.inputHeight) {
            Bitmap.createScaledBitmap(cropped, plan.inputWidth, plan.inputHeight, true).also {
                if (it !== cropped) cropped.recycle()
            }
        } else {
            cropped
        }

        val pixels = IntArray(inputBmp.width * inputBmp.height)
        inputBmp.getPixels(pixels, 0, inputBmp.width, 0, 0, inputBmp.width, inputBmp.height)
        val inW = inputBmp.width
        val inH = inputBmp.height
        inputBmp.recycle()

        val nchw = PanelUpscalePlanner.bitmapPixelsToNchwFloat(pixels, inW, inH)

        val result = sessionMutex.withLock {
            runCatching {
                val (env, session) = ensureSessionLocked() ?: return@runCatching null
                val shape = longArrayOf(1L, 3L, inH.toLong(), inW.toLong())
                OnnxTensor.createTensor(env, FloatBuffer.wrap(nchw), shape).use { inputTensor ->
                    session.run(mapOf(cachedInputName to inputTensor)).use { outputs ->
                        val outTensor = outputs.get(0) as? OnnxTensor ?: return@use null
                        val outShape = outTensor.info.shape
                        if (outShape.size != 4 || outShape[1] != 3L) return@use null
                        val outH = outShape[2].toInt()
                        val outW = outShape[3].toInt()
                        if (outW <= 0 || outH <= 0 || outW > 4096 || outH > 4096) return@use null
                        val buf = outTensor.floatBuffer
                        val outFloats = FloatArray(buf.remaining())
                        buf.get(outFloats)
                        val argb = PanelUpscalePlanner.nchwFloatToArgbPixels(outFloats, outW, outH)
                        Bitmap.createBitmap(argb, outW, outH, Bitmap.Config.ARGB_8888)
                    }
                }
            }.getOrNull()
        }

        if (result != null) {
            panelCache.put(cacheKey, result)
        }
        result
    }

    private fun ensureSessionLocked(): Pair<OrtEnvironment, OrtSession>? {
        val existingEnv = ortEnv
        val existingSession = ortSession
        if (existingEnv != null && existingSession != null) {
            return existingEnv to existingSession
        }
        if (!isModelInstalled) return null
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val session = env.createSession(modelFile.absolutePath, opts)
        cachedInputName = session.inputNames.firstOrNull() ?: "input"
        ortEnv = env
        ortSession = session
        return env to session
    }

    private fun closeSessionLocked() {
        runCatching { ortSession?.close() }
        ortSession = null
        ortEnv = null
    }

    private fun computeInstalledStatusLightweight(): MlModelStatus {
        val file = modelFile
        return if (file.exists() && file.length() > 1024L) {
            MlModelStatus.Installed(file.length(), "installed")
        } else {
            MlModelStatus.NotInstalled
        }
    }

    companion object {
        const val DEFAULT_MODEL_NAME = "RealESR-AnimeVideo-v3 (2.4 MB)"
        const val DEFAULT_MODEL_URL =
            "https://huggingface.co/universonic/RealESRGAN/resolve/main/realesr-animevideov3_fp32.onnx"
        const val DEFAULT_MODEL_SHA256 =
            "0a25cdd3cdfded5566850fe9d9dcb5e08335fbf2e7bb0da73adbb12b020c7ba2"
    }
}
