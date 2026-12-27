package de.radcoach.wakku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WPrimeModelTest {
    private val cp = 330.0
    private val wPrime = 26_400.0

    @Test
    fun ueberCpLeertSichDerAkkuUmDieMehrarbeit() {
        // 60 s mit 400 W: 70 W über CP, also 4200 J weniger
        var wb = wPrime
        repeat(60) { wb = WPrimeModel.step(wb, 400.0, 1, cp, wPrime) }
        assertEquals(wPrime - 4_200.0, wb, 1e-9)
        // Mehrere Sekunden auf einmal ergeben dasselbe
        assertEquals(wPrime - 4_200.0, WPrimeModel.step(wPrime, 400.0, 60, cp, wPrime), 1e-9)
    }

    @Test
    fun unterCpLaedtErSichAufAberNieUeberVoll() {
        var wb = 5_000.0
        repeat(3_600) { wb = WPrimeModel.step(wb, 150.0, 1, cp, wPrime) }
        assertTrue(wb <= wPrime)
        assertTrue(wb > 26_000.0)
        // Erholung ist am Anfang schneller als kurz vor voll
        val first = WPrimeModel.step(5_000.0, 150.0, 1, cp, wPrime) - 5_000.0
        val late = WPrimeModel.step(25_000.0, 150.0, 1, cp, wPrime) - 25_000.0
        assertTrue(first > late)
    }

    @Test
    fun genauAufCpBleibtDerStandGleich() {
        assertEquals(12_000.0, WPrimeModel.step(12_000.0, cp, 30, cp, wPrime), 1e-9)
    }

    @Test
    fun formKuerztW_PrimeErstUnterMinusZehn() {
        assertEquals(1.0, WPrimeModel.formFactor(5), 1e-9)
        assertEquals(1.0, WPrimeModel.formFactor(-10), 1e-9)
        assertEquals(0.85, WPrimeModel.formFactor(-20), 1e-9)
        assertEquals(0.8, WPrimeModel.formFactor(-40), 1e-9)
    }

    @Test
    fun warnungKommtEinmalUndErstNachErholungWieder() {
        val gate = AlertGate()
        assertFalse(gate.update(40.0, 25.0))
        assertTrue(gate.update(24.0, 25.0))
        assertFalse(gate.update(10.0, 25.0))
        assertFalse(gate.update(30.0, 25.0))
        // erst ab 35 % wieder scharf
        assertFalse(gate.update(35.0, 25.0))
        assertTrue(gate.update(20.0, 25.0))
    }
}
