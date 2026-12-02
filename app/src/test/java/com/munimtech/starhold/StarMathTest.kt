// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.SpectralClass
import com.munimtech.starhold.astro.StarMath
import kotlin.math.abs
import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarMathTest {
    private fun assertVec(expected: DoubleArray, actual: DoubleArray, tol: Double) {
        for (i in 0..2) assertEquals("component $i", expected[i], actual[i], tol)
    }

    private fun cross(a: DoubleArray, b: DoubleArray) =
        doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

    @Test
    fun northGalacticPoleIsUp() {
        val ngp = StarMath.unitFromRaDec(192.85948, 27.12825)
        assertVec(doubleArrayOf(0.0, 1.0, 0.0), StarMath.equatorialToScene(ngp), 2e-4)
    }

    @Test
    fun galacticCentreIsAwayFromViewer() {
        val gc = StarMath.unitFromRaDec(266.40499, -28.93617)
        assertVec(doubleArrayOf(0.0, 0.0, -1.0), StarMath.equatorialToScene(gc), 2e-4)
    }

    @Test
    fun frameChangeIsAProperRotation() {
        val a = StarMath.equatorialToScene(doubleArrayOf(1.0, 0.0, 0.0))
        val b = StarMath.equatorialToScene(doubleArrayOf(0.0, 1.0, 0.0))
        val c = StarMath.equatorialToScene(doubleArrayOf(0.0, 0.0, 1.0))
        assertEquals(1.0, StarMath.norm(a), 1e-8)
        assertEquals(0.0, StarMath.dot(a, b), 1e-8)
        assertEquals(1.0, StarMath.dot(cross(a, b), c), 1e-8) // right-handed, no mirror
        val v = doubleArrayOf(3.0, -4.0, 12.0)
        assertEquals(13.0, StarMath.norm(StarMath.equatorialToScene(v)), 1e-8)
    }

    @Test
    fun closestApproachOnAStraightLine() {
        val a = StarMath.closestApproach(doubleArrayOf(2.0, 1.0, 0.0), doubleArrayOf(-1e-5, 0.0, 0.0))
        assertEquals(200_000.0, a.years, 1e-6)
        assertEquals(1.0, a.distPc, 1e-9)
        val still = StarMath.closestApproach(doubleArrayOf(0.0, 3.0, 4.0), doubleArrayOf(0.0, 0.0, 0.0))
        assertEquals(0.0, still.years, 0.0)
        assertEquals(5.0, still.distPc, 1e-12)
        // Receding star: closest approach lies in the past.
        val past = StarMath.closestApproach(doubleArrayOf(2.0, 1.0, 0.0), doubleArrayOf(1e-5, 0.0, 0.0))
        assertEquals(-200_000.0, past.years, 1e-6)
    }

    @Test
    fun speedConversion() {
        // 1 km/s is about 1.0227e-6 pc per year.
        assertEquals(1.0, StarMath.speedKmS(doubleArrayOf(1.0227e-6, 0.0, 0.0)), 1e-3)
    }

    @Test
    fun timeSliderIsCubicAndInvertible() {
        assertEquals(0.0, StarMath.yearsFromSlider(0.0), 0.0)
        assertEquals(StarMath.MAX_YEARS, StarMath.yearsFromSlider(1.0), 1e-6)
        assertEquals(-StarMath.MAX_YEARS, StarMath.yearsFromSlider(-1.0), 1e-6)
        assertEquals(250_000.0, StarMath.yearsFromSlider(0.5), 1e-6)
        assertEquals(StarMath.MAX_YEARS, StarMath.yearsFromSlider(3.0), 1e-6)
        for (u in listOf(-0.9, -0.3, -0.05, 0.02, 0.27, 0.8)) {
            assertEquals(u, StarMath.sliderFromYears(StarMath.yearsFromSlider(u)), 1e-9)
        }
    }

    @Test
    fun sunColourAndTemperature() {
        val t = StarMath.temperatureFromBv(0.656)
        assertTrue("Sun-like B-V gives $t K", t in 5600.0..5900.0)
        assertTrue(StarMath.temperatureFromBv(1.5) < StarMath.temperatureFromBv(0.0))
        val white = StarMath.rgbFromTemperature(6600.0)
        assertTrue(white.all { it > 0.95f })
        val red = StarMath.rgbFromTemperature(3000.0)
        assertEquals(1f, red[0], 1e-6f)
        assertTrue(red[2] < red[1] && red[1] < red[0])
        val blue = StarMath.rgbFromTemperature(20000.0)
        assertEquals(1f, blue[2], 1e-6f)
        assertTrue(blue[0] < 1f)
    }

    @Test
    fun colourBucketsCoverTheRange() {
        assertEquals(0, StarMath.colourBucket(1000.0))
        assertEquals(19, StarMath.colourBucket(99_000.0))
        var prev = -1
        for (t in listOf(2500.0, 3200.0, 4500.0, 5800.0, 7500.0, 10_000.0, 25_000.0)) {
            val b = StarMath.colourBucket(t)
            assertTrue(b >= prev)
            prev = b
            // The bucket's own temperature is within half a bucket (a factor of about 1.07) of t.
            assertTrue(abs(ln(StarMath.bucketTemperature(b) / t)) <= 0.07)
        }
    }

    @Test
    fun dotSizes() {
        assertEquals(0.0035, StarMath.dotRadiusMetres(StarMath.SUN_ABS_MAG), 1e-9)
        assertEquals(0.014, StarMath.dotRadiusMetres(-8.0), 1e-9)
        assertEquals(0.0022, StarMath.dotRadiusMetres(20.0), 1e-9)
        assertEquals(0.0024, StarMath.dotRadiusMetres(Double.NaN), 1e-9)
        assertEquals(1.0, StarMath.luminosity(StarMath.SUN_ABS_MAG), 1e-12)
        assertEquals(100.0, StarMath.luminosity(StarMath.SUN_ABS_MAG - 5.0), 1e-9)
    }

    @Test
    fun wordsForTimeAndDistance() {
        assertEquals("now", StarMath.formatYears(0.0))
        assertEquals("38,000 years from now", StarMath.formatYears(38_000.0))
        assertEquals("70,000 years ago", StarMath.formatYears(-70_000.0))
        assertEquals("1.29 million years from now", StarMath.formatYears(1_290_000.0))
        assertEquals("1,200 years from now", StarMath.formatYears(1234.0))
        assertEquals("4.24 ly (1.30 pc)", StarMath.formatDistance(1.3012))
        assertEquals("0.052 pc (10,726 au)", StarMath.formatDistance(0.052))
        assertEquals("65.2 ly (20.0 pc)", StarMath.formatDistance(20.0))
        // Sirius, 2.64 pc = 8.6 ly: light seen in 2026 left it in 2017.
        assertEquals(2017L, StarMath.lightLeftYear(2.637, 2026))
    }

    @Test
    fun ringsAndTrail() {
        assertEquals(listOf(25.0, 50.0, 75.0), StarMath.ringsLy(25.0))
        assertEquals(listOf(5.0, 10.0, 25.0), StarMath.ringsLy(10.0))
        assertEquals(listOf(5.0, 10.0), StarMath.ringsLy(5.0))
        val t0 = StarMath.trailTimes(0.0, 5)
        assertEquals(-50_000.0, t0.first(), 1e-9)
        assertEquals(50_000.0, t0.last(), 1e-9)
        val t1 = StarMath.trailTimes(1_000_000.0, 3)
        assertEquals(-350_000.0, t1[0], 1e-6)
        assertEquals(500_000.0, t1[1], 1e-6)
        assertEquals(1_350_000.0, t1[2], 1e-6)
        val t2 = StarMath.trailTimes(1_900_000.0, 2)
        assertEquals(StarMath.MAX_YEARS, t2[1], 1e-6)
    }

    @Test
    fun quaternionIdentity() {
        val q = StarMath.quaternion(0.0, 0.0)
        assertEquals(0.0, q[0], 0.0); assertEquals(0.0, q[1], 0.0); assertEquals(0.0, q[2], 0.0); assertEquals(1.0, q[3], 0.0)
        assertEquals(-Math.PI / 2, StarMath.shortestDelta(Math.PI / 4, -Math.PI / 4), 1e-12)
    }

    @Test
    fun spectralClasses() {
        assertEquals(SpectralClass.M, SpectralClass.of("M4.5V"))
        assertEquals(SpectralClass.D, SpectralClass.of("DA2"))
        assertEquals(SpectralClass.M, SpectralClass.of("sdM1"))
        assertEquals(SpectralClass.A, SpectralClass.of("kA2hA5mA7V"))
        assertEquals(SpectralClass.G, SpectralClass.of("G2V"))
        assertEquals(SpectralClass.K, SpectralClass.of("K0III"))
        assertEquals(SpectralClass.UNKNOWN, SpectralClass.of(""))
    }
}
