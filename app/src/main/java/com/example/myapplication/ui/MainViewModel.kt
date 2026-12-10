package com.example.myapplication.ui

import android.app.Application
import android.content.*
import android.os.Build
import android.os.IBinder
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.service.NmeaService
import com.example.myapplication.service.NmeaUiState
import com.example.myapplication.journal.JournalRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private var service: NmeaService? = null
    private var bindingRequested = false
    private var stateJob: Job? = null
    private val _uiState = MutableStateFlow(NmeaUiState())
    val uiState = _uiState.asStateFlow()
    val journalState = JournalRepository.state
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val connected = (binder as NmeaService.LocalBinder).getService()
            service = connected
            stateJob?.cancel()
            stateJob = viewModelScope.launch {
                connected.uiState.collect { _uiState.value = it.copy(isServiceReady = true) }
            }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            service = null; stateJob?.cancel()
            _uiState.value = _uiState.value.copy(isConnected = false, isConnecting = false, isServiceReady = false)
        }
    }

    init {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, NmeaService::class.java)
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent) else ctx.startService(intent)
        bindingRequested = ctx.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    fun connect(host: String, port: Int) = service?.startListening(host, port)
    fun disconnect() = service?.stopListening()
    fun setHeadingCorrection(degrees: Double) = service?.setHeadingCorrection(degrees)
    fun setWindCorrection(degrees: Double) = service?.setWindCorrection(degrees)
    fun setKeelLength(meters: Double) = service?.setKeelLength(meters)
    fun resetSensorOffsets() = service?.resetSensorOffsets()
    fun setSoundEnabled(enabled: Boolean) = service?.setSoundEnabled(enabled)
    fun setUpwindSearchEnabled(enabled: Boolean) = service?.setUpwindSearchEnabled(enabled)

    fun chooseJournalFolder(uri: Uri, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(JournalRepository.chooseFolder(getApplication(), uri)) }
    }

    fun selectJournal(id: String) {
        viewModelScope.launch {
            val result = JournalRepository.select(getApplication(), id)
            result.exceptionOrNull()?.let { JournalRepository.reportError("Не удалось открыть журнал: ${it.message.orEmpty()}") }
        }
    }

    fun exportJournal(id: String, destination: Uri, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(JournalRepository.export(getApplication(), id, destination)) }
    }

    override fun onCleared() {
        stateJob?.cancel()
        if (bindingRequested) getApplication<Application>().unbindService(connection)
        super.onCleared()
    }
}
