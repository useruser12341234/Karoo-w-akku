package de.radcoach.wakku

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** Das Datenfeld „W′-Akku“: als Zahl in Prozent und als Akku-Grafik. */
class WAkkuDataType(extension: String) : DataTypeImpl(extension, "w-akku") {

    override fun startStream(emitter: Emitter<StreamState>) {
        val job = CoroutineScope(Dispatchers.IO).launch {
            WPrimeEngine.state.collect { s ->
                emitter.onNext(
                    StreamState.Streaming(
                        DataPoint(
                            dataTypeId,
                            values = mapOf(DataType.Field.SINGLE to s.percent.roundToInt().toDouble()),
                        ),
                    ),
                )
            }
        }
        emitter.setCancellable { job.cancel() }
    }

    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        emitter.onNext(UpdateGraphicConfig(showHeader = true))
        val job = CoroutineScope(Dispatchers.IO).launch {
            if (config.preview) {
                val w = Settings.DEFAULT_WPRIME_J.toDouble()
                emitter.updateView(BatteryView.build(context, config, WAkkuState(w * 0.75, w, Settings.DEFAULT_ALERT_PCT, false)))
                awaitCancellation()
            } else {
                WPrimeEngine.state.collect { s ->
                    emitter.updateView(BatteryView.build(context, config, s))
                    // Der Karoo nimmt höchstens ein Bild pro Sekunde an
                    delay(1_000)
                }
            }
        }
        emitter.setCancellable { job.cancel() }
    }
}

object BatteryView {
    fun build(context: Context, config: ViewConfig, s: WAkkuState): RemoteViews {
        val pct = s.percent
        val fill = pct.roundToInt().coerceIn(0, 100)
        val bar = when {
            pct >= 50.0 -> R.id.bar_green
            pct >= s.alertPct -> R.id.bar_yellow
            else -> R.id.bar_red
        }
        val rv = RemoteViews(context.packageName, R.layout.view_wakku)
        for (id in intArrayOf(R.id.bar_green, R.id.bar_yellow, R.id.bar_red)) {
            rv.setViewVisibility(id, if (id == bar) View.VISIBLE else View.GONE)
        }
        rv.setProgressBar(bar, 100, fill, false)
        rv.setTextViewText(R.id.text_pct, String.format(Locale.GERMANY, "%d %%", pct.roundToInt()))
        rv.setTextViewText(R.id.text_kj, String.format(Locale.GERMANY, "%.1f kJ", s.wbalJ / 1000.0))

        val w = config.viewSize.first
        val h = config.viewSize.second
        val pctSize = min(h * 0.42f, w * 0.17f).coerceAtLeast(14f)
        rv.setTextViewTextSize(R.id.text_pct, TypedValue.COMPLEX_UNIT_PX, pctSize)
        rv.setTextViewTextSize(R.id.text_kj, TypedValue.COMPLEX_UNIT_PX, pctSize * 0.5f)
        // In schmalen Feldern nur die Prozent zeigen
        rv.setViewVisibility(R.id.text_kj, if (w >= 300) View.VISIBLE else View.GONE)

        // Ist W′ wegen müder Form gekürzt, steht das klein darunter, wenn Platz ist
        val form = s.form
        val showForm = form != null && s.formFactor < 1.0 && w >= 300 && h >= 140
        if (showForm && form != null) {
            val formText = if (form > 0) "+$form" else form.toString().replace('-', '−')
            rv.setTextViewText(
                R.id.text_form,
                context.getString(R.string.field_form, formText, (s.formFactor * 100).roundToInt().toString()),
            )
            rv.setTextViewTextSize(R.id.text_form, TypedValue.COMPLEX_UNIT_PX, (pctSize * 0.36f).coerceAtLeast(12f))
        }
        rv.setViewVisibility(R.id.text_form, if (showForm) View.VISIBLE else View.GONE)
        return rv
    }
}
