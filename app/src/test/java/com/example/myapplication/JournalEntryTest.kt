package com.example.myapplication

import com.example.myapplication.journal.JournalEntry
import com.example.myapplication.network.InstrumentSnapshot
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class JournalEntryTest {
    private val snapshot = InstrumentSnapshot(
        heading = 350.0, apparentAngle = -20.0, apparentSpeed = 7.5,
        boatSpeed = 5.4, depth = 58.0, waterTemperature = null,
        latitude = 42.7127, longitude = 131.5455667, sog = 5.5, cog = 168.0,
        trueWindSpeed = 5.6, trueWindDirection = 315.0, trueWindAngle = 35.0)

    @Test fun logsSignedTrueWindAngleAndNorthDirectionSeparately() {
        val entry = JournalEntry.from(snapshot, 0)
        assertEquals(-35.0, entry.twa!!, 1e-9)
        assertEquals(315.0, entry.twan!!, 1e-9)
        assertEquals(-20.0, entry.awa!!, 1e-9)
        assertEquals(350.0, entry.course!!, 1e-9)
        assertEquals(58.0, entry.depth!!, 1e-9)
    }

    @Test fun windAngleWrapsAcrossNorth() {
        val a = JournalEntry.from(snapshot.copy(heading = 5.0, trueWindDirection = 355.0), 0)
        val b = JournalEntry.from(snapshot.copy(heading = 355.0, trueWindDirection = 5.0), 0)
        assertEquals(-10.0, a.twa!!, 1e-9)
        assertEquals(10.0, b.twa!!, 1e-9)
    }

    @Test fun requiredFieldsAreInOrderAndCoordinatesAreNumbers() {
        val json = JournalEntry.from(snapshot, 0).toJson(TimeZone.getTimeZone("GMT+10:00"))
        assertTrue(json.contains("\"latitude\":42.7127"))
        assertTrue(json.contains("\"longitude\":131.5455667"))
        assertTrue(json.contains("\"TWA\":-35,\"TWAn\":315"))
        assertTrue(json.contains("\"time\":\"10:00:00\""))
        assertTrue(json.contains("1970-01-01T10:00:00.000+10:00"))
        assertTrue(json.startsWith("{")); assertTrue(json.endsWith("}"))
        assertFalse(json.contains('\n'))
        println("JOURNAL_SAMPLE=$json")
    }

    @Test fun jsonDoesNotDependOnRussianDecimalSeparators() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            val json = JournalEntry.from(snapshot, 0).toJson(TimeZone.getTimeZone("UTC"))
            assertTrue(json.contains("\"speed\":5.4"))
            assertFalse(json.contains("5,4"))
            assertTrue(json.contains("1970-01-01T00:00:00.000Z"))
        } finally { Locale.setDefault(original) }
    }

    @Test fun missingReadingsAreExplicitNullsNotZeroOrOldValues() {
        val entry = JournalEntry.from(snapshot.copy(latitude = null, longitude = null,
            heading = null, trueWindSpeed = null, trueWindDirection = null, apparentAngle = null), 0)
        assertNull(entry.twa)
        val json = entry.toJson()
        for (key in listOf("latitude", "longitude", "course", "TWS", "TWA", "TWAn", "AWA"))
            assertTrue(json.contains("\"$key\":null"))
    }

    @Test fun nonFiniteValuesCannotProduceInvalidJson() {
        val json = JournalEntry.from(snapshot.copy(latitude = Double.NaN, boatSpeed = Double.POSITIVE_INFINITY), 0).toJson()
        assertTrue(json.contains("\"latitude\":null"))
        assertTrue(json.contains("\"speed\":null"))
        assertFalse(json.contains("NaN")); assertFalse(json.contains("Infinity"))
    }
}
