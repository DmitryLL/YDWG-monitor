package com.example.myapplication.ui

import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.R
import com.example.myapplication.network.UpwindTargetCalculator
import com.example.myapplication.service.NmeaUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class RaceFragment : Fragment(R.layout.fragment_race) {
    private var tone: ToneGenerator? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val model = ViewModelProvider(requireActivity())[MainViewModel::class.java]
        val cell = view.findViewById<View>(R.id.raceCurrentCell)
        val value = view.findViewById<TextView>(R.id.raceCurrent)
        val label = view.findViewById<TextView>(R.id.raceCurrentLabel)
        val upwindSpeedCell = view.findViewById<View>(R.id.raceUpwindSpeedCell)
        val color = ContextCompat.getColor(requireContext(), R.color.instrument_text)
        fun clearAlarm() {
            cell.setBackgroundColor(Color.BLACK)
            value.setTextColor(color); label.setTextColor(color)
            tone?.stopTone()
        }
        fun update(s: NmeaUiState) {
            fun text(id: Int, text: String) { view.findViewById<TextView>(id).text = text }
            text(R.id.raceWind, DisplayFormat.windAngle(s.windDirectionDeg))
            text(R.id.raceWindSide, DisplayFormat.windSide(s.windDirectionDeg))
            val showUpwind = s.upwindSearchEnabled && UpwindTargetCalculator.isUpwind(s.trueWindAngle)
            val upwindVisibility = if (showUpwind) View.VISIBLE else View.GONE
            view.findViewById<View>(R.id.raceUpwindTarget).visibility = upwindVisibility
            view.findViewById<View>(R.id.raceUpwindSpacer).visibility = upwindVisibility
            upwindSpeedCell.visibility = if (showUpwind) View.VISIBLE else View.INVISIBLE
            text(R.id.raceUpwindAngle, DisplayFormat.angle(s.upwindTarget?.apparentAngle))
            text(R.id.raceVmgUp, DisplayFormat.decimal(s.upwindTarget?.vmgUpKnots))
            text(R.id.raceSpeed, DisplayFormat.decimal(s.speedKnots))
            text(R.id.racePolarSpeed, DisplayFormat.decimal(s.calculatedSpeed))
            text(R.id.raceCurrent, DisplayFormat.decimal(CurrentAlarm.current(s.speedKnots, s.gpsSog)))
            text(R.id.raceWindCourse, DisplayFormat.angle(s.trueWindDir))
            text(R.id.raceHeading, DisplayFormat.angle(s.headingTrue))
            text(R.id.raceWindSpeed, DisplayFormat.decimal(s.trueWindSpeed))
            text(R.id.raceDepth, DisplayFormat.decimal(s.depthMeters))
            view.findViewById<View>(R.id.raceRecord).visibility =
                if (SystemClock.elapsedRealtime() < s.recordVisibleUntil) View.VISIBLE else View.INVISIBLE
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.uiState.collect { update(it) } }
        }
        // ViewPager keeps adjacent pages STARTED. Only RESUMED is actually visible to the helmsman.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var lit = false
                var previous = CurrentWarning.NONE
                try {
                    while (true) {
                        val s = model.uiState.value
                        update(s)
                        val warning = if (s.isConnected) CurrentAlarm.warning(CurrentAlarm.current(s.speedKnots, s.gpsSog))
                            else CurrentWarning.NONE
                        lit = if (warning == CurrentWarning.NONE) false else if (warning != previous) true else !lit
                        previous = warning
                        if (lit) {
                            cell.setBackgroundColor(if (warning == CurrentWarning.GREEN) Color.rgb(0, 210, 80) else Color.rgb(255, 65, 65))
                            value.setTextColor(Color.BLACK); label.setTextColor(Color.BLACK)
                            if (s.soundEnabled) {
                                if (tone == null) tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull()
                                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                            }
                        } else clearAlarm()
                        if (!s.soundEnabled) tone?.stopTone()
                        delay(1000L)
                    }
                } finally { clearAlarm(); tone?.release(); tone = null }
            }
        }
    }
}
