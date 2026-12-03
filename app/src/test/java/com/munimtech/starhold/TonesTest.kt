// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.audio.StarCues
import com.munimtech.starhold.audio.Tones
import com.munimtech.starhold.data.Star
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TonesTest {
    @Test
    fun pitchBandsFollowTemperatureFromRedToBlue() {
        assertEquals(0, Tones.band(2400.0))
        assertEquals(0, Tones.band(1000.0))
        assertEquals(Tones.BANDS - 1, Tones.band(30000.0))
        assertEquals(Tones.BANDS - 1, Tones.band(50000.0))
        // The Sun (5,778 K) sits in the lower third: a mid-low note.
        val sun = Tones.band(5778.0)
        assertTrue("sun band $sun", sun in 1..3)
        assertTrue(Tones.band(3200.0) < sun) // a red dwarf
        assertTrue(Tones.band(9900.0) > sun) // Sirius
        var prev = -1
        var k = 2000.0
        while (k <= 40000.0) {
            val b = Tones.band(k)
            assertTrue(b >= prev)
            prev = b
            k *= 1.05
        }
        // Same scale as the dot colours, so what looks red sounds low.
        assertEquals(StarMath.colourBucket(4500.0, Tones.BANDS), Tones.band(4500.0))
    }

    @Test
    fun hotterBandsAreHigherByEqualMusicalSteps() {
        assertEquals(220.0, Tones.bandHz(0), 1e-9)
        assertEquals(220.0 * 2.0.pow(3.0), Tones.bandHz(Tones.BANDS - 1), 1e-9)
        val ratio = Tones.bandHz(1) / Tones.bandHz(0)
        for (b in 1 until Tones.BANDS) assertEquals(ratio, Tones.bandHz(b) / Tones.bandHz(b - 1), 1e-12)
        assertTrue(ratio > 1.0)
    }

    @Test
    fun closerPassesAreLouder() {
        assertEquals(1.0f, Tones.volume(0.0), 1e-6f)
        assertEquals(1.0f, Tones.volume(Tones.LOUD_PC), 1e-6f)
        assertEquals(0.3f, Tones.volume(StarCues.MAX_CUE_DIST_PC), 1e-6f)
        assertEquals(0.3f, Tones.volume(10.0), 1e-6f)
        assertTrue(Tones.volume(1.0) > Tones.volume(2.0))
    }

    @Test
    fun pluckHasTheRightLengthPitchAndNoClicks() {
        val f = Tones.bandHz(Tones.BANDS - 1)
        val s = Tones.pluck(f)
        assertEquals(Tones.SAMPLE_RATE * 700 / 1000, s.size)
        assertEquals(0, s.first().toInt())
        assertEquals(0, s.last().toInt())
        val peak = s.maxOf { abs(it.toInt()) }
        assertTrue("peak $peak", peak > 0.25 * Short.MAX_VALUE && peak <= 0.5 * Short.MAX_VALUE + 1)
        // sin(x) + 0.3 sin(2x) = sin(x)(1 + 0.6 cos x) changes sign only where sin(x) does: 2 crossings per period.
        val n = 2000
        var crossings = 0
        var lastSign = 0
        for (i in 0 until n) {
            val v = s[i].toInt()
            if (v == 0) continue
            val sign = if (v > 0) 1 else -1
            if (lastSign != 0 && sign != lastSign) crossings++
            lastSign = sign
        }
        val expected = 2 * f * n / Tones.SAMPLE_RATE
        assertTrue("crossings $crossings vs $expected", abs(crossings - expected) <= 3)
    }

    @Test
    fun wavHeaderIsCanonicalPcm() {
        val samples = shortArrayOf(0, 1000, -1000, 32767, -32768)
        val w = Tones.wav(samples, 22050)
        assertEquals(44 + 2 * samples.size, w.size)
        val b = ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(w, 0, 4, Charsets.US_ASCII))
        assertEquals(36 + 2 * samples.size, b.getInt(4))
        assertEquals("WAVE", String(w, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(w, 12, 4, Charsets.US_ASCII))
        assertEquals(16, b.getInt(16))
        assertEquals(1, b.getShort(20).toInt()) // PCM
        assertEquals(1, b.getShort(22).toInt()) // mono
        assertEquals(22050, b.getInt(24))
        assertEquals(44100, b.getInt(28))
        assertEquals(2, b.getShort(32).toInt())
        assertEquals(16, b.getShort(34).toInt())
        assertEquals("data", String(w, 36, 4, Charsets.US_ASCII))
        assertEquals(2 * samples.size, b.getInt(40))
        assertEquals(-32768, b.getShort(44 + 8).toInt())
    }

    // ---------------------------------------------------------------- cues

    private fun star(id: Int, name: String, pos: DoubleArray, vel: DoubleArray, rv: Boolean = true, bv: Double = 0.65) =
        Star(
            id = id, name = name, spect = "G2V", distPc = StarMath.norm(pos), mag = 5.0, absMag = 4.8, bv = bv,
            pos = pos, vel = vel, rvKnown = rv, rvKmS = if (rv) -10.0 else 0.0, constellation = "", ids = "",
        )

    /** Hand-made neighbourhood: four passes within 3 pc in +-2 Myr, four stars that must stay silent. */
    private val stars = listOf(
        // Passes right through the Sun's position 300,000 years from now at 9.8 km/s.
        star(1, "A", doubleArrayOf(3.0, 0.0, 0.0), doubleArrayOf(-1e-5, 0.0, 0.0)),
        // Passes about 0.5 pc away, about 495,000 years from now.
        star(2, "B", doubleArrayOf(0.0, 5.0, 0.0), doubleArrayOf(0.0, -1e-5, 1e-6)),
        // Closest now, but 10 pc away: too far to sound.
        star(3, "C", doubleArrayOf(10.0, 0.0, 0.0), doubleArrayOf(0.0, 1e-5, 0.0)),
        // No radial velocity: its 3D motion is unknown.
        star(4, "D", doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(-1e-5, 0.0, 0.0), rv = false),
        // 489 km/s: a bad catalogue velocity, left out like in the encounters list.
        star(5, "E", doubleArrayOf(2.0, 0.0, 0.0), doubleArrayOf(-5e-4, 0.0, 0.0)),
        // Passes through the centre 10,000 years from now.
        star(6, "F", doubleArrayOf(0.0, 0.0, -1.0), doubleArrayOf(0.0, 0.0, 1e-4)),
        // Passed through the centre a million years ago.
        star(7, "G", doubleArrayOf(0.0, 0.0, -1.0), doubleArrayOf(0.0, 0.0, -1e-6)),
        // Would pass in 3 million years: outside the time machine's range.
        star(8, "H", doubleArrayOf(30.0, 0.0, 0.0), doubleArrayOf(-1e-5, 0.0, 0.0)),
    )

    @Test
    fun cuesAreThePlausibleClosePassesInTimeOrder() {
        val cues = StarCues.build(stars)
        assertEquals(listOf("G", "F", "A", "B"), cues.map { it.star.name })
        assertEquals(-1_000_000.0, cues[0].years, 1.0)
        assertEquals(10_000.0, cues[1].years, 1.0)
        assertEquals(300_000.0, cues[2].years, 1.0)
        assertEquals(0.0, cues[2].distPc, 1e-9)
        assertEquals(0.5, cues[3].distPc, 0.01)
        assertTrue(StarCues.times(cues).toList().zipWithNext().all { (a, b) -> a <= b })
        // Standing at F, F itself never sounds, and the passes are measured from F.
        val fromF = StarCues.build(stars, viewFrom = stars[5])
        assertFalse(fromF.any { it.star.name == "F" })
        // A and F both move through the origin; relative to F, A's closest pass is still within 3 pc at some time.
        assertTrue(fromF.isNotEmpty())
    }

    @Test
    fun passedFollowsTheCursorBothWays() {
        val t = StarCues.times(StarCues.build(stars)) // -1e6, 1e4, 3e5, ~4.95e5
        assertEquals(0, StarCues.upperBound(t, -2e6))
        assertEquals(1, StarCues.upperBound(t, -1e6 + 1.0)) // just after G's pass (its time is -1e6 to rounding)
        assertEquals(4, StarCues.upperBound(t, 1e6))
        assertEquals(listOf(1), StarCues.passed(t, 0.0, 20_000.0).toList()) // forward
        assertEquals(listOf(1), StarCues.passed(t, 20_000.0, 0.0).toList()) // backward
        assertEquals(listOf(1), StarCues.passed(t, 0.0, 10_000.0).toList()) // landing exactly on a pass sounds it
        assertTrue(StarCues.passed(t, 10_000.0, 20_000.0).isEmpty()) // leaving it does not sound it again
        assertTrue(StarCues.passed(t, 5_000.0, 5_000.0).isEmpty()) // cursor did not move
        assertTrue(StarCues.passed(t, Double.NaN, 5_000.0).isEmpty())
        assertEquals(listOf(1, 2, 3), StarCues.passed(t, 0.0, 2e6).toList())
        assertTrue(StarCues.passed(DoubleArray(0), -2e6, 2e6).isEmpty())
    }

    @Test
    fun audibleKeepsTheClosestFewInTimeOrder() {
        val d = doubleArrayOf(2.5, 0.1, 1.0, 2.0, 0.4)
        assertEquals(listOf(1, 2, 4), StarCues.audible(0..4, d))
        assertEquals(listOf(0, 1), StarCues.audible(0..1, d))
        assertEquals(listOf(0, 1, 2, 3, 4), StarCues.audible(0..4, d, max = 10))
        assertTrue(StarCues.audible(IntRange.EMPTY, d).isEmpty())
    }
}
