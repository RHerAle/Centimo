package com.rherale.centimo.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalShareExporter(private val context: Context) {

    private val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }

    suspend fun generateExcelFile(
        receipts: List<Receipt>,
        nutritionByKey: Map<String, ProductNutrition> = emptyMap()
    ): File = withContext(Dispatchers.IO) {
        val outFile = File(exportsDir, "Centimo_Gastos.xlsx")
        FileOutputStream(outFile).use { fos ->
            ExcelExporter.writeWorkbook(receipts, fos, nutritionByKey)
        }
        outFile
    }

    suspend fun writeExcelToUri(
        receipts: List<Receipt>,
        destinationUri: Uri,
        nutritionByKey: Map<String, ProductNutrition> = emptyMap()
    ) =
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(destinationUri)?.use { os ->
                ExcelExporter.writeWorkbook(receipts, os, nutritionByKey)
            } ?: throw IllegalStateException("No se pudo escribir el archivo Excel")
        }

    suspend fun generateBackupZip(
        receipts: List<Receipt>,
        nutritionByKey: Map<String, ProductNutrition> = emptyMap()
    ): File = withContext(Dispatchers.IO) {
        val excelFile = generateExcelFile(receipts, nutritionByKey)
        val zipFile = File(exportsDir, "Centimo_Backup_Drive.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("Centimo_Gastos.xlsx"))
            excelFile.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()

            for (r in receipts) {
                val img = File(r.imagePath)
                if (img.exists()) {
                    val safeMerchant = r.merchantName.replace(Regex("""[^A-Za-z0-9_-]"""), "_")
                    val datePart = r.dateIso.ifBlank { "sin_fecha" }
                    val name = "Fotos_Facturas/${datePart}_${safeMerchant}_${r.id}.jpg"
                    zos.putNextEntry(ZipEntry(name))
                    img.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
        zipFile
    }

    fun buildShareFileIntent(file: File, mimeType: String, chooserTitle: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle)
    }

    companion object {
        const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        const val MIME_ZIP = "application/zip"
    }
}
