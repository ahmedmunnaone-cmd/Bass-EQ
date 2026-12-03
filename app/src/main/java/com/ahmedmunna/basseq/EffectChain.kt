package com.ahmedmunna.basseq

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.max
import kotlin.math.min

/**
 * All audio effects attached to ONE audio session.
 *  - API 28+ (real sessions): DynamicsProcessing = 21-band EQ + input gain (preamp) + limiter
 *  - otherwise / session 0:   classic Equalizer (device bands, interpolated)
 *  - plus BassBoost (sub-bass), Virtualizer (sound stage) and LoudnessEnhancer (extra gain)
 */
class EffectChain(val sessionId: Int) {
    private var dp: DynamicsProcessing? = null
    private var eq: Equalizer? = null
    private var bb: BassBoost? = null
    private var le: LoudnessEnhancer? = null
    private var vz: Virtualizer? = null

    var vzSupported: Boolean = false
        private set

    val isAlive: Boolean get() = dp != null || eq != null || bb != null || le != null || vz != null

    init {
        if (Build.VERSION.SDK_INT >= 28 && sessionId != 0) {
            dp = try { createDp() } catch (t: Throwable) { null }
        }
        if (dp == null) {
            eq = try { Equalizer(0, sessionId) } catch (t: Throwable) { null }
        }
        bb = try { BassBoost(0, sessionId) } catch (t: Throwable) { null }
        le = try { LoudnessEnhancer(sessionId) } catch (t: Throwable) { null }
        vz = try { Virtualizer(0, sessionId) } catch (t: Throwable) { null }
        vzSupported = try { vz?.strengthSupported ?: false } catch (t: Throwable) { false }
    }

    @RequiresApi(28)
    private fun createDp(): DynamicsProcessing {
        val cfg = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,                      // channels
            true, DP_EDGES.size,    // pre-EQ: in use, fine bands
            false, 0,               // MBC
            false, 0,               // post-EQ
            true                    // limiter
        ).build()
        val d = DynamicsProcessing(0, sessionId, cfg)
        d.setEnabled(true)
        return d
    }

    /** False when another app took control of our effect (it then stops working). */
    fun healthy(): Boolean {
        return try {
            val d = dp
            val e = eq
            when {
                d != null -> d.hasControl()
                e != null -> e.hasControl()
                else -> true
            }
        } catch (t: Throwable) {
            false
        }
    }

    fun apply(s: EqSettings) {
        val on = s.enabled
        val eff = s.effectiveBands()
        val gain = s.inputGainDb()
        var extraLoudDb = s.loudnessDb

        val d = dp
        if (d != null && Build.VERSION.SDK_INT >= 28) {
            try {
                d.setInputGainAllChannelsTo(gain)
                for (i in DP_EDGES.indices) {
                    d.setPreEqBandAllChannelsTo(
                        i,
                        DynamicsProcessing.EqBand(true, DP_EDGES[i], s.responseDb(DP_CENTERS[i], eff))
                    )
                }
                d.setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(true, s.limiter, 0, 1f, 60f, 10f, -1.5f, 0f)
                )
                d.setEnabled(on)
            } catch (t: Throwable) {
            }
        }

        val e = eq
        if (e != null) {
            try {
                val range = e.bandLevelRange
                val shift = min(gain, 0f)          // negative preamp = lower the bands
                extraLoudDb += max(gain, 0f)       // positive preamp = LoudnessEnhancer
                for (b in 0 until e.numberOfBands.toInt()) {
                    val hz = e.getCenterFreq(b.toShort()) / 1000f
                    val db = s.responseDb(hz, eff) + shift
                    val mb = (db * 100f).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                    e.setBandLevel(b.toShort(), mb.toShort())
                }
                e.setEnabled(on)
            } catch (t: Throwable) {
            }
        }

        val b = bb
        if (b != null) {
            try {
                if (b.strengthSupported) b.setStrength((s.bassBoost * 10).toShort())
                b.setEnabled(on && s.bassBoost > 0)
            } catch (t: Throwable) {
            }
        }

        val v = vz
        if (v != null) {
            try {
                if (v.strengthSupported) v.setStrength((s.surround * 10).toShort())
                v.setEnabled(on && s.surround > 0)
            } catch (t: Throwable) {
            }
        }

        val l = le
        if (l != null) {
            try {
                val mb = (extraLoudDb * 100f).toInt().coerceIn(0, 2400)
                l.setTargetGain(mb)
                l.setEnabled(on && mb > 0)
            } catch (t: Throwable) {
            }
        }
    }

    fun release() {
        try { dp?.release() } catch (t: Throwable) { }
        try { eq?.release() } catch (t: Throwable) { }
        try { bb?.release() } catch (t: Throwable) { }
        try { le?.release() } catch (t: Throwable) { }
        try { vz?.release() } catch (t: Throwable) { }
        dp = null; eq = null; bb = null; le = null; vz = null
    }
}
