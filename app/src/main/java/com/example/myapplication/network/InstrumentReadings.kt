package com.example.myapplication.network

import kotlin.math.abs

/** Raw readings are retained so changing an offset immediately recalculates the display. */
class InstrumentReadings {
    private data class Reading(val value: Double, val receivedAt: Long)
    private val values = mutableMapOf<String, Reading>()

    fun accept(data: List<NmeaData>, now: Long) {
        data.filter { it.value.isFinite() }.forEach { values[it.type] = Reading(it.value, now) }
    }

    fun clear() = values.clear()

    fun freshForRecord(now: Long): Boolean = listOf(
        NmeaParser.TYPE_HEADING, NmeaParser.TYPE_WIND_DIRECTION,
        NmeaParser.TYPE_WIND_SPEED, NmeaParser.TYPE_SPEED_KNOTS
    ).all { type -> values[type]?.let { now - it.receivedAt in 0..2500L } == true }

    fun snapshot(now: Long, headingCorrection: Double, windCorrection: Double, keel: Double): InstrumentSnapshot {
        fun fresh(type: String, maxAge: Long = 5000L): Double? = values[type]?.let {
            if (now - it.receivedAt in 0..maxAge) it.value else null
        }
        val heading = fresh(NmeaParser.TYPE_HEADING)?.let { TackCalc.normalizeDeg(it + headingCorrection) }
        val apparentAngle = fresh(NmeaParser.TYPE_WIND_DIRECTION)?.let { signedAngle(it + windCorrection) }
        val aws = fresh(NmeaParser.TYPE_WIND_SPEED)
        val speed = fresh(NmeaParser.TYPE_SPEED_KNOTS)
        // Without boat speed we cannot calculate true wind or learn a polar record.
        val wind = if (speed != null) TackCalc.compute(
            aws, apparentAngle?.let { angle -> heading?.let { it + angle } }, heading, speed, 42.0
        ) else null
        return InstrumentSnapshot(
            heading, apparentAngle, aws, speed,
            fresh(NmeaParser.TYPE_DEPTH_METERS, 15000L)?.minus(keel),
            fresh(NmeaParser.TYPE_WATER_TEMP, 60000L),
            fresh(NmeaParser.TYPE_GPS_LAT), fresh(NmeaParser.TYPE_GPS_LON),
            fresh(NmeaParser.TYPE_GPS_SOG), fresh(NmeaParser.TYPE_GPS_COG),
            wind?.trueWindSpeed, wind?.trueWindDir,
            wind?.trueWindDir?.let { dir -> heading?.let { abs(signedAngle(dir - it)) } }
        )
    }

    companion object {
        /** Positive = starboard, negative = port; keep the crossing through north continuous. */
        fun signedAngle(degrees: Double): Double {
            val normalized = TackCalc.normalizeDeg(degrees)
            return if (normalized > 180.0) normalized - 360.0 else normalized
        }
    }
}

data class InstrumentSnapshot(
    val heading: Double?, val apparentAngle: Double?, val apparentSpeed: Double?,
    val boatSpeed: Double?, val depth: Double?, val waterTemperature: Double?,
    val latitude: Double?, val longitude: Double?, val sog: Double?, val cog: Double?,
    val trueWindSpeed: Double?, val trueWindDirection: Double?, val trueWindAngle: Double?
)
