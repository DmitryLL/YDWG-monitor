package com.example.myapplication.network

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Результат расчёта истинного ветра и рекомендуемых курсов галсов.
 *
 * @param trueWindSpeed   скорость истинного ветра (TWS), узлы
 * @param trueWindDir     направление истинного ветра (TWD) — пеленг «откуда дует», 0..360°
 * @param tackStarboardDeg рекомендуемый курс на правом галсе (0..360°), null при штиле
 * @param tackPortDeg      рекомендуемый курс на левом галсе (0..360°), null при штиле
 */
data class TackResult(
    val trueWindSpeed: Double,
    val trueWindDir: Double,
    val tackStarboardDeg: Double?,
    val tackPortDeg: Double?
)

/**
 * Расчёт истинного ветра из вымпельного и рекомендуемых курсов галсов.
 *
 * Датчик i60 меряет ВИДИМЫЙ (вымпельный) ветер: скорость AWS и угол относительно носа AWA.
 * Истинный ветер получаем векторным вычитанием собственной скорости лодки:
 *
 *   TWS = √(AWS² + BS² − 2·AWS·BS·cos(AWA))
 *   TWA = atan2(AWS·sin(AWA), AWS·cos(AWA) − BS)     (знак = борт: + правый, − левый)
 *   TWD = курс + TWA                                  (пеленг «откуда дует», 0..360)
 *
 * Рекомендуемые курсы лавировки при угле β к истинному ветру:
 *   правый галс = TWD − β,   левый галс = TWD + β   (угол между галсами = 2β)
 *
 * Все углы на входе/выходе — в градусах 0..360, внутри тригонометрия в радианах.
 */
object TackCalc {

    // Ниже этой скорости истинного ветра (узлы) курсы галсов не имеют смысла (штиль)
    private const val CALM_TWS_KNOTS = 0.5

    /**
     * @param windSpeedKnots  скорость вымпельного ветра AWS (узлы)
     * @param windDirectionDeg направление вымпельного ветра от N (как отдаёт парсер), 0..360°
     * @param headingDeg      курс судна (FLUXGATE), 0..360°
     * @param boatSpeedKnots  скорость через воду BS (DST800), узлы
     * @param tackAngleDeg    β — половина угла лавировки, градусы
     * @return результат расчёта или null, если данных недостаточно
     */
    fun compute(
        windSpeedKnots: Double?,
        windDirectionDeg: Double?,
        headingDeg: Double?,
        boatSpeedKnots: Double?,
        tackAngleDeg: Double
    ): TackResult? {
        val aws = windSpeedKnots ?: return null
        val awd = windDirectionDeg ?: return null
        val heading = headingDeg ?: return null
        val bs = boatSpeedKnots ?: 0.0

        // Угол вымпельного ветра относительно носа лодки
        val awaDeg = normalizeDeg(awd - heading)
        val awa = Math.toRadians(awaDeg)

        val tws = sqrt(aws * aws + bs * bs - 2 * aws * bs * cos(awa))

        // Угол истинного ветра относительно носа (знак = борт)
        val twaRad = atan2(aws * sin(awa), aws * cos(awa) - bs)
        val twd = normalizeDeg(heading + Math.toDegrees(twaRad))

        val (starboard, port) = if (tws < CALM_TWS_KNOTS) {
            null to null
        } else {
            normalizeDeg(twd - tackAngleDeg) to normalizeDeg(twd + tackAngleDeg)
        }

        return TackResult(
            trueWindSpeed = tws,
            trueWindDir = twd,
            tackStarboardDeg = starboard,
            tackPortDeg = port
        )
    }

    /** Приводит угол в диапазон 0..360 */
    fun normalizeDeg(deg: Double): Double = ((deg % 360) + 360) % 360
}
