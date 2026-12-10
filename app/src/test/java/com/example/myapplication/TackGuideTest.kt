package com.example.myapplication

import com.example.myapplication.network.Arrow
import com.example.myapplication.network.TackGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Проверка логики подсказки галсов ([TackGuide]).
 * Эталоны из примера ТЗ: правый галс = 180°, левый = 90°.
 */
class TackGuideTest {

    private val refStbd = 180.0
    private val refPort = 90.0

    @Test
    fun starboard_headingAboveRef_showsRed() {
        // 185° на правом галсе → красная (поворот влево)
        assertEquals(Arrow.RED, TackGuide.arrowFor(185.0, refStbd, refPort))
    }

    @Test
    fun starboard_headingBelowRef_noArrow() {
        // 175° на правом галсе → нет действий
        assertEquals(Arrow.NONE, TackGuide.arrowFor(175.0, refStbd, refPort))
    }

    @Test
    fun port_headingBelowRef_showsGreen() {
        // 85° на левом галсе → зелёная (поворот вправо)
        assertEquals(Arrow.GREEN, TackGuide.arrowFor(85.0, refStbd, refPort))
    }

    @Test
    fun port_headingAboveRef_noArrow() {
        // 95° на левом галсе → нет действий
        assertEquals(Arrow.NONE, TackGuide.arrowFor(95.0, refStbd, refPort))
    }

    @Test
    fun tackDeterminedByClosestRef() {
        assertTrue(TackGuide.isStarboard(185.0, refStbd, refPort))   // ближе к 180
        assertTrue(!TackGuide.isStarboard(85.0, refStbd, refPort))   // ближе к 90
    }

    @Test
    fun recommended_isRefOfCurrentTack() {
        assertEquals(180.0, TackGuide.recommended(185.0, refStbd, refPort)!!, 0.001)
        assertEquals(90.0, TackGuide.recommended(85.0, refStbd, refPort)!!, 0.001)
    }

    @Test
    fun nullInputs_noArrow() {
        assertEquals(Arrow.NONE, TackGuide.arrowFor(null, refStbd, refPort))
        assertEquals(Arrow.NONE, TackGuide.arrowFor(185.0, null, refPort))
        assertEquals(Arrow.NONE, TackGuide.arrowFor(185.0, refStbd, null))
    }

    @Test
    fun signedDiff_wrapsAcrossZero() {
        // 359° и 1° отличаются на 2°, а не на 358°
        assertEquals(-2.0, TackGuide.signedDiff(359.0, 1.0), 0.001)
        assertEquals(2.0, TackGuide.angularDistance(359.0, 1.0), 0.001)
    }

    @Test
    fun circularMean_handlesWrapAround() {
        // Среднее 350° и 10° = 0°, а не 180°
        val sumSin = Math.sin(Math.toRadians(350.0)) + Math.sin(Math.toRadians(10.0))
        val sumCos = Math.cos(Math.toRadians(350.0)) + Math.cos(Math.toRadians(10.0))
        val mean = TackGuide.circularMean(sumSin, sumCos, 2)!!
        // 0° либо 360° — приводим к близости к нулю
        assertTrue(mean < 0.001 || mean > 359.999)
    }
}
