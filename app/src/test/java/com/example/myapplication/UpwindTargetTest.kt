package com.example.myapplication

import com.example.myapplication.network.PolarTable
import com.example.myapplication.network.PolarRecordTracker
import com.example.myapplication.network.UpwindTargetCalculator
import org.junit.Assert.*
import org.junit.Test

class UpwindTargetTest {
    private fun polar(): Array<DoubleArray> = PolarTable.emptyGrid().apply {
        for (wind in listOf(8.0, 10.0)) {
            this[0][PolarTable.twsAxis.indexOf(wind)] = 4.0
            this[1][PolarTable.twsAxis.indexOf(wind)] = 5.0
            this[2][PolarTable.twsAxis.indexOf(wind)] = 6.5
            this[3][PolarTable.twsAxis.indexOf(wind)] = 6.8
        }
    }

    @Test fun choosesHighestUpwindVmgAndConvertsTheWinningAngleToApparentWind() {
        // 50° wins at 6.5 kn even though the boat sails faster at 60°.
        val target = UpwindTargetCalculator.calculate(polar(), 9.0, 48.0)!!
        assertEquals(6.5, target.speedThroughWater, 1e-9)
        assertEquals(29.3011699472, target.apparentAngle, 1e-6)
        assertEquals(4.17811946296, target.vmgUpKnots, 1e-9)
        assertEquals(6.2, PolarTable.interpolate(polar(), 9.0, 48.0)!!, 1e-9)
    }

    @Test fun newPolarRecordChangesBothDisplayedSpeeds() {
        val grid = polar()
        val wind = 10.0
        val angle = 50.0
        val cell = PolarTable.nearestCell(wind, angle)!!
        val oldSpeed = PolarTable.interpolate(grid, wind, angle)!!
        val oldTarget = UpwindTargetCalculator.calculate(grid, wind, angle)!!
        val tracker = PolarRecordTracker()
        for (second in 0L..29L) {
            assertNull(tracker.sample(second * 1000, cell, 7.5, oldSpeed, oldSpeed))
        }
        val record = tracker.sample(30_000, cell, 7.5, oldSpeed, oldSpeed)!!
        grid[record.cell.row][record.cell.column] = record.speed
        assertEquals(7.5, PolarTable.interpolate(grid, wind, angle)!!, 1e-9)
        val newTarget = UpwindTargetCalculator.calculate(grid, wind, angle)!!
        assertEquals(4.82090707265, newTarget.vmgUpKnots, 1e-9)
        assertTrue(newTarget.vmgUpKnots > oldTarget.vmgUpKnots)
    }

    @Test fun intermediateAngleCanWin() {
        val grid = PolarTable.emptyGrid()
        val column = PolarTable.twsAxis.indexOf(10.0)
        grid[0][column] = 4.0
        grid[1][column] = 4.5
        // VMG at 35° is higher than at either 30° or 40°.
        val target = UpwindTargetCalculator.calculate(grid, 10.0, -40.0)!!
        assertEquals(4.25, target.speedThroughWater, 1e-9)
    }

    @Test fun canUseAnExactTableCellWhenOtherAnglesAreMissing() {
        val grid = PolarTable.emptyGrid()
        grid[1][PolarTable.twsAxis.indexOf(10.0)] = 5.0
        assertEquals(5.0, UpwindTargetCalculator.calculate(grid, 10.0, 45.0)!!.speedThroughWater, 1e-9)
        assertNull(UpwindTargetCalculator.calculate(grid, 9.0, 45.0))
    }

    @Test fun appliesTheUpwindBoundaryToBothSidesAndRejectsWindOutsideThePolar() {
        for (angle in listOf(-180.0, -90.0, 90.0, 180.0, null)) {
            assertNull(UpwindTargetCalculator.calculate(polar(), 9.0, angle))
        }
        assertNotNull(UpwindTargetCalculator.calculate(polar(), 9.0, -89.9))
        assertNull(UpwindTargetCalculator.calculate(polar(), 1.99, 50.0))
        assertNull(UpwindTargetCalculator.calculate(polar(), 16.01, 50.0))
        assertNull(UpwindTargetCalculator.calculate(PolarTable.emptyGrid(), 9.0, 50.0))
    }
}
