package com.example.myapplication.journal

import com.example.myapplication.network.InstrumentReadings
import com.example.myapplication.network.InstrumentSnapshot
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One snapshot. Speeds are knots, depth metres, coordinates decimal degrees. */
data class JournalEntry(
    val timestamp: Long,
    val latitude: Double?, val longitude: Double?, val course: Double?,
    val speed: Double?, val depth: Double?, val gpsSpeed: Double?,
    val tws: Double?, val twa: Double?, val twan: Double?,
    val aws: Double?, val awa: Double?
) {
    /** JSON Lines: each complete UTF-8 line is an independent object, including absent readings. */
    fun toJson(timeZone: TimeZone = TimeZone.getDefault()): String {
        fun date(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(timestamp))
        fun number(value: Double?, precision: Int = 3): String =
            if (value == null || !value.isFinite()) "null" else BigDecimal.valueOf(value)
                .setScale(precision, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        return listOf(
            "\"date\":\"${date("yyyy.MM.dd")}\"",
            "\"time\":\"${date("HH:mm:ss")}\"",
            "\"timestamp\":\"${date("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")}\"",
            "\"latitude\":${number(latitude, 7)}", "\"longitude\":${number(longitude, 7)}",
            "\"course\":${number(course)}", "\"speed\":${number(speed)}", "\"depth\":${number(depth)}",
            "\"speed_gps\":${number(gpsSpeed)}", "\"TWS\":${number(tws)}",
            "\"TWA\":${number(twa)}", "\"TWAn\":${number(twan)}",
            "\"AWS\":${number(aws)}", "\"AWA\":${number(awa)}"
        ).joinToString(",", "{", "}")
    }

    companion object {
        fun from(snapshot: InstrumentSnapshot, timestamp: Long): JournalEntry = with(snapshot) {
            JournalEntry(timestamp, latitude, longitude, heading, boatSpeed, depth, sog,
                trueWindSpeed,
                trueWindDirection?.let { direction -> heading?.let { InstrumentReadings.signedAngle(direction - it) } },
                trueWindDirection, apparentSpeed, apparentAngle)
        }
    }
}

/** A monotonic schedule, unaffected by changes to the phone's date or time zone. */
class JournalSchedule(private val connectedAt: Long) {
    private var nextAt = connectedAt + INTERVAL_MS
    fun isDue(now: Long): Boolean {
        if (now < nextAt) return false
        // Skip missed ticks rather than manufacture several identical historical snapshots.
        nextAt = connectedAt + ((now - connectedAt) / INTERVAL_MS + 1) * INTERVAL_MS
        return true
    }
    companion object { const val INTERVAL_MS = 10000L }
}
