package com.rherale.centimo.ai

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class OcrBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val centerY: Double get() = (top + bottom) / 2.0
}

/**
 * Reconstruye la disposición espacial en filas y columnas de un ticket a partir de
 * cajas OCR individuales, manteniendo alineados los nombres de producto (izquierda)
 * con sus importes (derecha) incluso cuando la foto tiene ligera inclinación o arrugas.
 */
object SpatialReceiptLayoutReconstructor {

    fun reconstruct(boxes: List<OcrBox>): String {
        val cleanBoxes = boxes
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }
        if (cleanBoxes.isEmpty()) return ""

        val sortedHeights = cleanBoxes.map { it.height }.sorted()
        val medianHeight = sortedHeights[sortedHeights.size / 2].toDouble().coerceAtLeast(8.0)
        val rowTolerance = 0.55 * medianHeight

        val sortedByY = cleanBoxes.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<OcrBox>>()
        var currentAnchorY = sortedByY.first().centerY

        for (box in sortedByY) {
            if (rows.isEmpty() || abs(box.centerY - currentAnchorY) > rowTolerance) {
                rows.add(mutableListOf(box))
                currentAnchorY = box.centerY
            } else {
                val currentRow = rows.last()
                currentRow.add(box)
                currentAnchorY = currentRow.map { it.centerY }.average()
            }
        }

        val gapThreshold = 1.5 * medianHeight
        val charWidthApprox = (0.55 * medianHeight).coerceAtLeast(4.0)

        return rows.joinToString("\n") { row ->
            val ordered = row.sortedBy { it.left }
            buildString {
                ordered.forEachIndexed { idx, box ->
                    if (idx > 0) {
                        val prev = ordered[idx - 1]
                        val gap = (box.left - prev.right).toDouble()
                        if (gap > gapThreshold) {
                            val spaces = max(3, (gap / charWidthApprox).roundToInt().coerceAtMost(12))
                            append(" ".repeat(spaces))
                        } else {
                            append(' ')
                        }
                    }
                    append(box.text)
                }
            }.trimEnd()
        }
    }
}
