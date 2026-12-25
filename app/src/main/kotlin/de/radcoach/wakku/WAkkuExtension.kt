package de.radcoach.wakku

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.PlayBeepPattern

class WAkkuExtension : KarooExtension("w-akku", "1.0") {

    private val karooSystem by lazy { KarooSystemService(this) }

    override val types: List<DataTypeImpl> by lazy {
        listOf(WAkkuDataType(extension))
    }

    override fun onCreate() {
        super.onCreate()
        karooSystem.connect { connected ->
            if (connected) {
                WPrimeEngine.start(this@WAkkuExtension, karooSystem) { pct -> showLowAlert(pct) }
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
        WPrimeEngine.stop()
        karooSystem.disconnect()
        super.onDestroy()
    }
}
