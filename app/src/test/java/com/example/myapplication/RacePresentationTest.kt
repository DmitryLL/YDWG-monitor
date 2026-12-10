package com.example.myapplication

import com.example.myapplication.ui.*
import org.junit.Assert.*
import org.junit.Test

class RacePresentationTest {
    @Test fun decimalInputsAcceptCommaAndSignsButRejectInvalidValues() {
        assertEquals(-5.5,DisplayFormat.parseNumber(" -5,5 ")!!,1e-9)
        assertEquals(6.6,DisplayFormat.parseNumber("6.6")!!,1e-9)
        assertNull(DisplayFormat.parseNumber("NaN"));assertNull(DisplayFormat.parseNumber("Infinity"))
        assertNull(DisplayFormat.parseNumber("abc"))
    }
    @Test fun alarmsUseStrictThresholdsAndRequestedSign() {
        assertEquals(0.6,CurrentAlarm.current(6.6,6.0)!!,1e-9)
        assertEquals(CurrentWarning.GREEN,CurrentAlarm.warning(0.5001))
        assertEquals(CurrentWarning.RED,CurrentAlarm.warning(-0.5001))
        assertEquals(CurrentWarning.NONE,CurrentAlarm.warning(0.5))
        assertEquals(CurrentWarning.NONE,CurrentAlarm.warning(-0.5))
        assertEquals(CurrentWarning.NONE,CurrentAlarm.warning(null))
        assertNull(CurrentAlarm.current(null,6.0))
    }
    @Test fun windDisplayUsesMagnitudeAndSideInsteadOfNorthBearing() {
        assertEquals("35°",DisplayFormat.windAngle(-35.0))
        assertEquals("левый борт",DisplayFormat.windSide(-35.0))
        assertEquals("правый борт",DisplayFormat.windSide(35.0))
        assertEquals("в нос",DisplayFormat.windSide(0.0))
    }
}
