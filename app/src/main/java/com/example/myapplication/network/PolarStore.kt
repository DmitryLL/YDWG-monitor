package com.example.myapplication.network

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object PolarStore {
    private const val PREFS = "ydwg_settings"
    private const val KEY = "polar_grid_v2"
    private val updates = MutableStateFlow(0L)
    val revision = updates.asStateFlow()
    private var cached: Array<DoubleArray>? = null

    /** Always return a copy: editing a table must not mutate the live polar until Save. */
    fun grid(context: Context): Array<DoubleArray> {
        if (cached == null) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            cached = if (prefs.contains(KEY)) parse(prefs.getString(KEY, null), 16, 8) else {
                val old = prefs.getString("polar_grid", null)
                if (old == null) PolarTable.emptyGrid() else PolarTable.migrateLegacy(parse(old, 7, 4)).also {
                    prefs.edit().putString(KEY, serialize(it)).apply()
                }
            }
        }
        return cached!!.map { it.clone() }.toTypedArray()
    }

    fun save(context: Context, grid: Array<DoubleArray>) {
        require(grid.size == PolarTable.twaAxis.size && grid.all { it.size == PolarTable.twsAxis.size })
        require(grid.all { row -> row.all { it.isFinite() && it >= 0.0 } })
        val copy = grid.map { it.clone() }.toTypedArray()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, serialize(copy)).apply()
        cached = copy
        updates.value++
    }

    fun record(context: Context, record: PolarRecord): Boolean {
        val grid = grid(context)
        if (record.speed <= grid[record.cell.row][record.cell.column]) return false
        grid[record.cell.row][record.cell.column] = record.speed
        save(context, grid)
        return true
    }

    private fun serialize(grid: Array<DoubleArray>) =
        grid.joinToString(";") { row -> row.joinToString(",") { it.toString() } }

    private fun parse(raw: String?, rows: Int, columns: Int): Array<DoubleArray> {
        val parts = raw?.split(";") ?: emptyList()
        return Array(rows) { i ->
            val values = parts.getOrNull(i)?.split(",") ?: emptyList()
            DoubleArray(columns) { j -> values.getOrNull(j)?.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0 }
        }
    }
}
