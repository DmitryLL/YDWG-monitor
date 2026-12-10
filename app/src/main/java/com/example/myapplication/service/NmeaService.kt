package com.example.myapplication.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.myapplication.MainActivity
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.NmeaRecord
import com.example.myapplication.network.*
import com.example.myapplication.journal.JournalEntry
import com.example.myapplication.journal.JournalFileWriter
import com.example.myapplication.journal.JournalRepository
import com.example.myapplication.journal.JournalSchedule
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class NmeaUiState(
    val isConnected: Boolean = false, val isConnecting: Boolean = false, val isServiceReady: Boolean = false,
    val headingTrue: Double? = null,
    /** Corrected apparent angle from the bow; negative = port, positive = starboard. */
    val windDirectionDeg: Double? = null,
    val windSpeedKnots: Double? = null, val speedKnots: Double? = null,
    val depthMeters: Double? = null, val waterTempC: Double? = null,
    val gpsLat: Double? = null, val gpsLon: Double? = null,
    val gpsSog: Double? = null, val gpsCog: Double? = null,
    val trueWindSpeed: Double? = null, val trueWindDir: Double? = null,
    val trueWindAngle: Double? = null, val calculatedSpeed: Double? = null,
    val northOffsetDeg: Double = 0.0, val windOffsetDeg: Double = 0.0,
    val keelLengthM: Double = 0.0, val soundEnabled: Boolean = true,
    val recordVisibleUntil: Long = 0L, val errorMessage: String? = null,
    val upwindSearchEnabled: Boolean = false, val upwindTarget: UpwindTarget? = null
)

/** Receives Yacht Devices RAW over TCP and keeps recording while the screen is closed. */
class NmeaService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionJob: Job? = null
    private val readings = InstrumentReadings()
    private val tracker = PolarRecordTracker()
    private val lastWrite = mutableMapOf<String, Long>()
    private var north = 0.0
    private var wind = 0.0
    private var keel = 0.0
    private var sound = true
    private var upwindSearchEnabled = false
    private var recordUntil = 0L
    private var recordRevision = 0L
    private val _uiState = MutableStateFlow(NmeaUiState())
    val uiState = _uiState.asStateFlow()
    private fun prefs() = getSharedPreferences("ydwg_settings", Context.MODE_PRIVATE)

    inner class LocalBinder : Binder() { fun getService() = this@NmeaService }
    override fun onBind(intent: Intent): IBinder = LocalBinder()

    override fun onCreate() {
        super.onCreate()
        // Previous offsets were SUBTRACTED. Migrate their signs once, without losing calibration.
        val p = prefs()
        if (!p.getBoolean("additive_offsets_v2", false)) {
            p.edit().putFloat("north_offset", -p.getFloat("north_offset", 0f))
                .putFloat("wind_offset", -p.getFloat("wind_offset", 0f))
                .putBoolean("additive_offsets_v2", true).apply()
        }
        north = p.getFloat("north_offset", 0f).toDouble()
        wind = p.getFloat("wind_offset", 0f).toDouble()
        keel = p.getFloat("keel_length", 0f).toDouble()
        sound = p.getBoolean("sound_enabled", true)
        upwindSearchEnabled = p.getBoolean("upwind_search_enabled", false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel("nmea_channel", "YDWG", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
        startForeground(1, notification("Ожидание подключения"))
        refresh()
        serviceScope.launch {
            try { JournalRepository.initialize(applicationContext) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { JournalRepository.reportError("Не удалось открыть журнал: ${e.message.orEmpty()}") }
        }
    }

    fun setHeadingCorrection(degrees: Double) {
        require(degrees.isFinite() && degrees in -360.0..360.0)
        north = degrees
        prefs().edit().putFloat("north_offset", degrees.toFloat()).apply()
        tracker.reset(); refresh()
    }
    fun setWindCorrection(degrees: Double) {
        require(degrees.isFinite() && degrees in -360.0..360.0)
        wind = degrees
        prefs().edit().putFloat("wind_offset", degrees.toFloat()).apply()
        tracker.reset(); refresh()
    }
    fun setKeelLength(meters: Double) {
        require(meters.isFinite() && meters >= 0.0)
        keel = meters
        prefs().edit().putFloat("keel_length", meters.toFloat()).apply()
        refresh()
    }
    fun setSoundEnabled(enabled: Boolean) {
        sound = enabled
        prefs().edit().putBoolean("sound_enabled", enabled).apply()
        refresh()
    }

    fun setUpwindSearchEnabled(enabled: Boolean) {
        upwindSearchEnabled = enabled
        prefs().edit().putBoolean("upwind_search_enabled", enabled).apply()
        refresh()
    }
    fun resetSensorOffsets() {
        north = 0.0; wind = 0.0; keel = 0.0
        prefs().edit().putFloat("north_offset", 0f).putFloat("wind_offset", 0f)
            .putFloat("keel_length", 0f).apply()
        tracker.reset(); refresh()
    }

    fun startListening(host: String, port: Int) {
        stopListening()
        _uiState.value = _uiState.value.copy(isConnecting = true)
        notifyStatus("Подключение к $host:$port")
        sessionJob = serviceScope.launch {
            var journalWriter: JournalFileWriter? = null
            val connectionWakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "YDWG:NmeaService:Journal")
                .apply { setReferenceCounted(false) }
            try {
                coroutineScope {
                    launch {
                        while (isActive) { refresh(learn = true); delay(1000L) }
                    }
                    val dao = AppDatabase.getInstance(applicationContext).nmeaDao()
                    dao.deleteOlderThan(System.currentTimeMillis() - 7L*24*60*60*1000)
                    NmeaTcpClient(host, port).receive {
                        _uiState.value = _uiState.value.copy(isConnected = true, isConnecting = false)
                        notifyStatus("$host:$port")
                        launch(start = CoroutineStart.UNDISPATCHED) {
                            while (isActive) {
                                // Bounded leases prevent a stale lock if a session ever fails to terminate cleanly.
                                connectionWakeLock.acquire(60000L)
                                delay(30000L)
                            }
                        }
                        val connectedAt = System.currentTimeMillis()
                        val connectedAtMonotonic = SystemClock.elapsedRealtime()
                        // Folder providers can be slow. Start storage independently so TCP reception continues.
                        launch(start = CoroutineStart.UNDISPATCHED) {
                            try {
                                // Retain the writer even if disconnect happens during folder creation.
                                withContext(NonCancellable) {
                                    journalWriter = JournalRepository.start(applicationContext, connectedAt)
                                }
                                journalWriter?.let { writer ->
                                    val schedule = JournalSchedule(connectedAtMonotonic)
                                    while (isActive) {
                                        delay(250L)
                                        val now = SystemClock.elapsedRealtime()
                                        if (schedule.isDue(now)) {
                                            val snapshot = readings.snapshot(now, north, wind, keel)
                                            JournalRepository.append(writer,
                                                JournalEntry.from(snapshot, System.currentTimeMillis()))
                                        }
                                    }
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) {
                                JournalRepository.reportError("Не удалось создать журнал: ${e.message.orEmpty()}")
                            }
                        }
                    }.collect { sentence ->
                        val data = NmeaParser.parse(sentence) // no heading: apparent wind stays relative to bow
                        val now = SystemClock.elapsedRealtime()
                        readings.accept(data, now)
                        data.forEach {
                            if (lastWrite[it.type] == null || now - lastWrite.getValue(it.type) >= 1000L) {
                                lastWrite[it.type] = now
                                dao.insert(NmeaRecord(timestamp = System.currentTimeMillis(), type = it.type,
                                    value = it.value, unit = it.unit, rawSentence = sentence))
                            }
                        }
                    }
                    // An orderly TCP EOF is a disconnect too; cancel the ticker along with the session.
                    throw java.io.EOFException("Шлюз закрыл соединение")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("NmeaService", "Приём данных остановлен", e)
                readings.clear(); tracker.reset(); recordUntil = 0L
                _uiState.value = NmeaUiState(errorMessage = e.message ?: "Ошибка подключения")
                refresh()
                notifyStatus("Ошибка подключения")
            } finally {
                if (connectionWakeLock.isHeld) connectionWakeLock.release()
                journalWriter?.let { writer ->
                    withContext(NonCancellable) { JournalRepository.finish(writer) }
                }
            }
        }
    }

    fun stopListening() {
        sessionJob?.cancel(); sessionJob = null
        readings.clear(); tracker.reset(); lastWrite.clear(); recordUntil = 0L
        _uiState.value = NmeaUiState()
        refresh(); notifyStatus("Остановлено")
    }

    private fun refresh(learn: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val s = readings.snapshot(now, north, wind, keel)
        var grid = PolarStore.grid(this)
        var calculated = if (s.trueWindSpeed != null && s.trueWindAngle != null)
            PolarTable.interpolate(grid, s.trueWindSpeed, s.trueWindAngle) else null
        val revision = PolarStore.revision.value
        if (revision != recordRevision) { tracker.reset(); recordRevision = revision }
        if (learn) {
            val cell = if (readings.freshForRecord(now) && s.trueWindSpeed != null && s.trueWindAngle != null)
                PolarTable.nearestCell(s.trueWindSpeed, s.trueWindAngle) else null
            val cellSpeed = cell?.let { grid[it.row][it.column] } ?: 0.0
            // Empty cells can be learned from a valid 30-second run, but gaps aren't displayed as zero.
            val threshold = calculated ?: cellSpeed
            val record = tracker.sample(now, cell, s.boatSpeed, threshold, cellSpeed)
            if (record != null && PolarStore.record(this, record)) {
                recordUntil = now + 5000L
                recordRevision = PolarStore.revision.value
                grid = PolarStore.grid(this)
                calculated = PolarTable.interpolate(grid, s.trueWindSpeed!!, s.trueWindAngle!!)
            }
        }
        _uiState.value = _uiState.value.copy(
            headingTrue = s.heading, windDirectionDeg = s.apparentAngle, windSpeedKnots = s.apparentSpeed,
            speedKnots = s.boatSpeed, depthMeters = s.depth, waterTempC = s.waterTemperature,
            gpsLat = s.latitude, gpsLon = s.longitude, gpsSog = s.sog, gpsCog = s.cog,
            trueWindSpeed = s.trueWindSpeed, trueWindDir = s.trueWindDirection, trueWindAngle = s.trueWindAngle,
            calculatedSpeed = calculated, northOffsetDeg = north, windOffsetDeg = wind,
            keelLengthM = keel, soundEnabled = sound, recordVisibleUntil = recordUntil,
            upwindSearchEnabled = upwindSearchEnabled,
            upwindTarget = if (upwindSearchEnabled) {
                UpwindTargetCalculator.calculate(grid, s.trueWindSpeed, s.trueWindAngle)
            } else null
        )
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "nmea_channel").setContentTitle("YDWG")
            .setContentText(text).setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(open).setOngoing(true).build()
    }
    private fun notifyStatus(text: String) =
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(1, notification(text))

    override fun onDestroy() { serviceScope.cancel(); super.onDestroy() }
}
