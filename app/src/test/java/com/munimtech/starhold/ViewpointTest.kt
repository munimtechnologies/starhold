// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.data.Star
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Stand at another star", checked against hand-worked numbers. */
class ViewpointTest {
    private fun star(
        id: Int,
        pos: DoubleArray,
        absMag: Double = 5.0,
        mag: Double = 5.0,
        vel: DoubleArray = doubleArrayOf(0.0, 0.0, 0.0),
        rv: Boolean = true,
    ) = Star(
        id = id, name = "S$id", spect = "G2V", distPc = StarMath.norm(pos), mag = mag, absMag = absMag, bv = 0.65,
        pos = pos, vel = vel, rvKnown = rv, rvKmS = if (rv) 10.0 else 0.0, constellation = "", ids = "",
    )

    @Test
    fun apparentMagnitudeFollowsTheDistanceModulus() {
        assertEquals(4.83, Viewpoint.apparentMag(4.83, 10.0), 1e-12)
        assertEquals(-4.0, Viewpoint.apparentMag(1.0, 1.0), 1e-12)
        // 5 log10(0.134) = -4.364474
        assertEquals(0.465526, Viewpoint.apparentMag(StarMath.SUN_ABS_MAG, 1.34), 1e-5)
        assertTrue(Viewpoint.apparentMag(Double.NaN, 1.0).isNaN())
        assertTrue(Viewpoint.apparentMag(1.0, 0.0).isNaN())
    }

    @Test
    fun sceneToEquatorialUndoesTheFrameChange() {
        val v = doubleArrayOf(0.3, -1.2, 2.5)
        val back = Viewpoint.sceneToEquatorial(StarMath.equatorialToScene(v))
        for (i in 0..2) assertEquals(v[i], back[i], 1e-8)
    }

    @Test
    fun raDecRoundTrips() {
        val rd = Viewpoint.raDec(StarMath.unitFromRaDec(219.9, -60.83))
        assertEquals(219.9, rd[0], 1e-9)
        assertEquals(-60.83, rd[1], 1e-9)
        val w = Viewpoint.raDec(doubleArrayOf(-2.0, 0.0, 0.0))
        assertEquals(180.0, w[0], 1e-9)
        assertEquals(0.0, w[1], 1e-9)
    }

    @Test
    fun theSunFromAStarIsInTheOppositeDirection() {
        // A star 1.34 pc away towards RA 219.9, Dec -60.83 (roughly alpha Centauri) sees the Sun 1.34 pc away
        // towards RA 39.9, Dec +60.83, at apparent magnitude 4.83 + 5 log10(0.134) = 0.4655.
        val u = StarMath.unitFromRaDec(219.9, -60.83)
        val o = star(1, StarMath.equatorialToScene(doubleArrayOf(u[0] * 1.34, u[1] * 1.34, u[2] * 1.34)))
        val sun = Viewpoint.sunFrom(o)
        assertEquals(1.34, sun.distPc, 1e-9)
        assertEquals(0.4655, sun.apparentMag, 1e-3)
        assertEquals(39.9, sun.raDeg, 1e-7)
        assertEquals(60.83, sun.decDeg, 1e-7)
        assertEquals("2h 40m", Viewpoint.formatRa(sun.raDeg))
        assertEquals("+61°", Viewpoint.formatDec(sun.decDeg))
    }

    @Test
    fun relativePositionFollowsBothStars() {
        // o starts at (1,0,0) moving +Y at 1e-5 pc/yr; after 100,000 years it is at (1,1,0). s stays at (0,2,0).
        val o = star(1, doubleArrayOf(1.0, 0.0, 0.0), vel = doubleArrayOf(0.0, 1e-5, 0.0))
        val s = star(2, doubleArrayOf(0.0, 2.0, 0.0))
        val r = Viewpoint.relativePosition(s, o, 100_000.0)
        assertEquals(-1.0, r[0], 1e-12)
        assertEquals(1.0, r[1], 1e-9)
        assertEquals(0.0, r[2], 1e-12)
        val sun = Viewpoint.sunPosition(o, 100_000.0)
        assertEquals(-1.0, sun[0], 1e-12)
        assertEquals(-1.0, sun[1], 1e-9)
        val v = Viewpoint.relativeVelocity(s, o)
        assertEquals(-1e-5, v[1], 1e-15)
        // With no viewpoint everything is relative to the Sun.
        assertEquals(2.0, Viewpoint.relativePosition(s, null, 5.0)[1], 1e-12)
        assertEquals(0.0, StarMath.norm(Viewpoint.sunPosition(null, 5.0)), 0.0)
    }

    @Test
    fun coverageLimitsWhereYouCanStand() {
        assertEquals(25.0, Viewpoint.coveredRangePc(null, 25.0), 0.0)
        val near = star(1, doubleArrayOf(3.0, 0.0, 0.0))
        assertEquals(22.0, Viewpoint.coveredRangePc(near, 25.0), 1e-12)
        assertTrue(Viewpoint.canStandAt(near, 25.0))
        val far = star(2, doubleArrayOf(0.0, 0.0, 22.0))
        assertEquals(3.0, Viewpoint.coveredRangePc(far, 25.0), 1e-12)
        assertFalse(Viewpoint.canStandAt(far, 25.0))
        assertFalse("no radial velocity", Viewpoint.canStandAt(star(3, doubleArrayOf(3.0, 0.0, 0.0), rv = false), 25.0))
    }

    @Test
    fun skyFromRanksTheSunAndLeavesOutCompanions() {
        val o = star(1, doubleArrayOf(1.0, 0.0, 0.0))
        // 2 pc from o, absolute magnitude 0: apparent 5 log10(0.2) = -3.4949.
        val bright = star(2, doubleArrayOf(3.0, 0.0, 0.0), absMag = 0.0)
        // 0.01 pc from o: a member of o's own system, never ranked.
        val companion = star(3, doubleArrayOf(1.0, 0.0, 0.01), absMag = 10.0)
        // 6 pc from o: outside the 5 pc asked for.
        val outside = star(4, doubleArrayOf(1.0, 0.0, -6.0), absMag = 1.0)
        val unknown = star(5, doubleArrayOf(0.0, 0.0, 1.0), absMag = Double.NaN)
        val all = listOf(o, bright, companion, outside, unknown)

        assertEquals(listOf(companion), Viewpoint.companions(o, all))
        val sky = Viewpoint.skyFrom(o, all, withinPc = 5.0)
        assertEquals(2, sky.size)
        assertEquals(bright, sky[0].star)
        assertEquals(-3.4949, sky[0].apparentMag, 1e-4)
        assertNull("the Sun", sky[1].star)
        // The Sun is 1 pc from o: 4.83 - 5 = -0.17.
        assertEquals(-0.17, sky[1].apparentMag, 1e-9)
        assertEquals(2, Viewpoint.sunRank(sky))
        assertEquals(0, Viewpoint.sunRank(Viewpoint.skyFrom(o, all, withinPc = 0.5)))
    }

    @Test
    fun tourStandsAtTheNearestNakedEyeStar() {
        val faint = star(1, doubleArrayOf(1.30, 0.0, 0.0), mag = 11.1)
        val bright = star(2, doubleArrayOf(1.35, 0.0, 0.0), mag = 0.0)
        val noMotion = star(3, doubleArrayOf(1.20, 0.0, 0.0), mag = 0.5, rv = false)
        assertEquals(bright, Viewpoint.tourViewpoint(listOf(faint, bright, noMotion), 25.0))
        assertNull(Viewpoint.tourViewpoint(listOf(faint, noMotion), 25.0))
    }

    @Test
    fun wordsForRanksAndCoordinates() {
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "101st", "111th"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 101, 111).map { Viewpoint.ordinal(it) },
        )
        assertEquals("0h 0m", Viewpoint.formatRa(359.999))
        assertEquals("14h 40m", Viewpoint.formatRa(220.0))
        assertEquals("−60°", Viewpoint.formatDec(-60.4))
    }
}
