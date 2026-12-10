package com.example.myapplication.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.R
import com.example.myapplication.network.*
import kotlinx.coroutines.launch

class PolarFragment : Fragment(R.layout.fragment_polar) {
    private lateinit var cells: Array<Array<EditText>>
    private val editableCells = mutableMapOf<PolarCell, EditText>()
    private var editing = false
    private var latestGrid = PolarTable.emptyGrid()
    private val dirty = mutableSetOf<PolarCell>()
    private var drafts = mapOf<PolarCell, String>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        savedInstanceState?.let { saved ->
            editing = saved.getBoolean("polar_editing", false)
            drafts = saved.getStringArrayList("polar_drafts").orEmpty().associate { raw ->
                val parts = raw.split(":", limit = 3)
                PolarCell(parts[0].toInt(), parts[1].toInt()) to parts[2]
            }
        }
        val table = view.findViewById<TableLayout>(R.id.polarTable)
        latestGrid = PolarStore.grid(requireContext())
        val header = TableRow(requireContext())
        header.addView(header("TWA\\TWS"))
        PolarTable.displayedWindSpeeds.forEach { header.addView(header("${it.toInt()}")) }
        table.addView(header)
        editableCells.clear()
        cells = Array(PolarTable.displayedAngles.size) { i ->
            val angle = PolarTable.displayedAngles[i]
            val row = TableRow(requireContext())
            row.addView(header("${angle.toInt()}°"))
            val rowCells = Array(PolarTable.displayedWindSpeeds.size) { j ->
                val wind = PolarTable.displayedWindSpeeds[j]
                val baseCell = PolarTable.baseCellAt(angle, wind)
                EditText(requireContext()).apply {
                    layoutParams = TableRow.LayoutParams(dp(72), dp(48))
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    textSize = 14f
                    typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.instrument_text))
                    setHintTextColor(ContextCompat.getColor(requireContext(), R.color.instrument_text))
                    gravity = Gravity.CENTER; hint = "—"; isSingleLine = true
                    contentDescription = if (baseCell != null) "Угол ${angle.toInt()}°, ветер ${wind.toInt()} узлов"
                        else "Расчётная ячейка, угол ${angle.toInt()}°, ветер ${wind.toInt()} узлов"
                    showSoftInputOnFocus = true; isFocusable = false; isFocusableInTouchMode = false
                    if (baseCell != null) {
                        editableCells[baseCell] = this
                        setText(format(latestGrid[baseCell.row][baseCell.column]))
                        addTextChangedListener(object : android.text.TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                                if (editing && hasFocus()) {
                                    dirty.add(baseCell)
                                    renderInterpolated()
                                }
                            }
                            override fun afterTextChanged(s: android.text.Editable?) {}
                        })
                    } else {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        keyListener = null
                        isClickable = false
                        isLongClickable = false
                    }
                    row.addView(this)
                }
            }
            table.addView(row); rowCells
        }
        val edit = view.findViewById<Button>(R.id.btnPolarEdit)
        val save = view.findViewById<Button>(R.id.btnPolarSave)
        dirty.addAll(drafts.keys)
        drafts.forEach { (cell, value) -> editableCells[cell]?.setText(value) }
        editableCells.values.forEach { it.isFocusable = editing; it.isFocusableInTouchMode = editing }
        renderInterpolated()
        edit.text = if (editing) "Отменить ввод" else "Ручной ввод"
        save.isEnabled = editing
        edit.setOnClickListener {
            if (editing) {
                editing = false; dirty.clear(); drafts = emptyMap()
                editableCells.values.forEach { it.clearFocus() }
                render(PolarStore.grid(requireContext()))
            } else editing = true
            edit.text = if (editing) "Отменить ввод" else "Ручной ввод"
            save.isEnabled = editing
            editableCells.values.forEach { it.isFocusable = editing; it.isFocusableInTouchMode = editing }
            if (editing) {
                cells[0][0].requestFocus()
                (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(cells[0][0], InputMethodManager.SHOW_IMPLICIT)
            } else hideKeyboard(view)
        }
        save.setOnClickListener {
            // Merge only edited cells into the latest grid, preserving records learned meanwhile.
            val merged = PolarStore.grid(requireContext())
            for (cell in dirty) {
                val field = editableCells.getValue(cell)
                val raw = field.text.toString()
                val value = if (raw.isBlank()) 0.0 else DisplayFormat.parseNumber(raw)
                if (value == null || value < 0.0) {
                    field.error = "Введите скорость от 0"; field.requestFocus(); return@setOnClickListener
                }
                merged[cell.row][cell.column] = value
            }
            PolarStore.save(requireContext(), merged)
            editing = false; dirty.clear(); drafts = emptyMap()
            editableCells.values.forEach { it.clearFocus(); it.isFocusable = false; it.isFocusableInTouchMode = false }
            render(merged)
            save.isEnabled = false; edit.text = "Ручной ввод"; hideKeyboard(view)
            Toast.makeText(requireContext(), "Полара сохранена", Toast.LENGTH_SHORT).show()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                PolarStore.revision.collect { render(PolarStore.grid(requireContext())) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        captureDrafts()
        outState.putBoolean("polar_editing", editing)
        outState.putStringArrayList("polar_drafts", ArrayList(drafts.map { (cell, text) ->
            "${cell.row}:${cell.column}:$text"
        }))
    }

    override fun onDestroyView() {
        captureDrafts()
        super.onDestroyView()
    }

    private fun captureDrafts() {
        if (::cells.isInitialized) drafts = dirty.associateWith { editableCells.getValue(it).text.toString() }
    }

    private fun render(grid: Array<DoubleArray>) {
        latestGrid = grid
        if (!::cells.isInitialized) return
        for ((cell, field) in editableCells) {
            if (cell !in dirty && !field.hasFocus()) {
                val text = format(grid[cell.row][cell.column])
                if (field.text.toString() != text) field.setText(text)
            }
        }
        renderInterpolated()
    }

    private fun renderInterpolated() {
        val grid = latestGrid.map { it.clone() }.toTypedArray()
        for (cell in dirty) {
            val text = editableCells.getValue(cell).text.toString()
            grid[cell.row][cell.column] = DisplayFormat.parseNumber(text) ?: 0.0
        }
        for ((row, angle) in PolarTable.displayedAngles.withIndex()) {
            for ((column, wind) in PolarTable.displayedWindSpeeds.withIndex()) {
                if (PolarTable.baseCellAt(angle, wind) != null) continue
                val text = format(PolarTable.interpolate(grid, wind, angle) ?: 0.0)
                val field = cells[row][column]
                if (field.text.toString() != text) field.setText(text)
            }
        }
    }
    private fun header(text: String) = TextView(requireContext()).apply {
        this.text = text; textSize = 12f; gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        setTextColor(ContextCompat.getColor(requireContext(), R.color.instrument_text))
        layoutParams = TableRow.LayoutParams(dp(72), dp(44))
    }
    private fun format(value: Double) = if (value == 0.0) "" else DisplayFormat.decimal(value)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun hideKeyboard(view: View) = (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE)
        as InputMethodManager).hideSoftInputFromWindow(view.windowToken, 0)
}
