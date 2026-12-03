package com.ahmedmunna.basseq

import kotlin.math.ln
import kotlin.math.sqrt

val BAND_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

/**
 * Fine band layout used by the DynamicsProcessing engine (upper edge of every band).
 * Many bands below 100 Hz give a smooth, precise low-frequency curve (10-100 Hz slider).
 */
val DP_EDGES = floatArrayOf(
    20f, 30f, 45f, 60f, 80f, 100f, 140f, 200f, 280f, 400f, 560f,
    800f, 1100f, 1600f, 2300f, 3200f, 4500f, 6500f, 9000f, 13000f, 20000f
)
val DP_CENTERS = FloatArray(DP_EDGES.size) { i ->
    val lo = if (i == 0) 10f else DP_EDGES[i - 1]
    sqrt(lo * DP_EDGES[i])
}

// BASS knob: up to +18 dB at 100% (deep sub-bass weighted).
private val BASS_SHAPE = floatArrayOf(1f, 0.95f, 0.65f, 0.25f, 0.04f, 0f, 0f, 0f, 0f, 0f)
private const val BASS_MAX_DB = 18f

// CLARITY (max 4 dB): cuts the 250-500 Hz "mud" so bass and instruments stay clean.
private val CLARITY_SHAPE = floatArrayOf(0f, 0f, 0f, -0.9f, -0.6f, 0f, 0.15f, 0.25f, 0f, 0f)

// TREBLE knob (-100..+100 => -10..+10 dB): 2k..16k, mostly 8k-16k.
private val TREBLE_SHAPE = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.2f, 0.6f, 1f, 1f)

// VOCAL knob (-100..+100 => -6..+6 dB): 500 Hz - 4 kHz presence.
private val VOCAL_SHAPE = floatArrayOf(0f, 0f, 0f, 0f, 0.25f, 0.8f, 1f, 0.5f, 0f, 0f)

// DETAIL knob (0..100 => up to +5 dB): definition of guitars, piano, strings, hi-hats.
private val DETAIL_SHAPE = floatArrayOf(0f, 0f, 0f, 0f, -0.3f, 0.3f, 0.6f, 1f, 0.5f, 0f)

private fun smooth(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** Weight (0..1) of the dedicated 10-100 Hz slider at a frequency: flat 20-80 Hz, soft edges. */
fun lowShape(hz: Float): Float = when {
    hz < 10f -> 0f
    hz < 20f -> 0.5f + 0.5f * smooth((ln(hz) - ln(10f)) / (ln(20f) - ln(10f)))
    hz <= 80f -> 1f
    hz < 160f -> 1f - smooth((ln(hz) - ln(80f)) / (ln(160f) - ln(80f)))
    else -> 0f
}

data class EqSettings(
    val enabled: Boolean = true,
    val preampDb: Float = 0f,
    val bands: List<Float> = List(10) { 0f },
    val bass: Int = 0,           // 0..100
    val clarity: Int = 0,        // 0..100
    val bassBoost: Int = 0,      // 0..100 (hardware BassBoost, sub-bass)
    val low: Int = 0,            // -100..100 => -12..+12 dB over 10-100 Hz
    val treble: Int = 0,         // -100..100
    val vocal: Int = 0,          // -100..100
    val detail: Int = 0,         // 0..100
    val surround: Int = 0,       // 0..100 sound stage width (Virtualizer)
    val loudnessDb: Float = 0f,  // 0..12
    val autoHeadroom: Boolean = true,
    val limiter: Boolean = true,
    val preset: String = "Flat",
) {
    /** Per-band curve (10 bands) after the macro knobs are mixed in. */
    fun effectiveBands(): FloatArray = FloatArray(10) { i ->
        (bands[i] +
            BASS_SHAPE[i] * bass / 100f * BASS_MAX_DB +
            CLARITY_SHAPE[i] * clarity / 100f * 4f +
            TREBLE_SHAPE[i] * treble / 100f * 10f +
            VOCAL_SHAPE[i] * vocal / 100f * 6f +
            DETAIL_SHAPE[i] * detail / 100f * 5f).coerceIn(-24f, 24f)
    }

    /** Total gain (dB) at a frequency: smooth band curve + the dedicated low slider. */
    fun responseDb(hz: Float, eff: FloatArray): Float =
        (curveAt(eff, hz) + lowShape(hz) * low / 100f * 12f).coerceIn(-30f, 30f)

    /** Input gain (dB) = preamp minus automatic headroom for the boosted bands. */
    fun inputGainDb(): Float {
        val eff = effectiveBands()
        var maxBoost = 0f
        for (c in DP_CENTERS) maxBoost = maxOf(maxBoost, responseDb(c, eff))
        val headroom = if (autoHeadroom) maxBoost * 0.6f else 0f
        return (preampDb - headroom).coerceIn(-30f, 24f)
    }
}

/** Smooth interpolation of the EQ curve at an arbitrary frequency (log scale). */
fun curveAt(eff: FloatArray, hz: Float): Float {
    if (hz <= BAND_FREQS[0]) return eff[0]
    if (hz >= BAND_FREQS[9]) return eff[9]
    for (i in 0 until 9) {
        if (hz <= BAND_FREQS[i + 1]) {
            val t = (ln(hz) - ln(BAND_FREQS[i])) / (ln(BAND_FREQS[i + 1]) - ln(BAND_FREQS[i]))
            val s = t * t * (3f - 2f * t)
            return eff[i] + (eff[i + 1] - eff[i]) * s
        }
    }
    return eff[9]
}

data class Preset(
    val name: String,
    val bands: List<Float>,
    val bass: Int = 0,
    val clarity: Int = 0,
    val bassBoost: Int = 0,
    val low: Int = 0,
    val treble: Int = 0,
    val vocal: Int = 0,
    val detail: Int = 0,
    val surround: Int = 0,
)

val PRESETS = listOf(
    Preset("Flat", List(10) { 0f }),
    Preset("Bass Boost", List(10) { 0f }, bass = 45, clarity = 25, bassBoost = 20, low = 20, detail = 10),
    Preset("Deep Bass", List(10) { 0f }, bass = 80, clarity = 45, bassBoost = 40, low = 45, treble = 10, detail = 15),
    Preset("Bass + Clarity", List(10) { 0f }, bass = 50, clarity = 65, bassBoost = 15, low = 25, treble = 15, vocal = 15, detail = 30, surround = 15),
    Preset("Hip-Hop", listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 1f, 1f, 2f), bass = 60, clarity = 35, bassBoost = 25, low = 35, treble = 10),
    Preset("Electronic", listOf(0f, 0f, 0f, -1f, 0f, 0f, 1f, 3f, 3f, 2f), bass = 45, clarity = 20, low = 25, treble = 15, surround = 25),
    Preset("Rock", listOf(2f, 2f, 1f, 0f, -1f, 0f, 2f, 3f, 3f, 2f), bass = 25, detail = 25),
    Preset("Vocal", listOf(-2f, -1f, 0f, 1f, 2f, 3f, 3f, 2f, 1f, 0f), clarity = 30, vocal = 40),
    Preset("Treble Boost", List(10) { 0f }, treble = 55),
    Preset("Instruments", List(10) { 0f }, bass = 15, clarity = 50, treble = 20, vocal = 15, detail = 60, surround = 30),
)
