package com.example.myapplication.network

import kotlin.math.abs
import kotlin.math.atan2

/** Какая стрелка подсказки горит: нет / красная (влево) / зелёная (вправо). */
enum class Arrow { NONE, RED, GREEN }

/**
 * Логика подсказки рулевому по эталонным курсам галсов из калибровки.
 *
 * Калибровка запоминает два курса: правого галса (refStbd) и левого (refPort).
 * Текущий галс определяем по тому, к какому эталону курс ближе (угловое расстояние).
 *
 * Правила стрелок (из ТЗ), пример эталонов 180°/90°:
 *   - на правом галсе (эталон R): курс > R → 🔴 красная (поворот влево); курс ≤ R → нет
 *   - на левом галсе (эталон L):  курс < L → 🟢 зелёная (поворот вправо); курс ≥ L → нет
 *
 * Все углы в градусах 0..360; сравнение через знаковую разность в диапазоне −180..180,
 * чтобы корректно работать через границу 0/360.
 */
object TackGuide {

    // Мёртвая зона, чтобы стрелка не мигала от дрожания курса на ±доли градуса
    private const val DEADBAND_DEG = 0.5

    /** Знаковая разность a − b, приведённая к диапазону −180..180. */
    fun signedDiff(a: Double, b: Double): Double = ((a - b + 540) % 360) - 180

    /** Угловое расстояние между курсами, 0..180. */
    fun angularDistance(a: Double, b: Double): Double = abs(signedDiff(a, b))

    /** true = мы на правом галсе (курс ближе к эталону правого галса). */
    fun isStarboard(heading: Double, refStbd: Double, refPort: Double): Boolean =
        angularDistance(heading, refStbd) <= angularDistance(heading, refPort)

    /** Какая стрелка должна гореть при текущем курсе и эталонах. */
    fun arrowFor(heading: Double?, refStbd: Double?, refPort: Double?): Arrow {
        if (heading == null || refStbd == null || refPort == null) return Arrow.NONE
        return if (isStarboard(heading, refStbd, refPort)) {
            // правый галс: курс больше эталона → красная (поворот влево)
            if (signedDiff(heading, refStbd) > DEADBAND_DEG) Arrow.RED else Arrow.NONE
        } else {
            // левый галс: курс меньше эталона → зелёная (поворот вправо)
            if (signedDiff(heading, refPort) < -DEADBAND_DEG) Arrow.GREEN else Arrow.NONE
        }
    }

    /** Рекомендуемый угол = эталонный курс текущего галса. */
    fun recommended(heading: Double?, refStbd: Double?, refPort: Double?): Double? {
        if (heading == null || refStbd == null || refPort == null) return null
        return if (isStarboard(heading, refStbd, refPort)) refStbd else refPort
    }

    /**
     * Круговое среднее углов по накопленным суммам sin/cos.
     * Обычное арифметическое среднее неверно на границе 0/360 (напр. 359° и 1°).
     * @return среднее в 0..360 или null, если выборка пуста
     */
    fun circularMean(sumSin: Double, sumCos: Double, count: Int): Double? {
        if (count == 0) return null
        val mean = Math.toDegrees(atan2(sumSin / count, sumCos / count))
        return ((mean % 360) + 360) % 360
    }
}
