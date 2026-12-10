package com.example.myapplication.network

import kotlin.math.abs

data class PolarCell(val row: Int, val column: Int)

/** TWA (degrees relative to the bow) × TWS (knots) -> boat speed (knots). */
object PolarTable {
    val twaAxis = (30..180 step 10).map { it.toDouble() }
    val twsAxis = (2..16 step 2).map { it.toDouble() }
    val displayedAngles = (twaAxis + listOf(35.0, 45.0, 55.0)).sorted()
    val displayedWindSpeeds = (2..16).map { it.toDouble() }
    val legacyTwaAxis = listOf(40.0, 60.0, 75.0, 90.0, 110.0, 135.0, 150.0)
    val legacyTwsAxis = listOf(6.0, 10.0, 14.0, 20.0)

    fun emptyGrid(): Array<DoubleArray> = Array(twaAxis.size) { DoubleArray(twsAxis.size) }

    fun interpolate(grid: Array<DoubleArray>, tws: Double, twa: Double): Double? {
        if (tws !in twsAxis.first()..twsAxis.last()) return null
        return interpolateAxes(grid, twaAxis, twsAxis, tws, twa)
    }

    /** Intermediate cells stay in sync with the measured or manually entered base cells. */
    fun baseCellAt(twa: Double, tws: Double): PolarCell? {
        val row = twaAxis.indexOf(twa)
        val column = twsAxis.indexOf(tws)
        return if (row >= 0 && column >= 0) PolarCell(row, column) else null
    }

    /** A zero is an empty cell, not a measured boat speed; don't interpolate through holes. */
    fun interpolateAxes(grid: Array<DoubleArray>, angles: List<Double>, winds: List<Double>,
                        tws: Double, twa: Double): Double? {
        if (!tws.isFinite() || !twa.isFinite()) return null
        val (i0, i1, fi) = bracket(angles, twa)
        val (j0, j1, fj) = bracket(winds, tws)
        val nodes = listOf(
            Triple(i0, j0, (1-fi)*(1-fj)), Triple(i0, j1, (1-fi)*fj),
            Triple(i1, j0, fi*(1-fj)), Triple(i1, j1, fi*fj)
        )
        var value = 0.0
        for ((i, j, weight) in nodes) {
            if (weight <= 1e-12) continue
            val node = grid.getOrNull(i)?.getOrNull(j) ?: return null
            if (!node.isFinite() || node <= 0.0) return null
            value += node * weight
        }
        return value.takeIf { it > 0.0 }
    }

    /** Records only inside the axes. Ties go to the lower axis value. */
    fun nearestCell(tws: Double, twa: Double): PolarCell? {
        if (!tws.isFinite() || !twa.isFinite() || tws !in twsAxis.first()..twsAxis.last() ||
            twa !in twaAxis.first()..twaAxis.last()) return null
        return PolarCell(twaAxis.indices.minBy { abs(twaAxis[it]-twa) },
                         twsAxis.indices.minBy { abs(twsAxis[it]-tws) })
    }

    /** Preserve the old manually entered polar by resampling its original axes. */
    fun migrateLegacy(old: Array<DoubleArray>): Array<DoubleArray> =
        Array(twaAxis.size) { i -> DoubleArray(twsAxis.size) { j ->
            if (twaAxis[i] !in legacyTwaAxis.first()..legacyTwaAxis.last() ||
                twsAxis[j] !in legacyTwsAxis.first()..legacyTwsAxis.last()) 0.0
            else interpolateAxes(old, legacyTwaAxis, legacyTwsAxis, twsAxis[j], twaAxis[i]) ?: 0.0
        } }

    private fun bracket(axis: List<Double>, value: Double): Triple<Int, Int, Double> {
        if (value <= axis.first()) return Triple(0, 0, 0.0)
        if (value >= axis.last()) return Triple(axis.lastIndex, axis.lastIndex, 0.0)
        for (k in 0 until axis.lastIndex) {
            if (value >= axis[k] && value <= axis[k+1])
                return Triple(k, k+1, (value-axis[k])/(axis[k+1]-axis[k]))
        }
        return Triple(axis.lastIndex, axis.lastIndex, 0.0)
    }
}
