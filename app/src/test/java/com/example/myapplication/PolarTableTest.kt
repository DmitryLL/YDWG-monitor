package com.example.myapplication

import com.example.myapplication.network.*
import org.junit.Assert.*
import org.junit.Test

class PolarTableTest {
    private fun ramp() = Array(PolarTable.twaAxis.size) { i -> DoubleArray(PolarTable.twsAxis.size) { j ->
        PolarTable.twaAxis[i]+PolarTable.twsAxis[j]
    } }
    @Test fun requestedAxesHave128Cells() {
        assertEquals((30..180 step 10).map { it.toDouble() }, PolarTable.twaAxis)
        assertEquals((2..16 step 2).map { it.toDouble() }, PolarTable.twsAxis)
    }
    @Test fun exactNodeDoesNotNeedAdjacentCells() {
        val grid = PolarTable.emptyGrid(); grid[3][4] = 6.7
        assertEquals(6.7, PolarTable.interpolate(grid, 10.0, 60.0)!!, 1e-9)
    }
    @Test fun bilinearInterpolation() {
        assertEquals(58.0, PolarTable.interpolate(ramp(), 9.0, 49.0)!!, 1e-9)
    }
    @Test fun availableWindRangeIsInclusiveAndValuesOutsideItAreRejected() {
        assertEquals(52.0, PolarTable.interpolate(ramp(), 2.0, 50.0)!!, 1e-9)
        assertEquals(66.0, PolarTable.interpolate(ramp(), 16.0, 50.0)!!, 1e-9)
        assertNull(PolarTable.interpolate(ramp(), 1.99, 50.0))
        assertNull(PolarTable.interpolate(ramp(), 16.01, 50.0))
    }
    @Test fun addedAngleAndWindCellsUseBothAxesWithoutChangingTheStoredGrid() {
        assertTrue(listOf(35.0, 45.0, 55.0).all { it in PolarTable.displayedAngles })
        assertEquals((2..16).map { it.toDouble() }, PolarTable.displayedWindSpeeds)
        assertNull(PolarTable.baseCellAt(35.0, 9.0))
        assertEquals(44.0, PolarTable.interpolate(ramp(), 9.0, 35.0)!!, 1e-9)
        assertEquals(PolarCell(1, 4), PolarTable.baseCellAt(40.0, 10.0))
    }
    @Test fun emptyGridAndHolesDoNotBecomeFakeZeroSpeeds() {
        assertNull(PolarTable.interpolate(PolarTable.emptyGrid(), 10.0, 60.0))
        val grid = ramp(); grid[2][3] = 0.0
        assertNull(PolarTable.interpolate(grid, 9.0, 49.0))
    }
    @Test fun nearestCellUsesTrueWindAngleAndLowerTie() {
        assertEquals(PolarCell(2,4), PolarTable.nearestCell(11.0,47.0)) // 50 degrees, 10 knots
        assertEquals(PolarCell(0,0), PolarTable.nearestCell(2.0,30.0))
        assertEquals(PolarCell(15,7), PolarTable.nearestCell(16.0,180.0))
    }
    @Test fun outsideAndInvalidConditionsCannotCreateRecords() {
        for ((tws,twa) in listOf(1.9 to 50.0,16.1 to 50.0,10.0 to 29.9,10.0 to 180.1,Double.NaN to 60.0))
            assertNull(PolarTable.nearestCell(tws,twa))
    }
    @Test fun oldGridIsResampledWithoutLosingExactNodes() {
        val old = Array(7) { i -> DoubleArray(4) { j -> PolarTable.legacyTwaAxis[i]+PolarTable.legacyTwsAxis[j] } }
        val migrated = PolarTable.migrateLegacy(old)
        assertEquals(70.0, PolarTable.interpolate(migrated,10.0,60.0)!!,1e-9)
        assertEquals(58.0, PolarTable.interpolate(migrated,8.0,50.0)!!,1e-9)
        assertNull(PolarTable.interpolate(migrated,2.0,50.0))
        assertNull(PolarTable.interpolate(migrated,10.0,180.0))
    }
}
