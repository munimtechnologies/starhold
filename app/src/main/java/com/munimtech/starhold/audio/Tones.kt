// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.audio

import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.data.Star
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The time machine's sound: as the years run, each star rings a soft chime from its own place in the field at
 * the moment it passes closest to the centre (the Sun, or the star you stand at). The pitch follows the star's
 * temperature (red dwarfs low, blue-white stars high, the same scale as the dot colours) and the volume how
 * close the pass is. The tones are synthesised here (no audio files to license) and written as 16-bit mono
 * WAV. Pure Kotlin, unit tested. Ported from Quakesphere's replay tones.
 */
object Tones {
    const val SAMPLE_RATE = 22050

    /** Pitch bands over the dot-colour temperature scale (2,400 K red to 30,000 K blue). */
    const val BANDS = 8

    /** Pitch of the coolest band (A3) and how many octaves the hottest band lies above it. */
    const val BOTTOM_HZ = 220.0
    const val OCTAVES = 3.0

    /** Nearer than this (parsecs, about the edge of the Oort cloud) a pass sounds at full volume. */
    const val LOUD_PC = 0.5

    /** Pitch band 0 (coolest, red) .. BANDS-1 (hottest, blue); the same log-temperature scale as the colours. */
    fun band(kelvin: Double): Int = StarMath.colourBucket(kelvin, BANDS)

    /** Frequency of a band: rises evenly in octaves (log pitch) from BOTTOM_HZ. */
    fun bandHz(band: Int): Double = BOTTOM_HZ * 2.0.pow(OCTAVES * band.coerceIn(0, BANDS - 1) / (BANDS - 1))

    /** Playback volume of a pass at [distPc]: full inside LOUD_PC, falling to 0.3 at [farPc]. */
    fun volume(distPc: Double, farPc: Double = StarCues.MAX_CUE_DIST_PC): Float {
        val span = (farPc - LOUD_PC).coerceAtLeast(1e-9)
        return (1.0 - 0.7 * ((distPc - LOUD_PC) / span)).coerceIn(0.3, 1.0).toFloat()
    }

    /**
     * A soft struck tone: the fundamental plus a soft octave partial, a 4 ms attack, an exponential decay,
     * and a 4 ms fade at the end so it never clicks. Longer and quieter than a quake's pluck: a chime.
     */
    fun pluck(freqHz: Double, ms: Int = 700, sampleRate: Int = SAMPLE_RATE, peak: Double = 0.5): ShortArray {
        val n = sampleRate * ms / 1000
        val ramp = (sampleRate * 0.004).toInt().coerceAtLeast(1)
        val tau = ms / 1000.0 / 5.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / sampleRate
            val attack = if (i < ramp) i.toDouble() / ramp else 1.0
            val release = ((n - 1 - i).toDouble() / ramp).coerceAtMost(1.0)
            val env = attack * release * exp(-t / tau)
            val s = (sin(2 * PI * freqHz * t) + 0.3 * sin(4 * PI * freqHz * t)) / 1.3
            (s * env * peak * Short.MAX_VALUE).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    /** A canonical 44-byte-header PCM WAV file (mono, 16-bit, little-endian). */
    fun wav(samples: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataLen = samples.size * 2
        val b = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII))
        b.putInt(36 + dataLen)
        b.put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII))
        b.putInt(16) // PCM fmt chunk size
        b.putShort(1.toShort()) // PCM
        b.putShort(1.toShort()) // mono
        b.putInt(sampleRate)
        b.putInt(sampleRate * 2) // byte rate
        b.putShort(2.toShort()) // block align
        b.putShort(16.toShort()) // bits per sample
        b.put("data".toByteArray(Charsets.US_ASCII))
        b.putInt(dataLen)
        for (s in samples) b.putShort(s)
        return b.array()
    }
}

/** One star's closest pass by the centre of the field: which star, when (years from now) and how close. */
data class StarCue(val star: Star, val years: Double, val distPc: Double)

/** Which passes the time machine should sound as the years move. Pure Kotlin, unit tested. */
object StarCues {
    /** Passes farther than this from the centre (parsecs) stay silent; the same cut as the encounters list. */
    const val MAX_CUE_DIST_PC = 3.0

    /**
     * Every star's closest straight-line pass by the viewpoint [viewFrom] (null = the Sun) within +-[maxYears]
     * and [maxDistPc], in time order. Only stars with a measured radial velocity and a plausible speed count,
     * never the viewpoint star itself.
     */
    fun build(
        stars: List<Star>,
        viewFrom: Star? = null,
        maxDistPc: Double = MAX_CUE_DIST_PC,
        maxYears: Double = StarMath.MAX_YEARS,
    ): List<StarCue> {
        val out = ArrayList<StarCue>()
        for (s in stars) {
            if (s.isSun || !s.rvKnown || s == viewFrom) continue
            val v = Viewpoint.relativeVelocity(s, viewFrom)
            if (StarMath.speedKmS(v) > Encounters.MAX_PLAUSIBLE_KM_S) continue
            val a = StarMath.closestApproach(Viewpoint.relativePosition(s, viewFrom, 0.0), v)
            if (abs(a.years) > maxYears || a.distPc > maxDistPc) continue
            out += StarCue(s, a.years, a.distPc)
        }
        out.sortBy { it.years }
        return out
    }

    fun times(cues: List<StarCue>): DoubleArray = DoubleArray(cues.size) { cues[it].years }

    fun distances(cues: List<StarCue>): DoubleArray = DoubleArray(cues.size) { cues[it].distPc }

    /** First index whose time is strictly after [x], in an ascending array. */
    fun upperBound(times: DoubleArray, x: Double): Int {
        var lo = 0
        var hi = times.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid] <= x) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /**
     * Indices of the cues the cursor crossed moving from [from] to [to] (times ascending), in either direction:
     * min < time <= max. Empty when the cursor did not move.
     */
    fun passed(times: DoubleArray, from: Double, to: Double): IntRange {
        if (to == from || from.isNaN() || to.isNaN()) return IntRange.EMPTY
        val lo = minOf(from, to)
        val hi = maxOf(from, to)
        return upperBound(times, lo) until upperBound(times, hi)
    }

    /** The cues in [range] that sound: all of them, or when more than [max] fall in one frame the closest; in time order. */
    fun audible(range: IntRange, dists: DoubleArray, max: Int = 3): List<Int> {
        val hits = range.toList()
        if (hits.size <= max) return hits
        return hits.sortedBy { dists[it] }.take(max).sorted()
    }
}
