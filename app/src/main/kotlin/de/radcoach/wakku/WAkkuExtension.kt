package de.radcoach.wakku

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.PlayBeepPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WAkkuExtension : KarooExtension("w-akku", "1.0") {

    private val karooSystem by lazy { KarooSystemService(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    override val types: List<DataTypeImpl> by lazy {
        listOf(WAkkuDataType(extension))
    }

    override fun onCreate() {
        super.onCreate()
        karooSystem.connect { connected ->
            if (connected) {
                WPrimeEngine.start(this@WAkkuExtension, karooSystem) { pct -> showLowAlert(pct) }
                startIntervalsSync()
            }
        }
    }

    /** Holt FTP, W′ und Form beim Start und dann alle 2 Stunden, aber nie während einer Fahrt. */
    private fun startIntervalsSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                if (!WPrimeEngine.state.value.rideActive && IcuStore(this@WAkkuExtension).hasKey()) {
                    IntervalsSync.sync(this@WAkkuExtension, karooSystem)
                }
                delay(SYNC_EVERY_MS)
            }
        }
    }

    private fun showLowAlert(pct: Int) {
        karooSystem.dispatch(
            InRideAlert(
                id = "w-akku-low",
                icon = R.drawable.ic_wakku,
                title = getString(R.string.alert_title, pct),
                detail = getString(R.string.alert_detail),
                autoDismissMs = 6_000L,
                backgroundColor = R.color.alert_red,
                textColor = R.color.white,
            ),
        )
        karooSystem.dispatch(
            PlayBeepPattern(
                listOf(
                    PlayBeepPattern.Tone(2_800, 150),
                    PlayBeepPattern.Tone(null, 100),
                    PlayBeepPattern.Tone(2_800, 150),
                ),
            ),
        )
    }

    override fun onDestroy() {
        scope.cancel()
        WPrimeEngine.stop()
        karooSystem.disconnect()
        super.onDestroy()
    }

    private companion object {
        const val SYNC_EVERY_MS = 2L * 3_600_000
    }
}
