package de.radcoach.wakku

import kotlin.math.min

/**
 * W′-Bilanz nach dem Differenzial-Modell (Skiba/Froncioni-Clarke), dieselbe Rechnung wie in der
 * W′-Akku-Simulation:
 * - über CP leert sich der Akku um (P − CP) Joule pro Sekunde,
 * - unter CP lädt er sich um (CP − P) · (W′ − W′bal) / W′ pro Sekunde wieder auf.
 */
object WPrimeModel {

    /** Rechnet [secs] Sekunden mit konstanter Leistung [power] weiter. Ergebnis ist höchstens [wPrime]. */
    fun step(wbal: Double, power: Double, secs: Int, cp: Double, wPrime: Double): Double {
        if (secs <= 0 || wPrime <= 0.0) return wbal
        val delta = cp - power
        var wb = wbal
        if (delta > 0) {
            repeat(secs) { wb += delta * (wPrime - wb) / wPrime }
        } else {
            wb += delta * secs
        }
        return min(wb, wPrime)
    }

    fun percent(wbal: Double, wPrime: Double): Double =
        if (wPrime > 0.0) wbal / wPrime * 100.0 else 0.0

    /**
     * Abzug auf W′ bei müder Form (Fitness minus Ermüdung aus Intervals), eine Faustregel:
     * ab −10 kein Abzug, darunter 1,5 % weniger je Punkt, höchstens 20 % weniger.
     * Beispiel: Form −20 ergibt 85 %, Form −24 und tiefer 80 %.
     */
    fun formFactor(form: Int): Double {
        if (form >= -10) return 1.0
        return (1.0 - 0.015 * (-10 - form)).coerceAtLeast(0.8)
    }
}

/**
 * Warnung einmal je Einbruch: Sie kommt, wenn der Akku unter die Schwelle fällt,
 * und erst wieder, wenn er sich vorher auf Schwelle + [rearmMargin] erholt hat.
 */
class AlertGate(private val rearmMargin: Double = 10.0) {
    var armed: Boolean = true
        private set

    /** Gibt true zurück, wenn jetzt gewarnt werden soll. */
    fun update(percent: Double, threshold: Double): Boolean {
        if (armed && percent < threshold) {
            armed = false
            return true
        }
        if (!armed && percent >= threshold + rearmMargin) {
            armed = true
        }
        return false
    }

    fun reset(isArmed: Boolean = true) {
        armed = isArmed
    }
}
