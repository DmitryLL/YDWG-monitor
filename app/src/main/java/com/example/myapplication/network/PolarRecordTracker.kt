package com.example.myapplication.network

data class PolarRecord(val cell: PolarCell, val speed: Double)

/** Learns only after 30 uninterrupted seconds in the same nearest cell. Uses monotonic time. */
class PolarRecordTracker {
    private var candidate: PolarCell? = null
    private var startedAt = 0L
    private var lastAt = 0L
    private var lastSpeed = 0.0
    private var speedIntegral = 0.0

    fun reset() { candidate = null; speedIntegral = 0.0 }

    fun sample(now: Long, cell: PolarCell?, boatSpeed: Double?, target: Double?,
               savedCellSpeed: Double): PolarRecord? {
        if (cell == null || boatSpeed == null || !boatSpeed.isFinite() || boatSpeed <= 0.0 ||
            target == null || !target.isFinite() || boatSpeed <= target) {
            reset(); return null
        }
        if (candidate != cell || now < lastAt || now-lastAt > 2500L) {
            candidate = cell; startedAt = now; lastAt = now
            lastSpeed = boatSpeed; speedIntegral = 0.0
            return null
        }
        // Trapezoidal time-weighted mean, so UI/sensor cadence cannot bias the record.
        speedIntegral += (lastSpeed+boatSpeed)/2.0 * (now-lastAt)
        lastAt = now; lastSpeed = boatSpeed
        val duration = now-startedAt
        if (duration < 30000L) return null
        val average = speedIntegral/duration
        reset()
        // A nearby interpolation can be below the cell itself. Never lower an existing record.
        return if (average > savedCellSpeed) PolarRecord(cell, average) else null
    }
}
