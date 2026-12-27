package de.radcoach.wakku

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.min

data class WAkkuState(
    val wbalJ: Double,
    val wPrimeJ: Double,
    val alertPct: Int,
    val rideActive: Boolean,
    /** Form aus Intervals zum Tagesbeginn, wenn bekannt */
    val form: Int? = null,
    /** Abzug auf W′ wegen der Form, 1.0 heißt kein Abzug */
    val formFactor: Double = 1.0,
) {
    val percent: Double get() = WPrimeModel.percent(wbalJ, wPrimeJ)
}

/**
 * Rechnet die ganze Fahrt über im Hintergrund, auch wenn das Datenfeld gerade nicht zu sehen ist.
 * Alles läuft nacheinander auf einem Faden, deshalb braucht der Zustand keine Sperren.
 */
object WPrimeEngine {
    private const val POWER_TIMEOUT_MS = 3_000L
    private const val SAVE_EVERY_S = 5
    private const val RESTORE_MAX_AGE_MS = 15 * 60_000L
    private const val MAX_GAP_S = 3_600
    private const val KEY_WBAL = "wbal_j"
    private const val KEY_ARMED = "armed"
    private const val KEY_SAVED_AT = "saved_at"

    private val initialJ = Settings.DEFAULT_WPRIME_J.toDouble()
    private val _state = MutableStateFlow(WAkkuState(initialJ, initialJ, Settings.DEFAULT_ALERT_PCT, false))
    val state: StateFlow<WAkkuState> = _state.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val engineDispatcher = Dispatchers.Default.limitedParallelism(1)

    private var job: Job? = null
    private var settings: Settings? = null
    private var prefs: SharedPreferences? = null
    private var rideState: RideState? = null
    private var wbal = initialJ
    private val gate = AlertGate()
    private var lastPower = 0.0
    private var lastPowerAt = 0L
    private var secondsSinceSave = 0

    @Synchronized
    fun start(context: Context, karoo: KarooSystemService, onAlert: (Int) -> Unit) {
        if (job?.isActive == true) return
        val appContext = context.applicationContext
        val s = Settings(appContext)
        settings = s
        prefs = appContext.getSharedPreferences("wakku_state", Context.MODE_PRIVATE)
        rideState = null
        val eff = s.effective().settings
        wbal = eff.wPrimeJ.toDouble()
        publish(eff)

        job = CoroutineScope(SupervisorJob() + engineDispatcher).launch {
            launch {
                karoo.consumerFlow<RideState>().collect { onRideState(it) }
            }
            launch {
                karoo.streamDataFlow(DataType.Type.POWER).collect { st ->
                    if (st is StreamState.Streaming) {
                        val p = st.dataPoint.singleValue
                        if (p != null) {
                            lastPower = p
                            lastPowerAt = SystemClock.elapsedRealtime()
                        }
                    }
                }
            }
            var lastTick = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(1_000)
                val now = SystemClock.elapsedRealtime()
                val secs = ((now - lastTick + 500) / 1_000).toInt()
                if (secs <= 0) continue
                lastTick += secs * 1_000L
                tick(min(secs, MAX_GAP_S), now, onAlert)
            }
        }
    }

    @Synchronized
    fun stop() {
        save()
        job?.cancel()
        job = null
    }

    /** Die Werte zum Rechnen, mit FTP, W′ und Form aus Intervals, wenn verbunden */
    private fun currentSettings(): WAkkuSettings = settings?.effective()?.settings
        ?: WAkkuSettings(Settings.DEFAULT_CP, Settings.DEFAULT_WPRIME_J, Settings.DEFAULT_ALERT_PCT)

    private fun onRideState(new: RideState) {
        val old = rideState
        rideState = new
        val s = currentSettings()
        when (new) {
            is RideState.Recording -> when {
                // App wurde mitten in einer Fahrt gestartet: letzten Stand übernehmen
                old == null -> restoreOrReset(s)
                // Neue Fahrt: Akku voll
                old is RideState.Idle -> resetFull(s)
                else -> {}
            }
            is RideState.Paused -> if (old == null) restoreOrReset(s)
            is RideState.Idle -> {
                resetFull(s)
                clearSaved()
            }
        }
        publish(s)
    }

    private fun tick(secs: Int, now: Long, onAlert: (Int) -> Unit) {
        val s = currentSettings()
        val wPrime = s.wPrimeJ.toDouble()
        val cp = s.cp.toDouble()
        if (wbal > wPrime) wbal = wPrime

        when (rideState) {
            is RideState.Recording -> {
                // Fällt der Leistungsmesser länger als 3 Sekunden aus, zählt das wie 0 W
                val power = if (now - lastPowerAt <= POWER_TIMEOUT_MS) lastPower else 0.0
                wbal = WPrimeModel.step(wbal, power, secs, cp, wPrime)
                val pct = WPrimeModel.percent(wbal, wPrime)
                if (gate.update(pct, s.alertPct.toDouble())) {
                    onAlert(floor(pct).toInt().coerceAtLeast(0))
                }
            }
            // In der Pause erholst du dich
            is RideState.Paused -> wbal = WPrimeModel.step(wbal, 0.0, secs, cp, wPrime)
            else -> wbal = wPrime
        }

        publish(s)

        if (isRideActive()) {
            secondsSinceSave += secs
            if (secondsSinceSave >= SAVE_EVERY_S) {
                secondsSinceSave = 0
                save()
            }
        }
    }

    private fun isRideActive(): Boolean = rideState is RideState.Recording || rideState is RideState.Paused

    private fun publish(s: WAkkuSettings) {
        val eff = settings?.effective()
        _state.value = WAkkuState(
            wbal, s.wPrimeJ.toDouble(), s.alertPct, isRideActive(),
            form = eff?.form,
            formFactor = eff?.formFactor ?: 1.0,
        )
    }

    private fun resetFull(s: WAkkuSettings) {
        wbal = s.wPrimeJ.toDouble()
        gate.reset(true)
        secondsSinceSave = 0
    }

    private fun restoreOrReset(s: WAkkuSettings) {
        val p = prefs
        val savedAt = p?.getLong(KEY_SAVED_AT, 0L) ?: 0L
        val age = System.currentTimeMillis() - savedAt
        if (p != null && savedAt > 0L && age in 0..RESTORE_MAX_AGE_MS) {
            val wPrime = s.wPrimeJ.toDouble()
            val saved = p.getFloat(KEY_WBAL, wPrime.toFloat()).toDouble()
            // Während die App aus war, wird Erholung angenommen (0 W)
            val gapSecs = min((age / 1_000).toInt(), MAX_GAP_S)
            wbal = WPrimeModel.step(min(saved, wPrime), 0.0, gapSecs, s.cp.toDouble(), wPrime)
            gate.reset(p.getBoolean(KEY_ARMED, true))
        } else {
            resetFull(s)
        }
    }

    private fun save() {
        val p = prefs ?: return
        val st = _state.value
        if (!st.rideActive) return
        p.edit()
            .putFloat(KEY_WBAL, st.wbalJ.toFloat())
            .putBoolean(KEY_ARMED, gate.armed)
            .putLong(KEY_SAVED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun clearSaved() {
        prefs?.edit()?.clear()?.apply()
    }
}
