package com.example.myapplication.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.R
import kotlinx.coroutines.launch

/** Detailed view of measured and calculated values; steering calibration has been removed. */
class DashboardFragment : Fragment(R.layout.fragment_dashboard) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val model = ViewModelProvider(requireActivity())[MainViewModel::class.java]
        fun text(id: Int, value: String) { view.findViewById<TextView>(id).text = value }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.uiState.collect { s ->
                    text(R.id.tvApparentWind, DisplayFormat.windAngle(s.windDirectionDeg))
                    text(R.id.tvWindSide, DisplayFormat.windSide(s.windDirectionDeg))
                    text(R.id.tvTws, DisplayFormat.decimal(s.trueWindSpeed))
                    text(R.id.tvTwd, DisplayFormat.angle(s.trueWindDir))
                    text(R.id.tvTwa, DisplayFormat.angle(s.trueWindAngle))
                    text(R.id.tvBoatSpeed, DisplayFormat.decimal(s.speedKnots))
                    text(R.id.tvCalcSpeed, DisplayFormat.decimal(s.calculatedSpeed))
                    text(R.id.tvDashSog, DisplayFormat.decimal(s.gpsSog))
                    text(R.id.tvCurrent, DisplayFormat.decimal(CurrentAlarm.current(s.speedKnots, s.gpsSog)))
                    text(R.id.tvDashHeading, DisplayFormat.angle(s.headingTrue))
                    text(R.id.tvDashDepth, DisplayFormat.decimal(s.depthMeters))
                }
            }
        }
    }
}
