package de.radcoach.wakku

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.hammerhead.karooext.KarooSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Einstellungen: Verbindung zu Intervals, FTP, W′ und Warnschwelle.
 * Öffnest du auf dem Karoo über die App-Liste.
 *
 * Den Intervals-Schlüssel kannst du auch vom Computer schicken, statt ihn am Karoo zu tippen:
 *   adb shell am start -n de.radcoach.wakku/.MainActivity --es icu_key DEIN_SCHLUESSEL
 */
class MainActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val karoo by lazy { KarooSystemService(this) }

    @Volatile private var connected = false
    @Volatile private var syncWhenConnected = false

    private lateinit var settings: Settings
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        val current = settings.read()
        val pad = dp(20)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            setText(R.string.settings_title)
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            setText(R.string.settings_intro)
            textSize = 16f
            setPadding(0, dp(8), 0, dp(12))
        })

        // Intervals.icu
        root.addView(heading(R.string.section_icu))
        root.addView(TextView(this).apply {
            setText(R.string.icu_intro)
            textSize = 15f
        })
        status = TextView(this).apply {
            textSize = 17f
            setPadding(0, dp(10), 0, dp(4))
        }
        root.addView(status)
        val keyField = EditText(this).apply {
            setHint(R.string.icu_key_hint)
            textSize = 18f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(keyField)
        root.addView(button(R.string.button_icu_save) {
            val key = keyField.text.toString().trim()
            if (key.isNotEmpty()) {
                settings.icu.setKey(key)
                keyField.setText("")
                runSync()
            }
        })
        root.addView(button(R.string.button_icu_sync) { runSync() })
        root.addView(button(R.string.button_icu_clear) {
            settings.icu.clear()
            showStatus()
        })

        // Werte von Hand
        root.addView(heading(R.string.section_manual))
        root.addView(TextView(this).apply {
            setText(R.string.manual_intro)
            textSize = 15f
        })
        val cpField = field(root, R.string.label_cp, current.cp.toString(), decimal = false)
        val wField = field(root, R.string.label_wprime, String.format(Locale.GERMANY, "%.1f", current.wPrimeJ / 1000.0), decimal = true)
        val alertField = field(root, R.string.label_alert, current.alertPct.toString(), decimal = false)

        val error = TextView(this).apply {
            setTextColor(0xFFC62F2B.toInt())
            textSize = 15f
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(error)

        root.addView(button(R.string.button_save) {
            val cp = cpField.text.toString().trim().toIntOrNull()
            val wKj = wField.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val alert = alertField.text.toString().trim().toIntOrNull()
            val problem = when {
                cp == null || cp !in 100..600 -> getString(R.string.error_cp)
                wKj == null || wKj < 5.0 || wKj > 60.0 -> getString(R.string.error_wprime)
                alert == null || alert !in 5..80 -> getString(R.string.error_alert)
                else -> null
            }
            if (problem != null) {
                error.text = problem
            } else {
                error.text = ""
                settings.write(WAkkuSettings(cp!!, (wKj!! * 1000).roundToInt(), alert!!))
                Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
                finish()
            }
        })

        // Der Karoo hat keine Android-Navigationsleiste, deshalb ein eigener Knopf zum Verlassen
        root.addView(button(R.string.button_close) { finish() })

        root.addView(TextView(this).apply {
            setText(R.string.settings_howto)
            textSize = 15f
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(ScrollView(this).apply { addView(root) })

        // Schlüssel vom Computer per adb
        intent?.getStringExtra(EXTRA_KEY)?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            settings.icu.setKey(key)
            intent.removeExtra(EXTRA_KEY)
            syncWhenConnected = true
        }

        showStatus()
        karoo.connect { ok ->
            connected = ok
            if (ok && syncWhenConnected) {
                syncWhenConnected = false
                runOnUiThread { runSync() }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        karoo.disconnect()
        super.onDestroy()
    }

    private fun runSync() {
        if (!settings.icu.hasKey()) {
            showStatus()
            return
        }
        if (!connected) {
            syncWhenConnected = true
            status.setText(R.string.icu_not_ready)
            return
        }
        status.setText(R.string.icu_busy)
        scope.launch {
            val result = withContext(Dispatchers.IO) { IntervalsSync.sync(this@MainActivity, karoo) }
            showStatus()
            if (result is IntervalsSync.Result.Ok) {
                Toast.makeText(this@MainActivity, R.string.icu_ok_toast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showStatus() {
        val icu = settings.icu
        if (!icu.hasKey()) {
            status.setText(R.string.icu_status_none)
            return
        }
        val lines = mutableListOf<String>()
        val cached = icu.cached()
        if (cached == null) {
            lines += getString(R.string.icu_status_never)
        } else {
            val eff = settings.effective()
            val time = SimpleDateFormat("dd.MM., HH:mm", Locale.GERMANY).format(Date(cached.syncedAt))
            lines += getString(R.string.icu_status_ok, time)
            lines += getString(
                R.string.icu_values,
                cached.ftp?.toString() ?: "–",
                cached.wPrimeJ?.let { kj(it) } ?: "–",
            )
            val form = eff.form
            if (form != null) {
                lines += getString(R.string.icu_form_day, dayLabel(eff.formDay), signed(form))
                lines += if (eff.formFactor < 1.0) {
                    getString(
                        R.string.icu_form_cut,
                        (eff.formFactor * 100).roundToInt().toString(),
                        kj(eff.settings.wPrimeJ),
                    )
                } else {
                    getString(R.string.icu_form_nocut)
                }
            } else {
                lines += getString(R.string.icu_form_unknown)
            }
        }
        icu.lastError()?.let { lines += getString(R.string.icu_error, it) }
        status.text = lines.joinToString("\n")
    }

    private fun kj(joule: Int): String = String.format(Locale.GERMANY, "%.1f", joule / 1000.0)

    private fun signed(v: Int): String = if (v > 0) "+$v" else v.toString().replace('-', '−')

    /** "2026-12-27" wird zu "27.12." */
    private fun dayLabel(day: String?): String {
        val d = day ?: return getString(R.string.icu_today)
        val parts = d.split("-")
        return if (parts.size == 3) "${parts[2]}.${parts[1]}." else d
    }

    private fun heading(text: Int): TextView = TextView(this).apply {
        setText(text)
        textSize = 20f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(18), 0, dp(4))
    }

    private fun button(text: Int, onClick: () -> Unit): Button = Button(this).apply {
        setText(text)
        textSize = 18f
        setOnClickListener { onClick() }
    }

    private fun field(root: LinearLayout, label: Int, value: String, decimal: Boolean): EditText {
        root.addView(TextView(this).apply {
            setText(label)
            textSize = 15f
            setPadding(0, dp(10), 0, 0)
        })
        val edit = EditText(this).apply {
            setText(value)
            textSize = 20f
            setSingleLine(true)
            inputType = if (decimal) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else {
                InputType.TYPE_CLASS_NUMBER
            }
        }
        root.addView(edit)
        return edit
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val EXTRA_KEY = "icu_key"
    }
}
