package com.rherale.centimo.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Motor OCR local de Capa 2 basado en PaddleOCR (PP-OCRv4 Detector DBNet + PP-OCRv5 Latin Recognizer)
 * ejecutado 100% en local mediante ONNX Runtime, integrado directamente en el APK.
 *
 * Se activa automáticamente cuando ML Kit (Capa 1) deja descuadre aritmético o pocos productos
 * (tickets arrugados, doblados o térmicos de bajo contraste) y también en el Benchmark de Ajustes.
 */
class PaddleOcrEngine(private val context: Context) {

    data class DetectedBox(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val score: Float
    )

    data class CtcDecodeResult(
        val text: String,
        val confidence: Float
    )

    private val mutex = Mutex()
    private var ortEnv: OrtEnvironment? = null
    private var detSession: OrtSession? = null
    private var recSession: OrtSession? = null
    private var charTable: List<String> = emptyList()

    var activeExecutionProvider: String = "Sin inicializar"
        private set

    val isBundledAvailable: Boolean by lazy {
        runCatching {
            val files = context.assets.list(ASSET_DIR)?.toSet().orEmpty()
            DET_FILE in files && REC_FILE in files && DICT_FILE in files
        }.getOrDefault(false)
    }

    suspend fun recognizeFile(imageFile: File): String = withContext(Dispatchers.Default) {
        val bitmap = decodeOrientedBitmap(imageFile, maxDimension = 2200) ?: return@withContext ""
        try {
            // Evitamos estirar contraste de forma agresiva: en tickets bien iluminados
            // recortaba trazos finos (r, i, o, z) y generaba erratas ortográficas.
            recognizeBitmap(bitmap, enhanceContrast = false)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun recognizeBitmap(
        source: Bitmap,
        enhanceContrast: Boolean = false
    ): String = withContext(Dispatchers.Default) {
        mutex.withLock {
            ensureInitialized()
            val env = ortEnv ?: return@withContext ""
            val det = detSession ?: return@withContext ""
            val rec = recSession ?: return@withContext ""

            val working = if (enhanceContrast) enhanceThermalContrast(source) else source
            try {
                HardwareBoostController.withHighPerformanceBoost(context) {
                    val boxes = detectTextBoxes(env, det, working)
                    if (boxes.isEmpty()) return@withHighPerformanceBoost ""

                    val capped = boxes.take(MAX_BOXES_PER_RECEIPT)
                    val ocrBoxes = recognizeCropsBatched(env, rec, working, capped)
                    if (ocrBoxes.isEmpty()) "" else SpatialReceiptLayoutReconstructor.reconstruct(ocrBoxes)
                }
            } finally {
                if (working !== source) working.recycle()
            }
        }
    }

    suspend fun release() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { detSession?.close() }
            runCatching { recSession?.close() }
            detSession = null
            recSession = null
        }
    }

    private fun ensureInitialized() {
        if (detSession != null && recSession != null && charTable.isNotEmpty()) return

        val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
        val modelDir = File(context.filesDir, ASSET_DIR).apply { mkdirs() }
        val detFile = ensureAssetExtracted(DET_FILE, File(modelDir, DET_FILE))
        val recFile = ensureAssetExtracted(REC_FILE, File(modelDir, REC_FILE))
        val dictLines = context.assets.open("$ASSET_DIR/$DICT_FILE").bufferedReader(Charsets.UTF_8).use {
            it.readLines()
        }
        charTable = loadLatinCharTable(dictLines)

        val threads = LiteRtLmReceiptEngine.optimalBigCoreThreads(Runtime.getRuntime().availableProcessors())
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setMemoryPatternOptimization(true)
        }
        val xnnOk = runCatching {
            opts.addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
        }.isSuccess
        val nativeTag = if (PaddleOcrNative.isAvailable) " + C++ NEON" else ""
        activeExecutionProvider = if (xnnOk) {
            "XNNPACK ARM64 (${threads}h)$nativeTag"
        } else {
            "CPU (${threads}h)$nativeTag"
        }
        detSession = env.createSession(detFile.absolutePath, opts)
        recSession = env.createSession(recFile.absolutePath, opts)
    }

    private fun ensureAssetExtracted(assetName: String, target: File): File {
        if (target.exists() && target.length() > 1024L) return target
        val tmp = File(target.parentFile, "$assetName.tmp")
        context.assets.open("$ASSET_DIR/$assetName").use { input ->
            tmp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
        return target
    }

    private fun detectTextBoxes(
        env: OrtEnvironment,
        session: OrtSession,
        bitmap: Bitmap
    ): List<DetectedBox> {
        val origW = bitmap.width
        val origH = bitmap.height
        val maxSide = max(origW, origH).toFloat()
        val scale = if (maxSide > DET_MAX_SIDE) DET_MAX_SIDE / maxSide else 1f
        val detW = ((origW * scale) / 32f).roundToInt().coerceAtLeast(1) * 32
        val detH = ((origH * scale) / 32f).roundToInt().coerceAtLeast(1) * 32

        val resized = if (detW == origW && detH == origH) bitmap else Bitmap.createScaledBitmap(bitmap, detW, detH, true)
        val pixels = IntArray(detW * detH)
        resized.getPixels(pixels, 0, detW, 0, 0, detW, detH)
        if (resized !== bitmap) resized.recycle()

        val planeSize = detW * detH
        val floatData = FloatArray(3 * planeSize)
        if (PaddleOcrNative.isAvailable) {
            PaddleOcrNative.nativePixelsToBgrNchw(
                pixels = pixels,
                width = detW,
                height = detH,
                meanB = 0.485f,
                meanG = 0.456f,
                meanR = 0.406f,
                invStdB = 1f / 0.229f,
                invStdG = 1f / 0.224f,
                invStdR = 1f / 0.225f,
                outTensor = floatData
            )
        } else {
            for (i in 0 until planeSize) {
                val px = pixels[i]
                val r = ((px ushr 16) and 0xFF) / 255f
                val g = ((px ushr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                // PaddleOCR DBNet normalization (BGR order)
                floatData[i] = (b - 0.485f) / 0.229f
                floatData[planeSize + i] = (g - 0.456f) / 0.224f
                floatData[2 * planeSize + i] = (r - 0.406f) / 0.225f
            }
        }

        val inputName = session.inputNames.first()
        val shape = longArrayOf(1L, 3L, detH.toLong(), detW.toLong())
        val probMap = FloatArray(planeSize)

        OnnxTensor.createTensor(env, FloatBuffer.wrap(floatData), shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val rawOut = result[0].value
                @Suppress("UNCHECKED_CAST")
                val batch = rawOut as? Array<Array<Array<FloatArray>>>
                if (batch != null && batch.isNotEmpty() && batch[0].isNotEmpty()) {
                    val map2d = batch[0][0]
                    val rows = min(detH, map2d.size)
                    for (y in 0 until rows) {
                        val row = map2d[y]
                        val cols = min(detW, row.size)
                        System.arraycopy(row, 0, probMap, y * detW, cols)
                    }
                }
            }
        }

        return extractBoxesFromProbMap(
            probMap = probMap,
            mapW = detW,
            mapH = detH,
            origW = origW,
            origH = origH
        )
    }

    private data class PreparedCrop(
        val box: DetectedBox,
        val scaledW: Int,
        val pixels: IntArray
    )

    /**
     * Reconocimiento por lotes agrupados por ancho (hasta 8 líneas por llamada ONNX):
     * reduce ~6× la sobrecarga JNI y aprovecha el paralelismo SIMD de XNNPACK.
     */
    private fun recognizeCropsBatched(
        env: OrtEnvironment,
        session: OrtSession,
        bitmap: Bitmap,
        boxes: List<DetectedBox>
    ): List<OcrBox> {
        val padX = 6
        val padY = 4
        val prepared = ArrayList<PreparedCrop>(boxes.size)
        for (box in boxes) {
            val left = (box.left - padX).coerceIn(0, bitmap.width - 1)
            val top = (box.top - padY).coerceIn(0, bitmap.height - 1)
            val right = (box.right + padX).coerceIn(left + 1, bitmap.width)
            val bottom = (box.bottom + padY).coerceIn(top + 1, bitmap.height)
            val cropW = right - left
            val cropH = bottom - top
            if (cropW < 3 || cropH < 3) continue

            val crop = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
            val scaledW = ceil(cropW.toDouble() * REC_IMG_HEIGHT / cropH.toDouble())
                .toInt()
                .coerceIn(REC_MIN_WIDTH, REC_MAX_WIDTH)
            val resized = Bitmap.createScaledBitmap(crop, scaledW, REC_IMG_HEIGHT, true)
            crop.recycle()

            val pixels = IntArray(scaledW * REC_IMG_HEIGHT)
            resized.getPixels(pixels, 0, scaledW, 0, 0, scaledW, REC_IMG_HEIGHT)
            resized.recycle()
            prepared.add(PreparedCrop(box, scaledW, pixels))
        }
        if (prepared.isEmpty()) return emptyList()

        // Ordenar por ancho minimiza el relleno derecho (padding = 0.0f) dentro de cada lote
        prepared.sortBy { it.scaledW }

        val inputName = session.inputNames.first()
        val outBoxes = mutableListOf<OcrBox>()
        var offset = 0
        while (offset < prepared.size) {
            val end = min(offset + REC_BATCH_SIZE, prepared.size)
            val batch = prepared.subList(offset, end)
            offset = end

            val batchCount = batch.size
            val batchW = batch.maxOf { it.scaledW }
            val planeSize = batchW * REC_IMG_HEIGHT
            val sampleStride = 3 * planeSize
            val floatData = FloatArray(batchCount * sampleStride) // 0.0f = padding estándar PaddleOCR

            for (b in 0 until batchCount) {
                val item = batch[b]
                val baseOff = b * sampleStride
                val w = item.scaledW
                val pxArr = item.pixels
                for (y in 0 until REC_IMG_HEIGHT) {
                    val srcRow = y * w
                    val dstRow = y * batchW
                    for (x in 0 until w) {
                        val px = pxArr[srcRow + x]
                        val r = ((px ushr 16) and 0xFF) / 255f
                        val g = ((px ushr 8) and 0xFF) / 255f
                        val bl = (px and 0xFF) / 255f
                        val idx = dstRow + x
                        floatData[baseOff + idx] = (bl - 0.5f) / 0.5f
                        floatData[baseOff + planeSize + idx] = (g - 0.5f) / 0.5f
                        floatData[baseOff + 2 * planeSize + idx] = (r - 0.5f) / 0.5f
                    }
                }
            }

            val shape = longArrayOf(batchCount.toLong(), 3L, REC_IMG_HEIGHT.toLong(), batchW.toLong())
            OnnxTensor.createTensor(env, FloatBuffer.wrap(floatData), shape).use { inputTensor ->
                session.run(mapOf(inputName to inputTensor)).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val seqBatch = result[0].value as? Array<Array<FloatArray>> ?: return@use
                    val count = min(batchCount, seqBatch.size)
                    for (b in 0 until count) {
                        val decoded = ctcDecode(seqBatch[b], charTable)
                        if (decoded.text.isNotBlank() && decoded.confidence >= REC_MIN_CONFIDENCE) {
                            val box = batch[b].box
                            outBoxes.add(
                                OcrBox(
                                    text = decoded.text.trim(),
                                    left = box.left,
                                    top = box.top,
                                    right = box.right,
                                    bottom = box.bottom
                                )
                            )
                        }
                    }
                }
            }
        }
        return outBoxes
    }

    private fun enhanceThermalContrast(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val contrast = 1.28f
        val offset = (-0.5f * contrast + 0.5f) * 255f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, offset,
                0f, contrast, 0f, 0f, offset,
                0f, 0f, contrast, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun decodeOrientedBitmap(file: File, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        val maxSide = max(rawW, rawH)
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

        val currentMax = max(decoded.width, decoded.height)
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

    companion object {
        const val ASSET_DIR = "paddleocr"
        const val DET_FILE = "det.onnx"
        const val REC_FILE = "rec_latin.onnx"
        const val DICT_FILE = "latin_dict.txt"

        private const val DET_MAX_SIDE = 1600f
        private const val DET_BIN_THRESH = 0.30f
        private const val DET_BOX_THRESH = 0.55f
        private const val DET_UNCLIP_RATIO = 1.6f
        private const val REC_IMG_HEIGHT = 48
        private const val REC_MIN_WIDTH = 32
        private const val REC_MAX_WIDTH = 960
        private const val REC_MIN_CONFIDENCE = 0.62f
        private const val REC_BATCH_SIZE = 8
        private const val MAX_BOXES_PER_RECEIPT = 220

        /**
         * Construye la tabla de caracteres estándar de PaddleOCR (`use_space_char = true`):
         * índice 0 = CTC blank, 1..N = diccionario UTF-8, N+1 = espacio `' '`.
         */
        fun loadLatinCharTable(dictLines: List<String>): List<String> {
            val table = ArrayList<String>(dictLines.size + 2)
            table.add("") // CTC blank (index 0)
            table.addAll(dictLines)
            if (!dictLines.contains(" ")) {
                table.add(" ")
            }
            return table
        }

        /**
         * Extrae cajas delimitadoras a partir del mapa de probabilidades DBNet [mapH x mapW]
         * usando componentes conexas (BFS 4-vecinos) y expansión `unclip` proporcional.
         */
        fun extractBoxesFromProbMap(
            probMap: FloatArray,
            mapW: Int,
            mapH: Int,
            origW: Int,
            origH: Int,
            binThresh: Float = DET_BIN_THRESH,
            boxThresh: Float = DET_BOX_THRESH,
            unclipRatio: Float = DET_UNCLIP_RATIO
        ): List<DetectedBox> {
            if (mapW <= 0 || mapH <= 0 || probMap.size < mapW * mapH) return emptyList()
            if (PaddleOcrNative.isAvailable) {
                val raw = runCatching {
                    PaddleOcrNative.nativeExtractDbBoxes(
                        probMap = probMap,
                        mapW = mapW,
                        mapH = mapH,
                        origW = origW,
                        origH = origH,
                        binThresh = binThresh,
                        boxThresh = boxThresh,
                        unclipRatio = unclipRatio
                    )
                }.getOrNull()
                if (raw != null) {
                    val count = raw.size / 5
                    val boxes = ArrayList<DetectedBox>(count)
                    var i = 0
                    while (i + 4 < raw.size) {
                        boxes.add(
                            DetectedBox(
                                left = raw[i].roundToInt(),
                                top = raw[i + 1].roundToInt(),
                                right = raw[i + 2].roundToInt(),
                                bottom = raw[i + 3].roundToInt(),
                                score = raw[i + 4]
                            )
                        )
                        i += 5
                    }
                    return boxes
                        .sortedWith(compareBy<DetectedBox> { it.top }.thenBy { it.left })
                        .take(MAX_BOXES_PER_RECEIPT)
                }
            }
            val visited = BooleanArray(mapW * mapH)
            val queue = IntArray(mapW * mapH)
            val boxes = mutableListOf<DetectedBox>()
            val scaleX = origW.toFloat() / mapW.toFloat()
            val scaleY = origH.toFloat() / mapH.toFloat()

            for (y in 0 until mapH) {
                val rowOff = y * mapW
                for (x in 0 until mapW) {
                    val startIdx = rowOff + x
                    if (visited[startIdx] || probMap[startIdx] < binThresh) continue

                    var head = 0
                    var tail = 0
                    queue[tail++] = startIdx
                    visited[startIdx] = true

                    var minX = x
                    var maxX = x
                    var minY = y
                    var maxY = y
                    var count = 0
                    var scoreSum = 0f

                    while (head < tail) {
                        val idx = queue[head++]
                        val cy = idx / mapW
                        val cx = idx - cy * mapW
                        count++
                        scoreSum += probMap[idx]
                        if (cx < minX) minX = cx
                        if (cx > maxX) maxX = cx
                        if (cy < minY) minY = cy
                        if (cy > maxY) maxY = cy

                        if (cx > 0) {
                            val n = idx - 1
                            if (!visited[n] && probMap[n] >= binThresh) {
                                visited[n] = true
                                queue[tail++] = n
                            }
                        }
                        if (cx + 1 < mapW) {
                            val n = idx + 1
                            if (!visited[n] && probMap[n] >= binThresh) {
                                visited[n] = true
                                queue[tail++] = n
                            }
                        }
                        if (cy > 0) {
                            val n = idx - mapW
                            if (!visited[n] && probMap[n] >= binThresh) {
                                visited[n] = true
                                queue[tail++] = n
                            }
                        }
                        if (cy + 1 < mapH) {
                            val n = idx + mapW
                            if (!visited[n] && probMap[n] >= binThresh) {
                                visited[n] = true
                                queue[tail++] = n
                            }
                        }
                    }

                    val boxW = maxX - minX + 1
                    val boxH = maxY - minY + 1
                    if (count < 8 || boxW < 4 || boxH < 3) continue
                    val meanScore = scoreSum / count
                    if (meanScore < boxThresh) continue

                    // Expansión DBNet unclip (compensa la contracción del polígono durante el entrenamiento)
                    val area = (boxW * boxH).toFloat()
                    val perimeter = 2f * (boxW + boxH)
                    val expand = (area * unclipRatio / perimeter).coerceIn(1f, max(boxH * 0.75f, 4f))
                    val expandX = expand * 1.15f
                    val expandY = expand * 0.85f

                    val oLeft = ((minX - expandX) * scaleX).roundToInt().coerceIn(0, origW - 1)
                    val oTop = ((minY - expandY) * scaleY).roundToInt().coerceIn(0, origH - 1)
                    val oRight = ((maxX + 1 + expandX) * scaleX).roundToInt().coerceIn(oLeft + 1, origW)
                    val oBottom = ((maxY + 1 + expandY) * scaleY).roundToInt().coerceIn(oTop + 1, origH)

                    if (oRight - oLeft >= 6 && oBottom - oTop >= 6) {
                        boxes.add(DetectedBox(oLeft, oTop, oRight, oBottom, meanScore))
                    }
                }
            }

            return boxes.sortedWith(compareBy<DetectedBox> { it.top }.thenBy { it.left })
        }

        /**
         * Decodificación CTC greedy sobre la matriz [seqLen x numClasses] de PP-OCRv5.
         * Acepta tanto probabilidades (ya softmax) como logits crudos.
         */
        fun ctcDecode(sequence: Array<FloatArray>, charTable: List<String>): CtcDecodeResult {
            if (sequence.isEmpty() || charTable.isEmpty()) return CtcDecodeResult("", 0f)
            val sb = StringBuilder()
            var prevIdx = -1
            var confSum = 0f
            var confCount = 0

            for (step in sequence) {
                if (step.isEmpty()) continue
                var bestIdx = 0
                var bestVal = step[0]
                var minVal = bestVal
                var sumVal = bestVal
                for (c in 1 until step.size) {
                    val v = step[c]
                    sumVal += v
                    if (v > bestVal) {
                        bestVal = v
                        bestIdx = c
                    }
                    if (v < minVal) minVal = v
                }

                // Determinar probabilidad real si la salida son probabilidades [0..1] o logits
                val prob = if (minVal >= -0.01f && bestVal <= 1.01f && sumVal in 0.9f..1.1f) {
                    bestVal.coerceIn(0f, 1f)
                } else {
                    var denom = 0.0
                    for (v in step) denom += exp((v - bestVal).toDouble())
                    (1.0 / denom).toFloat()
                }

                if (bestIdx != 0 && bestIdx != prevIdx && bestIdx < charTable.size) {
                    sb.append(charTable[bestIdx])
                    confSum += prob
                    confCount++
                }
                prevIdx = bestIdx
            }

            val avgConf = if (confCount > 0) confSum / confCount else 0f
            return CtcDecodeResult(sb.toString().trim(), avgConf)
        }
    }
}
