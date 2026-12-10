package com.example.myapplication.ui

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.R
import com.example.myapplication.service.NmeaUiState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.launch

class CalibrationFragment : Fragment(R.layout.fragment_calibration) {
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val viewModel = ViewModelProvider(requireActivity())[MainViewModel::class.java]
            viewModel.chooseJournalFolder(uri) { result ->
                context?.let { ctx -> Toast.makeText(ctx, if (result.isSuccess)
                    "Папка сохранена. Новые журналы будут создаваться в ней при подключении."
                    else "Не удалось выбрать папку: ${result.exceptionOrNull()?.message.orEmpty()}", Toast.LENGTH_LONG).show() }
            }
        }
    }
    private lateinit var model: MainViewModel
    private lateinit var host: EditText
    private lateinit var port: EditText
    private lateinit var connect: Button
    private lateinit var status: TextView
    private lateinit var headingButton: Button
    private lateinit var windButton: Button
    private lateinit var keelButton: Button
    private lateinit var resetButton: Button
    private lateinit var sound: SwitchMaterial
    private lateinit var upwindSearch: SwitchMaterial
    private lateinit var headingValue: TextView
    private lateinit var windValue: TextView
    private lateinit var keelValue: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        model = ViewModelProvider(requireActivity())[MainViewModel::class.java]
        val prefs = requireContext().getSharedPreferences("ydwg_settings", Context.MODE_PRIVATE)
        host = view.findViewById(R.id.etHost); port = view.findViewById(R.id.etPort)
        connect = view.findViewById(R.id.btnConnect); status = view.findViewById(R.id.tvStatus)
        headingButton = view.findViewById(R.id.btnHeadingCorrection)
        windButton = view.findViewById(R.id.btnWindCorrection)
        keelButton = view.findViewById(R.id.btnKeelCorrection)
        resetButton = view.findViewById(R.id.btnResetOffsets)
        headingValue = view.findViewById(R.id.tvNorthOffset)
        windValue = view.findViewById(R.id.tvWindOffset)
        keelValue = view.findViewById(R.id.tvKeelValue)
        sound = view.findViewById(R.id.switchSound)
        upwindSearch = view.findViewById(R.id.switchUpwindSearch)
        host.setText(prefs.getString("gateway_host", "192.168.4.1"))
        port.setText(prefs.getInt("gateway_port", 1457).toString())

        val theme = view.findViewById<SwitchMaterial>(R.id.switchTheme)
        theme.isChecked = prefs.getBoolean("dark_mode", false)
        theme.setOnCheckedChangeListener { _, night ->
            prefs.edit().putBoolean("dark_mode", night).apply()
            AppCompatDelegate.setDefaultNightMode(if (night) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
        }
        sound.setOnCheckedChangeListener { _, enabled ->
            if (model.uiState.value.soundEnabled != enabled) model.setSoundEnabled(enabled)
        }
        upwindSearch.setOnCheckedChangeListener { _, enabled ->
            if (model.uiState.value.upwindSearchEnabled != enabled) model.setUpwindSearchEnabled(enabled)
        }
        connect.setOnClickListener {
            val state = model.uiState.value
            if (state.isConnected || state.isConnecting) model.disconnect() else {
                val address = host.text.toString().trim()
                val number = port.text.toString().toIntOrNull()
                if (address.isBlank()) { host.error = "Введите адрес шлюза"; return@setOnClickListener }
                if (number == null || number !in 1..65535) { port.error = "Порт от 1 до 65535"; return@setOnClickListener }
                prefs.edit().putString("gateway_host", address).putInt("gateway_port", number).apply()
                (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken, 0)
                model.connect(address, number)
            }
        }
        headingButton.setOnClickListener {
            editNumber("Поправка магнитного курса, °", model.uiState.value.northOffsetDeg, true,
                -360.0..360.0, model::setHeadingCorrection)
        }
        windButton.setOnClickListener {
            editNumber("Поправка направления ветра, °", model.uiState.value.windOffsetDeg, true,
                -360.0..360.0, model::setWindCorrection)
        }
        keelButton.setOnClickListener {
            editNumber("Поправка глубины под килем, м", model.uiState.value.keelLengthM, false,
                0.0..100.0, model::setKeelLength)
        }
        resetButton.setOnClickListener { model.resetSensorOffsets() }
        view.findViewById<Button>(R.id.btnJournalFolder).setOnClickListener {
            val saved = prefs.getString("journal_folder_uri", null)?.let(Uri::parse)
            folderPicker.launch(saved)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.journalState.collect { journal ->
                    view.findViewById<TextView>(R.id.tvJournalFolder).text = journal.folderLabel
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.uiState.collect { update(it) }
            }
        }
    }

    private fun editNumber(title: String, current: Double, signed: Boolean,
                           range: ClosedFloatingPointRange<Double>, apply: (Double) -> Unit?) {
        val input = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or
                (if (signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0)
            setText(DisplayFormat.decimal(current)); selectAll()
            setPadding(32, 16, 32, 16)
        }
        val dialog = MaterialAlertDialogBuilder(requireContext()).setTitle(title).setView(input)
            .setPositiveButton("Сохранить", null).setNegativeButton("Отмена", null).create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = DisplayFormat.parseNumber(input.text.toString())
                if (value == null || value !in range) {
                    input.error = "Введите число от ${range.start} до ${range.endInclusive}"
                } else { apply(value); dialog.dismiss() }
            }
            input.requestFocus()
            input.postDelayed({
                if (dialog.isShowing) (requireContext().getSystemService(Context.INPUT_METHOD_SERVICE)
                    as InputMethodManager).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }, 150)
        }
        dialog.show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    }

    private fun update(state: NmeaUiState) {
        status.text = state.errorMessage?.let { "Ошибка: $it" } ?: when {
            state.isConnecting -> "Подключение…"
            state.isConnected -> "● Подключено"
            else -> "○ Отключено"
        }
        connect.text = when {
            state.isConnecting -> "Отменить подключение"
            state.isConnected -> "Отключить"
            else -> "Подключить"
        }
        listOf(connect, headingButton, windButton, keelButton, resetButton, sound).forEach { it.isEnabled = state.isServiceReady }
        host.isEnabled = !state.isConnected && !state.isConnecting
        port.isEnabled = host.isEnabled
        headingValue.text = "Поправка: ${DisplayFormat.decimal(state.northOffsetDeg)}°"
        windValue.text = "Поправка: ${DisplayFormat.decimal(state.windOffsetDeg)}°"
        keelValue.text = "Вычитаем из глубины: ${DisplayFormat.decimal(state.keelLengthM)} м"
        sound.isChecked = state.soundEnabled
        upwindSearch.isEnabled = state.isServiceReady
        upwindSearch.isChecked = state.upwindSearchEnabled
    }
}
