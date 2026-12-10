package com.example.myapplication.ui

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

class TabsAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {
    val titles = listOf("Датчики", "Диаграмма", "Полара", "Калибровка", "Гонка", "Судовой журнал")
    override fun getItemCount() = titles.size
    override fun createFragment(position: Int): Fragment = when (position) {
        0 -> SensorsFragment()
        1 -> DashboardFragment()
        2 -> PolarFragment()
        3 -> CalibrationFragment()
        4 -> RaceFragment()
        5 -> JournalFragment()
        else -> error("Неизвестная вкладка")
    }
}
