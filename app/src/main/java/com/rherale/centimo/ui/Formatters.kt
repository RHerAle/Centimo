package com.rherale.centimo.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val esLocale: Locale = Locale.Builder().setLanguage("es").setRegion("ES").build()

    fun euro(value: Double): String = String.format(esLocale, "%.2f €", value)

    fun qty(quantity: Double, unit: String): String {
        val qStr = if (quantity % 1.0 == 0.0) {
            quantity.toInt().toString()
        } else {
            String.format(esLocale, "%.3f", quantity).trimEnd('0').trimEnd(',')
        }
        return "$qStr $unit"
    }

    fun monthLabel(monthKey: String): String {
        val parts = monthKey.split("-")
        if (parts.size != 2) return monthKey
        val monthName = when (parts[1]) {
            "01" -> "Ene"
            "02" -> "Feb"
            "03" -> "Mar"
            "04" -> "Abr"
            "05" -> "May"
            "06" -> "Jun"
            "07" -> "Jul"
            "08" -> "Ago"
            "09" -> "Sep"
            "10" -> "Oct"
            "11" -> "Nov"
            "12" -> "Dic"
            else -> parts[1]
        }
        return "$monthName ${parts[0]}"
    }

    fun timestamp(ms: Long): String {
        if (ms <= 0L) return "Nunca"
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", esLocale)
        return fmt.format(Date(ms))
    }

    fun bytesReadable(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format(esLocale, "%.2f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> String.format(esLocale, "%.1f MB", bytes / 1_000_000.0)
        else -> "${bytes / 1024} KB"
    }
}
