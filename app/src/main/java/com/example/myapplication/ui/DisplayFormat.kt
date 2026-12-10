package com.example.myapplication.ui

import java.util.Locale
import kotlin.math.abs

object DisplayFormat {
    fun decimal(value: Double?, digits: Int = 1): String =
        value?.let { String.format(Locale.US, "%.${digits}f", it) } ?: "—"
    fun angle(value: Double?): String = value?.let { "${decimal(it, 0)}°" } ?: "—"
    fun windAngle(value: Double?): String = value?.let { angle(abs(it)) } ?: "—"
    fun windSide(value: Double?): String = when {
        value == null -> "относительно носа"
        abs(value) < 0.5 -> "в нос"
        abs(value) > 179.5 -> "с кормы"
        value < 0 -> "левый борт"
        else -> "правый борт"
    }
    fun parseNumber(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}
