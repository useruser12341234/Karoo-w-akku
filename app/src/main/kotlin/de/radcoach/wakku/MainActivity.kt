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
import java.util.Locale
import kotlin.math.roundToInt

/** Einstellungen: FTP, W′ und Warnschwelle. Öffnest du auf dem Karoo über die App-Liste. */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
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

        val cpField = field(root, R.string.label_cp, current.cp.toString(), decimal = false)
        val wField = field(root, R.string.label_wprime, String.format(Locale.GERMANY, "%.1f", current.wPrimeJ / 1000.0), decimal = true)
        val alertField = field(root, R.string.label_alert, current.alertPct.toString(), decimal = false)

        val error = TextView(this).apply {
            setTextColor(0xFFC62F2B.toInt())
            textSize = 15f
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(error)

        root.addView(Button(this).apply {
            setText(R.string.button_save)
            textSize = 18f
            setOnClickListener {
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
                    Toast.makeText(this@MainActivity, R.string.saved, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        })

        // Der Karoo hat keine Android-Navigationsleiste, deshalb ein eigener Knopf zum Verlassen
        root.addView(Button(this).apply {
            setText(R.string.button_close)
            textSize = 18f
            setOnClickListener { finish() }
        })

        root.addView(TextView(this).apply {
            setText(R.string.settings_howto)
            textSize = 15f
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(ScrollView(this).apply { addView(root) })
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
}
