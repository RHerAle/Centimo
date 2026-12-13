package com.rherale.centimo.ai

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process

/**
 * Controlador de afinidad de rendimiento y telemetría térmica para Android 12+ (ADPF):
 * - Eleva temporalmente la prioridad del hilo de inferencia (evita que HyperOS / EAS degrade
 *   hilos de OCR o CPU LLM hacia los núcleos lentos Cortex-A510).
 * - Abre una sesión nativa ADPF (`PerformanceHintManager`) durante la inferencia activa.
 * - Consulta el estado térmico real (`PowerManager.currentThermalStatus`) para el Benchmark.
 */
object HardwareBoostController {

    inline fun <T> withHighPerformanceBoost(context: Context, block: () -> T): T {
        val prevPriority = runCatching { Process.getThreadPriority(Process.myTid()) }
            .getOrDefault(Process.THREAD_PRIORITY_DEFAULT)
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE) }

        val hintSession: PerformanceHintManager.Session? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val mgr = context.getSystemService(PerformanceHintManager::class.java)
                val targetNanos = 16_000_000L // objetivo 16 ms/frame para mantener boost en núcleos big
                mgr?.createHintSession(intArrayOf(Process.myTid()), targetNanos)
            }.getOrNull()
        } else {
            null
        }

        val startNanos = System.nanoTime()
        return try {
            block()
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hintSession != null) {
                runCatching {
                    val elapsed = (System.nanoTime() - startNanos).coerceAtLeast(1L)
                    hintSession.reportActualWorkDuration(elapsed)
                    hintSession.close()
                }
            }
            runCatching { Process.setThreadPriority(prevPriority) }
        }
    }

    fun currentThermalStatusLabel(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "No disponible"
        val status = runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        return thermalStatusToLabel(status)
    }

    fun thermalStatusToLabel(status: Int): String = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> "Frío (sin límite)"
        PowerManager.THERMAL_STATUS_LIGHT -> "Templado"
        PowerManager.THERMAL_STATUS_MODERATE -> "Caliente (throttling ligero)"
        PowerManager.THERMAL_STATUS_SEVERE -> "Muy caliente (throttling alto)"
        PowerManager.THERMAL_STATUS_CRITICAL,
        PowerManager.THERMAL_STATUS_EMERGENCY,
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Crítico (límite térmico)"
        else -> "Normal"
    }
}
