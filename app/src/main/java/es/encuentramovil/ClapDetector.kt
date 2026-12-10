package es.encuentramovil

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Detecta palmadas en audio PCM de 16 bits.
 *
 * Una palmada es un sonido muy corto, fuerte y "ruidoso" (mucha energía en agudos):
 *  1. Subida brusca: el volumen del bloque supera varias veces el ruido de fondo.
 *  2. Mucho agudo: la energía de la "derivada" de la señal es alta respecto a la señal
 *     (la voz, las puertas o las pisadas son graves y la tienen baja).
 *  3. Cae rápido: en menos de ~250 ms vuelve a bajar. La voz o la música se mantienen.
 * Cuando se juntan [clapsNeeded] palmadas con menos de [MAX_GAP_MS] entre ellas, salta.
 */
class ClapDetector(
    @Volatile var sensitivity: Float = 0.6f, // 0..1
    @Volatile var clapsNeeded: Int = 2,
) {
    /** Se llama en cada palmada confirmada con (palmadas acumuladas, necesarias). */
    var onClap: ((Int, Int) -> Unit)? = null

    private var background = 300.0
    private var candidateStart = -1L
    private var candidateRms = 0.0
    private var lastClap = -10_000L
    private var count = 0

    fun reset() {
        candidateStart = -1L
        count = 0
    }

    /** Devuelve true cuando se completa la secuencia de palmadas. */
    fun process(buf: ShortArray, n: Int, nowMs: Long): Boolean {
        if (n <= 0) return false
        var sum = 0.0
        var peak = 0
        var diffSum = 0.0
        var prev = buf[0].toInt()
        for (i in 0 until n) {
            val s = buf[i].toInt()
            sum += s.toDouble() * s
            val a = abs(s)
            if (a > peak) peak = a
            val d = (s - prev).toDouble()
            diffSum += d * d
            prev = s
        }
        val rms = sqrt(sum / n)
        val treble = if (sum > 0) diffSum / sum else 0.0

        val s = sensitivity.coerceIn(0f, 1f)
        val ratio = lerp(14.0, 4.0, s)          // cuántas veces por encima del fondo
        val minPeak = lerp(10000.0, 1500.0, s)  // pico mínimo absoluto

        if (candidateStart >= 0) {
            val elapsed = nowMs - candidateStart
            if (rms < candidateRms * 0.3) {
                // Ha decaído rápido: es una palmada.
                val clapTime = candidateStart
                candidateStart = -1L
                return registerClap(clapTime)
            }
            if (rms > candidateRms) candidateRms = rms
            if (elapsed > DECAY_MS) {
                candidateStart = -1L // sonido sostenido: no es palmada
            }
            return false
        }

        if (peak >= minPeak && rms > background * ratio && treble > MIN_TREBLE &&
            nowMs - lastClap > MIN_GAP_MS
        ) {
            candidateStart = nowMs
            candidateRms = rms
            return false
        }

        // Actualiza el nivel de fondo despacio (solo con bloques "normales").
        background = (background * 0.97 + rms * 0.03).coerceAtLeast(60.0)
        return false
    }

    private fun registerClap(t: Long): Boolean {
        count = if (t - lastClap <= MAX_GAP_MS) count + 1 else 1
        lastClap = t
        onClap?.invoke(count, clapsNeeded)
        if (count >= clapsNeeded) {
            count = 0
            return true
        }
        return false
    }

    private fun lerp(a: Double, b: Double, t: Float) = a + (b - a) * t

    companion object {
        const val DECAY_MS = 250L
        const val MIN_GAP_MS = 120L
        const val MAX_GAP_MS = 900L
        const val MIN_TREBLE = 0.12
    }
}
