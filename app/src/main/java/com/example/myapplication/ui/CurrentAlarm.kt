package com.example.myapplication.ui

enum class CurrentWarning { NONE, GREEN, RED }

object CurrentAlarm {
    fun current(boatSpeed: Double?, sog: Double?): Double? =
        if (boatSpeed != null && sog != null && boatSpeed.isFinite() && sog.isFinite()) boatSpeed-sog else null
    fun warning(current: Double?): CurrentWarning = when {
        current == null -> CurrentWarning.NONE
        current > 0.5 -> CurrentWarning.GREEN
        current < -0.5 -> CurrentWarning.RED
        else -> CurrentWarning.NONE
    }
}
