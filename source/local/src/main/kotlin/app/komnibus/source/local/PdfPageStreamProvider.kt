package app.komnibus.source.local

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders `.pdf` comic pages using Android's native C++ PDFium engine ([PdfRenderer]).
 */
object PdfPageStreamProvider {

    private const val MAX_RENDER_EDGE_PX = 2400
    private val pdfLock = Any()

    fun listPages(pdfFile: File): List<PageSource> = synchronized(pdfLock) {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                (0 until renderer.pageCount).map { idx ->
                    PageSource(
                        index = idx,
                        archiveEntryPath = "${pdfFile.absolutePath}::pdf:$idx",
                    )
                }
            }
        }
    }

    fun renderPage(pdfFile: File, pageIndex: Int): ImageStream = synchronized(pdfLock) {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                require(pageIndex in 0 until renderer.pageCount) {
                    "PDF page index $pageIndex out of bounds (count=${renderer.pageCount})"
                }
                renderer.openPage(pageIndex).use { page ->
                    val targetScale = min(
                        2.5f,
                        MAX_RENDER_EDGE_PX.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1),
                    )
                    val width = (page.width * targetScale).roundToInt().coerceAtLeast(1)
                    val height = (page.height * targetScale).roundToInt().coerceAtLeast(1)

                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        val bytes = out.toByteArray()
                        ImageStream(
                            stream = ByteArrayInputStream(bytes),
                            mimeType = "image/jpeg",
                            contentLength = bytes.size.toLong(),
                        )
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
    }
}
