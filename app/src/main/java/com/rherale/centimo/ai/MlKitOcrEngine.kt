package com.rherale.centimo.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

class MlKitOcrEngine {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognizeFile(imageFile: File): String = withContext(Dispatchers.Default) {
        val bitmap = decodeOrientedBitmap(imageFile, maxDimension = 4200)
            ?: return@withContext ""
        try {
            recognizeBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(inputImage).await()
        val boxes = mutableListOf<OcrBox>()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val rect = line.boundingBox
                val txt = line.text.trim()
                if (txt.isNotEmpty() && rect != null) {
                    boxes.add(OcrBox(txt, rect.left, rect.top, rect.right, rect.bottom))
                }
            }
        }
        if (boxes.isNotEmpty()) {
            SpatialReceiptLayoutReconstructor.reconstruct(boxes)
        } else {
            result.text
        }
    }

    suspend fun prepareVisionJpeg(imageFile: File, maxLongSide: Int = 1600): ByteArray =
        withContext(Dispatchers.IO) {
            val bitmap = decodeOrientedBitmap(imageFile, maxDimension = maxLongSide)
                ?: return@withContext imageFile.readBytes()
            try {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                out.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }

    companion object {
        // ponytail: shared EXIF-aware bitmap decoder reused by both ML Kit and PaddleOCR
        internal fun decodeOrientedBitmap(file: File, maxDimension: Int): Bitmap? {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            var sampleSize = 1
            val maxSide = maxOf(rawW, rawH)
            while (maxSide / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

            val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
            val orientation = exif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            ) ?: ExifInterface.ORIENTATION_NORMAL

            val rotationDegrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }

            val currentMax = maxOf(decoded.width, decoded.height)
            val scale = if (currentMax > maxDimension) maxDimension.toFloat() / currentMax else 1f

            if (rotationDegrees == 0f && scale == 1f) return decoded

            val matrix = Matrix().apply {
                if (scale != 1f) postScale(scale, scale)
                if (rotationDegrees != 0f) postRotate(rotationDegrees)
            }
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (transformed !== decoded) decoded.recycle()
            return transformed
        }
    }
}
