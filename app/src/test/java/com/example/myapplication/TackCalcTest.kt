package com.example.myapplication

import com.example.myapplication.network.TackCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Проверка расчёта истинного ветра и рекомендуемых курсов галсов ([TackCalc]).
 *
 * Опорный пример из ТЗ: AWS=15 уз, AWA=40°, BS=6 уз → TWS≈11.1 уз, TWA≈60°.
 * Чтобы AWA получился 40° при курсе 0°, направление вымпельного ветра берём 40°.
 */
class TackCalcTest {

    @Test
    fun trueWind_matchesReferenceExample() {
        val r = TackCalc.compute(
            windSpeedKnots = 15.0,
            windDirectionDeg = 40.0,  // при курсе 0° это AWA=40° от носа
            headingDeg = 0.0,
            boatSpeedKnots = 6.0,
            tackAngleDeg = 42.0
        )
        assertNotNull(r)
        // TWS ≈ 11.1 уз
        assertEquals(11.1, r!!.trueWindSpeed, 0.1)
        // TWD = курс(0) + TWA(≈60.3°)
        assertEquals(60.3, r.trueWindDir, 0.5)
    }

    @Test
    fun tackCourses_areTwdPlusMinusBeta() {
        val r = TackCalc.compute(15.0, 40.0, 0.0, 6.0, 42.0)!!
        // правый галс = TWD − β, левый = TWD + β
        assertEquals(TackCalc.normalizeDeg(r.trueWindDir - 42.0), r.tackStarboardDeg!!, 0.001)
        assertEquals(TackCalc.normalizeDeg(r.trueWindDir + 42.0), r.tackPortDeg!!, 0.001)
        // угол между галсами = 2β = 84°
        val between = TackCalc.normalizeDeg(r.tackPortDeg!! - r.tackStarboardDeg!!)
        assertEquals(84.0, between, 0.001)
    }

    @Test
    fun tackCourses_wrapAround360() {
        // Курс 340°, ветер от 20° → AWA=40° (как в опорном примере), TWD≈40.3°
        val r = TackCalc.compute(15.0, 20.0, 340.0, 6.0, 42.0)!!
        assertEquals(40.3, r.trueWindDir, 0.5)
        // правый галс = 40.3 − 42 ≈ 358.3° (перешли через 0)
        assertEquals(358.3, r.tackStarboardDeg!!, 0.5)
    }

    @Test
    fun calm_returnsTwsButNoTackCourses() {
        // Слабый вымпельный ветер, лодка стоит → TWS<0.5, курсы галсов бессмысленны
        val r = TackCalc.compute(0.1, 0.0, 0.0, 0.0, 42.0)!!
        assertNull(r.tackStarboardDeg)
        assertNull(r.tackPortDeg)
    }

    @Test
    fun anyNullInput_returnsNull() {
        assertNull(TackCalc.compute(null, 40.0, 0.0, 6.0, 42.0))
        assertNull(TackCalc.compute(15.0, null, 0.0, 6.0, 42.0))
        assertNull(TackCalc.compute(15.0, 40.0, null, 6.0, 42.0))
    }

    @Test
    fun missingBoatSpeed_treatedAsZero() {
        // Без скорости через воду BS=0 → истинный ветер = вымпельному
        val r = TackCalc.compute(10.0, 90.0, 0.0, null, 42.0)!!
        assertEquals(10.0, r.trueWindSpeed, 0.001)
        assertEquals(90.0, r.trueWindDir, 0.001)
    }
}
