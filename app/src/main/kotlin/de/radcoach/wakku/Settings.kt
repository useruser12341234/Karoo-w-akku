package de.radcoach.wakku

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.roundToInt

data class WAkkuSettings(
    /** Kritische Leistung, hier gleich der FTP, in Watt */
    val cp: Int,
    /** W′ in Joule */
    val wPrimeJ: Int,
    /** Warnung unter diesem Prozentwert */
    val alertPct: Int,
)

/** Was die App gerade wirklich zum Rechnen nimmt, und woher es kommt. */
data class EffectiveSettings(
    val settings: WAkkuSettings,
    /** true, wenn FTP und W′ aus Intervals stammen */
    val fromIntervals: Boolean,
    /** W′ vor dem Abzug für die Form, in Joule */
    val baseWPrimeJ: Int,
    /** Form (Fitness minus Ermüdung) zum Tagesbeginn, wenn bekannt */
    val form: Int?,
    /** Faktor auf W′ wegen der Form, 1.0 heißt kein Abzug */
    val formFactor: Double,
    /** Der Tag, zu dessen Beginn die Form gilt, als yyyy-MM-dd */
    val formDay: String?,
)

class Settings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wakku_settings", Context.MODE_PRIVATE)
    val icu = IcuStore(context)

    /** Die von Hand eingetragenen Werte */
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

    /**
     * Die Werte zum Rechnen: Ist Intervals verbunden und abgerufen, kommen FTP und W′ von dort,
     * und W′ wird bei müder Form gekürzt. Sonst gelten die Werte von Hand.
     */
    fun effective(nowMs: Long = System.currentTimeMillis()): EffectiveSettings {
        val manual = read()
        val cached = icu.cached()
        val useIcu = icu.hasKey() && cached != null
        val cp = if (useIcu && cached!!.ftp != null) cached.ftp!! else manual.cp
        val baseW = if (useIcu && cached!!.wPrimeJ != null) cached.wPrimeJ!! else manual.wPrimeJ
        // Eine Form, die älter als 3 Tage ist, sagt nichts mehr über heute
        val form = if (useIcu && cached!!.form != null && nowMs - cached.syncedAt <= FORM_MAX_AGE_MS) cached.form else null
        val factor = if (form != null) WPrimeModel.formFactor(form) else 1.0
        return EffectiveSettings(
            settings = WAkkuSettings(cp, (baseW * factor).roundToInt(), manual.alertPct),
            fromIntervals = useIcu && (cached!!.ftp != null || cached.wPrimeJ != null),
            baseWPrimeJ = baseW,
            form = form,
            formFactor = factor,
            formDay = if (form != null) cached?.formDay else null,
        )
    }

    companion object {
        const val DEFAULT_CP = 330
        const val DEFAULT_WPRIME_J = 26_400
        const val DEFAULT_ALERT_PCT = 25
        private const val KEY_CP = "cp"
        private const val KEY_WPRIME = "wprime_j"
        private const val KEY_ALERT = "alert_pct"
        private const val FORM_MAX_AGE_MS = 3L * 24 * 3_600_000
    }
}

/** Was zuletzt aus Intervals kam */
data class IcuValues(
    val ftp: Int?,
    val wPrimeJ: Int?,
    val form: Int?,
    val syncedAt: Long,
    /** Der Tag, zu dessen Beginn die Form gilt, als yyyy-MM-dd */
    val formDay: String? = null,
)

/** Speichert den Intervals-Schlüssel und die zuletzt abgerufenen Werte, nur auf dem Karoo. */
class IcuStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wakku_icu", Context.MODE_PRIVATE)

    fun hasKey(): Boolean = !prefs.getString(KEY_API, null).isNullOrBlank()

    fun apiKey(): String? = prefs.getString(KEY_API, null)?.takeIf { it.isNotBlank() }

    fun setKey(key: String) {
        prefs.edit().putString(KEY_API, key.trim()).remove(KEY_SYNCED_AT).remove(KEY_ERROR).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    fun cached(): IcuValues? {
        val at = prefs.getLong(KEY_SYNCED_AT, 0L)
        if (at <= 0L) return null
        fun optInt(k: String): Int? = if (prefs.contains(k)) prefs.getInt(k, 0) else null
        return IcuValues(optInt(KEY_FTP), optInt(KEY_WPRIME), optInt(KEY_FORM), at, prefs.getString(KEY_FORM_DAY, null))
    }

    fun saveValues(v: IcuValues) {
        val e = prefs.edit()
        if (v.ftp != null) e.putInt(KEY_FTP, v.ftp) else e.remove(KEY_FTP)
        if (v.wPrimeJ != null) e.putInt(KEY_WPRIME, v.wPrimeJ) else e.remove(KEY_WPRIME)
        if (v.form != null) e.putInt(KEY_FORM, v.form) else e.remove(KEY_FORM)
        if (v.formDay != null) e.putString(KEY_FORM_DAY, v.formDay) else e.remove(KEY_FORM_DAY)
        e.putLong(KEY_SYNCED_AT, v.syncedAt).remove(KEY_ERROR).apply()
    }

    fun lastError(): String? = prefs.getString(KEY_ERROR, null)

    fun saveError(msg: String) {
        prefs.edit().putString(KEY_ERROR, msg).apply()
    }

    private companion object {
        const val KEY_API = "api_key"
        const val KEY_FTP = "ftp"
        const val KEY_WPRIME = "wprime_j"
        const val KEY_FORM = "form"
        const val KEY_FORM_DAY = "form_day"
        const val KEY_SYNCED_AT = "synced_at"
        const val KEY_ERROR = "error"
    }
}
