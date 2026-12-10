package com.example.myapplication.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.R
import com.example.myapplication.service.NmeaUiState
import kotlinx.coroutines.launch

/**
 * Вкладка 1 «Датчики» — сырые показания датчиков (курс, ветер, DST800, GPS).
 * Берёт общий [MainViewModel] активности, чтобы все вкладки видели одно состояние.
 */
class SensorsFragment : Fragment(R.layout.fragment_sensors) {

    private lateinit var viewModel: MainViewModel

    private lateinit var tvHeading: TextView
    private lateinit var tvWindSpeed: TextView
    private lateinit var tvWindDir: TextView
    private lateinit var tvWindDirLabel: TextView
    private lateinit var tvSpeed: TextView
    private lateinit var tvDepth: TextView
    private lateinit var tvWaterTemp: TextView
    private lateinit var tvGpsLat: TextView
    private lateinit var tvGpsLon: TextView
    private lateinit var tvGpsSog: TextView
    private lateinit var tvGpsCog: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel = ViewModelProvider(requireActivity())[MainViewModel::class.java]

        tvHeading      = view.findViewById(R.id.tvHeading)
        tvWindSpeed    = view.findViewById(R.id.tvWindSpeed)
        tvWindDir      = view.findViewById(R.id.tvWindDir)
        tvWindDirLabel = view.findViewById(R.id.tvWindDirLabel)
        tvSpeed        = view.findViewById(R.id.tvSpeed)
        tvDepth        = view.findViewById(R.id.tvDepth)
        tvWaterTemp    = view.findViewById(R.id.tvWaterTemp)
        tvGpsLat       = view.findViewById(R.id.tvGpsLat)
        tvGpsLon       = view.findViewById(R.id.tvGpsLon)
        tvGpsSog       = view.findViewById(R.id.tvGpsSog)
        tvGpsCog       = view.findViewById(R.id.tvGpsCog)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { updateUi(it) }
            }
        }
    }

    private fun updateUi(state: NmeaUiState) {
        tvHeading.text   = state.headingTrue?.let { "%.1f°".format(it) } ?: "---"
        tvWindSpeed.text = state.windSpeedKnots?.let { "%.1f".format(it) } ?: "---"
        tvWindDir.text   = DisplayFormat.windAngle(state.windDirectionDeg)
        tvWindDirLabel.text = "от носа • ${DisplayFormat.windSide(state.windDirectionDeg)}"
        tvSpeed.text     = state.speedKnots?.let { "%.1f".format(it) } ?: "---"
        tvDepth.text     = state.depthMeters?.let { "%.1f".format(it) } ?: "---"
        tvWaterTemp.text = state.waterTempC?.let { "%.1f".format(it) } ?: "---"
        tvGpsLat.text    = state.gpsLat?.let { formatCoord(it, isLat = true) } ?: "---"
        tvGpsLon.text    = state.gpsLon?.let { formatCoord(it, isLat = false) } ?: "---"
        tvGpsSog.text    = state.gpsSog?.let { "%.1f".format(it) } ?: "---"
        tvGpsCog.text    = state.gpsCog?.let { "%.0f°".format(it) } ?: "---"
    }
}

/**
 * Десятичные градусы → морской формат: DD°MM.mmm' N/S (широта) или DDD°MM.mmm' E/W (долгота).
 * Знак минус = южная/западная полусфера.
 */
fun formatCoord(deg: Double, isLat: Boolean): String {
    val hemi = if (isLat) (if (deg >= 0) "N" else "S") else (if (deg >= 0) "E" else "W")
    val abs = kotlin.math.abs(deg)
    val d = abs.toInt()
    val minutes = (abs - d) * 60.0
    val fmt = if (isLat) "%02d°%06.3f' %s" else "%03d°%06.3f' %s"
    return fmt.format(d, minutes, hemi)
}
