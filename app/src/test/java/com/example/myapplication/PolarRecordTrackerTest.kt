package com.example.myapplication

import com.example.myapplication.network.*
import org.junit.Assert.*
import org.junit.Test

class PolarRecordTrackerTest {
    private val cell = PolarCell(2,4)
    @Test fun waitsForFullThirtySecondsAndReturnsMean() {
        val tracker=PolarRecordTracker()
        for (second in 0..29) assertNull(tracker.sample(second*1000L,cell,6.5,6.0,6.0))
        assertEquals(6.5,tracker.sample(30000L,cell,6.5,6.0,6.0)!!.speed,1e-9)
    }
    @Test fun usesTimeWeightedAverageRatherThanFinalOrPeakSpeed() {
        val tracker=PolarRecordTracker()
        for (second in 0..29) tracker.sample(second*1000L,cell,7.0+second/30.0,6.0,6.0)
        assertEquals(7.5,tracker.sample(30000L,cell,8.0,6.0,6.0)!!.speed,1e-9)
    }
    @Test fun thresholdFailureRestartsEntireWindow() {
        val tracker=PolarRecordTracker()
        for (second in 0..20) tracker.sample(second*1000L,cell,7.0,6.0,6.0)
        assertNull(tracker.sample(21000L,cell,6.0,6.0,6.0))
        for (second in 22..51) assertNull(tracker.sample(second*1000L,cell,7.0,6.0,6.0))
        assertNotNull(tracker.sample(52000L,cell,7.0,6.0,6.0))
    }
    @Test fun cellChangeAndMissingReadingResetWindow() {
        val tracker=PolarRecordTracker()
        for (second in 0..29) tracker.sample(second*1000L,cell,7.0,6.0,6.0)
        assertNull(tracker.sample(30000L,PolarCell(3,4),7.0,6.0,6.0))
        assertNull(tracker.sample(31000L,null,null,null,6.0))
        assertNull(tracker.sample(32000L,cell,7.0,6.0,6.0))
    }
    @Test fun cannotBridgeGapsOrClockReset() {
        val tracker=PolarRecordTracker()
        tracker.sample(0L,cell,7.0,6.0,6.0)
        assertNull(tracker.sample(30000L,cell,7.0,6.0,6.0))
        assertNull(tracker.sample(1000L,cell,7.0,6.0,6.0))
    }
    @Test fun neverLowersAnExistingCellWhenInterpolationIsLower() {
        val tracker=PolarRecordTracker()
        for (second in 0..30) assertNull(tracker.sample(second*1000L,cell,6.5,6.0,7.0))
    }
    @Test fun permitsLearningAnEmptyCellAfterThirtySeconds() {
        val tracker=PolarRecordTracker()
        for (second in 0..29) assertNull(tracker.sample(second*1000L,cell,5.0,0.0,0.0))
        assertEquals(5.0,tracker.sample(30000L,cell,5.0,0.0,0.0)!!.speed,1e-9)
    }
    @Test fun invalidSpeedAndExplicitResetDoNotRecord() {
        val tracker=PolarRecordTracker()
        for (second in 0..29) tracker.sample(second*1000L,cell,7.0,6.0,6.0)
        tracker.reset()
        assertNull(tracker.sample(30000L,cell,7.0,6.0,6.0))
        assertNull(tracker.sample(31000L,cell,Double.NaN,6.0,6.0))
    }
}
