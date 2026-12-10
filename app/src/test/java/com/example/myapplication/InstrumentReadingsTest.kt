package com.example.myapplication

import com.example.myapplication.network.*
import org.junit.Assert.*
import org.junit.Test

class InstrumentReadingsTest {
    private fun buffer(heading: Double = 350.0, angle: Double = 30.0): InstrumentReadings = InstrumentReadings().apply {
        accept(listOf(
            NmeaData(NmeaParser.TYPE_HEADING,heading,rawSentence=""),
            NmeaData(NmeaParser.TYPE_WIND_DIRECTION,angle,rawSentence=""),
            NmeaData(NmeaParser.TYPE_WIND_SPEED,15.0,rawSentence=""),
            NmeaData(NmeaParser.TYPE_SPEED_KNOTS,6.0,rawSentence=""),
            NmeaData(NmeaParser.TYPE_DEPTH_METERS,10.0,rawSentence="")
        ),0L)
    }
    @Test fun additiveCorrectionsWrapHeadingAndKeepWindRelativeToBow() {
        val s=buffer().snapshot(0L,15.0,-5.0,2.0)
        assertEquals(5.0,s.heading!!,1e-9)
        assertEquals(25.0,s.apparentAngle!!,1e-9)
        assertEquals(8.0,s.depth!!,1e-9)
    }
    @Test fun negativeCorrectedWindRetainsPortSide() {
        val s=buffer(angle=355.0).snapshot(0L,0.0,-10.0,0.0)
        assertEquals(-15.0,s.apparentAngle!!,1e-9)
    }
    @Test fun changingNorthRotatesTrueDirectionButNotApparentAngleOrWindSpeed() {
        val b=buffer(heading=100.0)
        val a=b.snapshot(0L,0.0,0.0,0.0)
        val c=b.snapshot(0L,20.0,0.0,0.0)
        assertEquals(a.apparentAngle!!,c.apparentAngle!!,1e-9)
        assertEquals(a.trueWindSpeed!!,c.trueWindSpeed!!,1e-9)
        assertEquals(TackCalc.normalizeDeg(a.trueWindDirection!!+20.0),c.trueWindDirection!!,1e-9)
        assertEquals(a.trueWindAngle!!,c.trueWindAngle!!,1e-9)
    }
    @Test fun angleKnownWithoutHeadingDoesNotPretendToBeNorthBearing() {
        val b=InstrumentReadings()
        b.accept(listOf(NmeaData(NmeaParser.TYPE_WIND_DIRECTION,30.0,rawSentence="")),0)
        val s=b.snapshot(0,0.0,0.0,0.0)
        assertEquals(30.0,s.apparentAngle!!,1e-9);assertNull(s.trueWindDirection)
    }
    @Test fun missingBoatSpeedPreventsTrueWindCalculation() {
        val b=InstrumentReadings()
        b.accept(listOf(NmeaData(NmeaParser.TYPE_WIND_SPEED,15.0,rawSentence=""),
            NmeaData(NmeaParser.TYPE_WIND_DIRECTION,30.0,rawSentence=""),
            NmeaData(NmeaParser.TYPE_HEADING,100.0,rawSentence="")),0)
        assertNull(b.snapshot(0,0.0,0.0,0.0).trueWindSpeed)
    }
    @Test fun expiredReadingsAndClearCannotCreateRecords() {
        val b=buffer()
        assertNull(b.snapshot(5001,0.0,0.0,0.0).trueWindSpeed)
        b.clear();assertNull(b.snapshot(0,0.0,0.0,0.0).heading)
    }
    @Test fun allSignedAngleBoundariesArePreserved() {
        assertEquals(0.0,InstrumentReadings.signedAngle(360.0),1e-9)
        assertEquals(180.0,InstrumentReadings.signedAngle(-180.0),1e-9)
        assertEquals(-1.0,InstrumentReadings.signedAngle(359.0),1e-9)
    }
    @Test fun recordFreshnessExpiresBeforeDisplayAndNeedsEveryInput() {
        val b=buffer()
        assertTrue(b.freshForRecord(2500L))
        assertFalse(b.freshForRecord(2501L))
        assertNotNull(b.snapshot(2501L,0.0,0.0,0.0).trueWindSpeed)
        b.clear(); assertFalse(b.freshForRecord(0L))
    }
}
