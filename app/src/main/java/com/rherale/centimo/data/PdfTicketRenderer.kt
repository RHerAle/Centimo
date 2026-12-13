package com.rherale.centimo.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Renderiza tickets digitales PDF (Mercadona, Lidl Plus, Consum, Carrefour, El Corte Inglés)
 * a una imagen JPEG vertical nítida usando Android PdfRenderer nativo, calculando el SHA-256
 * sobre el PDF original para evitar duplicados.
 */
class PdfTicketRenderer(private val context: Context) {

    private val receiptsDir = File(context.filesDir, "receipts").apply { mkdirs() }

    fun isPdfUri(uri: Uri): Boolean {
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        if ("pdf" in mime) return true
        if (uri.toString().lowercase().endsWith(".pdf")) return true
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 && String(header, Charsets.US_ASCII) == "%PDF"
            } ?: false
        }.getOrDefault(false)
    }

    suspend fun renderPdfUriToManagedJpeg(uri: Uri): Pair<File, String> = withContext(Dispatchers.IO) {
        val tempPdf = File(context.cacheDir, "ticket_tmp_${UUID.randomUUID()}.pdf")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        digest.update(buf, 0, read)
                        fos.write(buf, 0, read)
                    }
                }
            } ?: throw IllegalStateException("No se pudo abrir el archivo PDF seleccionado.")

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val outFile = File(receiptsDir, "pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            renderFileToJpeg(tempPdf, outFile)
            outFile to sha256
        } finally {
            tempPdf.delete()
        }
    }

    private fun renderFileToJpeg(pdfFile: File, outJpeg: File) {
        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderedPages = mutableListOf<Bitmap>()
        try {
            PdfRenderer(pfd).use { renderer ->
                val maxPages = renderer.pageCount.coerceAtMost(4)
                if (maxPages <= 0) {
                    throw IllegalStateException("El archivo PDF no contiene páginas legibles.")
                }
                val targetWidth = 1400
                for (i in 0 until maxPages) {
                    renderer.openPage(i).use { page ->
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val targetHeight = (targetWidth * aspect).roundToInt().coerceIn(200, 3200)
                        val pageBmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        pageBmp.eraseColor(Color.WHITE)
                        page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        renderedPages += pageBmp
                    }
                }
            }

            val totalHeight = renderedPages.sumOf { it.height }.coerceAtMost(9600)
            val stitched = Bitmap.createBitmap(1400, totalHeight, Bitmap.Config.ARGB_8888)
            stitched.eraseColor(Color.WHITE)
            val canvas = Canvas(stitched)
            var currentY = 0f
            for (bmp in renderedPages) {
                if (currentY + bmp.height > totalHeight) break
                canvas.drawBitmap(bmp, 0f, currentY, null)
                currentY += bmp.height
            }

            FileOutputStream(outJpeg).use { fos ->
                stitched.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            stitched.recycle()
        } finally {
            renderedPages.forEach { if (!it.isRecycled) it.recycle() }
            runCatching { pfd.close() }
        }
    }
}
