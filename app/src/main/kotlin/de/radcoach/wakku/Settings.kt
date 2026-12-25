package de.radcoach.wakku

import android.content.Context
import android.content.SharedPreferences

data class WAkkuSettings(
    /** Kritische Leistung, hier gleich der FTP, in Watt */
    val cp: Int,
    /** W′ in Joule */
    val wPrimeJ: Int,
    /** Warnung unter diesem Prozentwert */
    val alertPct: Int,
)

class Settings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wakku_settings", Context.MODE_PRIVATE)

    fun read(): WAkkuSettings = WAkkuSettings(
        cp = prefs.getInt(KEY_CP, DEFAULT_CP),
        wPrimeJ = prefs.getInt(KEY_WPRIME, DEFAULT_WPRIME_J),
        alertPct = prefs.getInt(KEY_ALERT, DEFAULT_ALERT_PCT),
    )

    fun write(s: WAkkuSettings) {
        prefs.edit()
            .putInt(KEY_CP, s.cp)
            .putInt(KEY_WPRIME, s.wPrimeJ)
            .putInt(KEY_ALERT, s.alertPct)
            .apply()
    }

    companion object {
        const val DEFAULT_CP = 330
        const val DEFAULT_WPRIME_J = 26_400
        const val DEFAULT_ALERT_PCT = 25
        private const val KEY_CP = "cp"
        private const val KEY_WPRIME = "wprime_j"
        private const val KEY_ALERT = "alert_pct"
    }
}
