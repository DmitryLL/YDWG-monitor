package com.example.myapplication.network

import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class UpwindTarget(
    val apparentAngle: Double,
    val speedThroughWater: Double,
    val vmgUpKnots: Double
)

object UpwindTargetCalculator {
    fun isUpwind(currentTrueWindAngle: Double?): Boolean =
        currentTrueWindAngle != null && abs(currentTrueWindAngle) < 90.0

    fun calculate(grid: Array<DoubleArray>, trueWindSpeed: Double?, currentTrueWindAngle: Double?): UpwindTarget? {
        val tws = trueWindSpeed ?: return null
        if (!isUpwind(currentTrueWindAngle)) return null

        var bestVmg = 0.0
        var bestTarget: UpwindTarget? = null
        for (candidate in 30..60 step 5) {
            val stw = PolarTable.interpolate(grid, tws, candidate.toDouble()) ?: continue
            val angleRad = Math.toRadians(candidate.toDouble())
            val vmg = stw * cos(angleRad)
            if (vmg > bestVmg) {
                bestVmg = vmg
                val apparentRad = atan2(tws * sin(angleRad), stw + tws * cos(angleRad))
                bestTarget = UpwindTarget(Math.toDegrees(apparentRad), stw, vmg)
            }
        }
        return bestTarget
    }
}
