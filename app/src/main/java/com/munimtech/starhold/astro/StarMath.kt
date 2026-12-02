// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.astro

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Astronomy and geometry of the star field, kept free of SDK types so it can be unit tested on the JVM.
 *
 * Catalogue frame (HYG): equatorial J2000, +X to the vernal equinox, +Y to RA 6h, +Z to the north celestial
 * pole; positions in parsecs, velocities in parsecs per year.
 *
 * Scene frame: the Milky Way's plane is horizontal. +Y is the north galactic pole, -Z points to the centre of
 * the Galaxy (away from the viewer at yaw 0), and -X is the direction the Sun orbits (galactic longitude 90).
 * It is right-handed, like the PICO scene: +X right, +Y up, +Z towards the viewer.
 */
object StarMath {
    /** One parsec per year expressed in km/s. */
    const val KM_S_PER_PC_PER_YEAR = 977_792.2

    const val LY_PER_PC = 3.26156
    const val AU_PER_PC = 206_264.8

    /** The time machine runs from MAX_YEARS ago to MAX_YEARS ahead. */
    const val MAX_YEARS = 2_000_000.0

    /** Sun's absolute visual magnitude. */
    const val SUN_ABS_MAG = 4.83

    /**
     * ICRS/J2000 equatorial to galactic rotation matrix (Hipparcos catalogue, ESA SP-1200 vol. 1, sec. 1.5.3).
     * Row i gives galactic axis i (x to the centre, y to l = 90, z to the north galactic pole).
     */
    private val EQ_TO_GAL = arrayOf(
        doubleArrayOf(-0.0548755604, -0.8734370902, -0.4838350155),
        doubleArrayOf(0.4941094279, -0.4448296300, 0.7469822445),
        doubleArrayOf(-0.8676661490, -0.1980763734, 0.4559837762),
    )

    fun equatorialToGalactic(v: DoubleArray): DoubleArray = DoubleArray(3) { i ->
        EQ_TO_GAL[i][0] * v[0] + EQ_TO_GAL[i][1] * v[1] + EQ_TO_GAL[i][2] * v[2]
    }

    /** Galactic (x to centre, y to l = 90, z to NGP) to scene (X right, Y up, Z to viewer). */
    fun galacticToScene(g: DoubleArray): DoubleArray = doubleArrayOf(-g[1], g[2], -g[0])

    fun equatorialToScene(v: DoubleArray): DoubleArray = galacticToScene(equatorialToGalactic(v))

    /** Unit vector of a direction given in right ascension and declination (degrees), equatorial frame. */
    fun unitFromRaDec(raDeg: Double, decDeg: Double): DoubleArray {
        val a = Math.toRadians(raDeg)
        val d = Math.toRadians(decDeg)
        return doubleArrayOf(cos(d) * cos(a), cos(d) * sin(a), sin(d))
    }

    // ------------------------------------------------------------------ vectors

    fun dot(a: DoubleArray, b: DoubleArray): Double = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    fun norm(a: DoubleArray): Double = sqrt(dot(a, a))

    /** Position after [years] of straight-line motion. */
    fun positionAt(p: DoubleArray, v: DoubleArray, years: Double): DoubleArray =
        doubleArrayOf(p[0] + v[0] * years, p[1] + v[1] * years, p[2] + v[2] * years)

    fun speedKmS(v: DoubleArray): Double = norm(v) * KM_S_PER_PC_PER_YEAR

    // ------------------------------------------------------------------ encounters

    /** When (years from now) and how close (parsecs) a star on a straight line passes the Sun. */
    data class Approach(val years: Double, val distPc: Double)

    fun closestApproach(p: DoubleArray, v: DoubleArray): Approach {
        val vv = dot(v, v)
        if (vv <= 0.0) return Approach(0.0, norm(p))
        val t = -dot(p, v) / vv
        return Approach(t, norm(positionAt(p, v, t)))
    }

    /**
     * Times at which to draw [n] dots along a star's path: from somewhat before the earlier of now and its
     * closest approach to somewhat after the later of the two, and never less than +-[minHalfSpan] years.
     */
    fun trailTimes(approachYears: Double, n: Int, minHalfSpan: Double = 50_000.0): DoubleArray {
        val lo0 = minOf(0.0, approachYears)
        val hi0 = maxOf(0.0, approachYears)
        val pad = maxOf(minHalfSpan, 0.35 * (hi0 - lo0))
        val lo = (lo0 - pad).coerceAtLeast(-MAX_YEARS)
        val hi = (hi0 + pad).coerceAtMost(MAX_YEARS)
        if (n <= 1) return doubleArrayOf(lo)
        return DoubleArray(n) { i -> lo + (hi - lo) * i / (n - 1) }
    }

    // ------------------------------------------------------------------ time slider

    /** Slider value u in [-1, 1] to years from now; cubic, so the recent past and near future get most of the travel. */
    fun yearsFromSlider(u: Double): Double {
        val c = u.coerceIn(-1.0, 1.0)
        return sign(c) * MAX_YEARS * abs(c).pow(3)
    }

    fun sliderFromYears(t: Double): Double {
        val c = t.coerceIn(-MAX_YEARS, MAX_YEARS)
        return sign(c) * (abs(c) / MAX_YEARS).pow(1.0 / 3.0)
    }

    // ------------------------------------------------------------------ appearance

    /** Luminosity in Suns from absolute visual magnitude (visual band, no bolometric correction). */
    fun luminosity(absMag: Double): Double = 10.0.pow(-0.4 * (absMag - SUN_ABS_MAG))

    /** Radius of a star's dot in metres: grows gently with luminosity so faint red dwarfs stay visible. */
    fun dotRadiusMetres(absMag: Double): Double =
        if (absMag.isNaN()) 0.0024 else (0.0035 * luminosity(absMag).pow(0.18)).coerceIn(0.0022, 0.014)

    /** Effective temperature (K) from the B-V colour index (Ballesteros 2012). */
    fun temperatureFromBv(bv: Double): Double {
        val c = if (bv.isNaN()) 0.65 else bv.coerceIn(-0.4, 2.0)
        return 4600.0 * (1.0 / (0.92 * c + 1.7) + 1.0 / (0.92 * c + 0.62))
    }

    /** Approximate display colour (r, g, b in 0..1) of a black body at [kelvin] (Tanner Helland's fit). */
    fun rgbFromTemperature(kelvin: Double): FloatArray {
        val t = kelvin.coerceIn(1000.0, 40000.0) / 100.0
        val r = if (t <= 66.0) 255.0 else 329.698727446 * (t - 60.0).pow(-0.1332047592)
        val g = if (t <= 66.0) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60.0).pow(-0.0755148492)
        val b = when {
            t >= 66.0 -> 255.0
            t <= 19.0 -> 0.0
            else -> 138.5177312231 * ln(t - 10.0) - 305.0447927307
        }
        return floatArrayOf(
            (r.coerceIn(0.0, 255.0) / 255.0).toFloat(),
            (g.coerceIn(0.0, 255.0) / 255.0).toFloat(),
            (b.coerceIn(0.0, 255.0) / 255.0).toFloat(),
        )
    }

    /** Colour bucket (0 until [buckets]) on a log-temperature scale from 2,400 K to 30,000 K; shares materials. */
    fun colourBucket(kelvin: Double, buckets: Int = 20): Int {
        val lo = ln(2400.0)
        val hi = ln(30000.0)
        val f = ((ln(kelvin.coerceIn(2400.0, 30000.0)) - lo) / (hi - lo))
        return (f * (buckets - 1) + 0.5).toInt().coerceIn(0, buckets - 1)
    }

    /** Temperature at the centre of [bucket]. */
    fun bucketTemperature(bucket: Int, buckets: Int = 20): Double {
        val lo = ln(2400.0)
        val hi = ln(30000.0)
        return kotlin.math.exp(lo + (hi - lo) * bucket / (buckets - 1).toDouble())
    }

    // ------------------------------------------------------------------ rotation (same convention as the globe app)

    /** Quaternion (x, y, z, w) for a turn of [yaw] about +Y followed by [pitch] about +X: q = qPitch * qYaw. */
    fun quaternion(yaw: Double, pitch: Double): DoubleArray {
        val sy = sin(yaw / 2); val cy = cos(yaw / 2)
        val sp = sin(pitch / 2); val cp = cos(pitch / 2)
        return doubleArrayOf(sp * cy, cp * sy, sp * sy, cp * cy)
    }

    fun shortestDelta(from: Double, to: Double): Double {
        var d = (to - from) % (2 * PI)
        if (d > PI) d -= 2 * PI
        if (d <= -PI) d += 2 * PI
        return d
    }

    fun easeAngle(current: Double, target: Double, k: Double): Double {
        val d = shortestDelta(current, target)
        return if (abs(d) < 1e-3) target else current + d * k
    }

    // ------------------------------------------------------------------ scale rings

    /** Light-year rings drawn for a view of radius [rangePc]: the largest three round numbers inside it. */
    fun ringsLy(rangePc: Double): List<Double> {
        val maxLy = rangePc * LY_PER_PC * 1.001
        return listOf(5.0, 10.0, 25.0, 50.0, 75.0).filter { it <= maxLy }.takeLast(3)
    }

    // ------------------------------------------------------------------ words

    /** The calendar year in which light now arriving from [distPc] left its star. */
    fun lightLeftYear(distPc: Double, nowYear: Int): Long = nowYear - (distPc * LY_PER_PC).roundToLong()

    fun formatDistance(pc: Double): String {
        val ly = pc * LY_PER_PC
        return when {
            pc < 0.1 -> String.format(Locale.US, "%.3f pc (%,d au)", pc, (pc * AU_PER_PC).roundToLong())
            ly < 10.0 -> String.format(Locale.US, "%.2f ly (%.2f pc)", ly, pc)
            else -> String.format(Locale.US, "%.1f ly (%.1f pc)", ly, pc)
        }
    }

    /** "now", "38,000 years from now", "1.29 million years ago". */
    fun formatYears(t: Double): String {
        val a = abs(t)
        if (a < 50.0) return "now"
        val amount = when {
            a >= 1_000_000.0 -> String.format(Locale.US, "%.2f million years", a / 1e6)
            a >= 10_000.0 -> String.format(Locale.US, "%,d years", (a / 1000.0).roundToLong() * 1000L)
            a >= 1_000.0 -> String.format(Locale.US, "%,d years", (a / 100.0).roundToLong() * 100L)
            else -> String.format(Locale.US, "%,d years", (a / 10.0).roundToLong() * 10L)
        }
        return if (t > 0) "$amount from now" else "$amount ago"
    }
}

/** Spectral classes, from the first letter of the catalogue's spectral type. */
enum class SpectralClass(val letter: String, val blurb: String) {
    O("O", "A blue giant: hot, massive and short-lived."),
    B("B", "A hot blue-white star, many times the Sun's mass."),
    A("A", "A white star hotter and brighter than the Sun, like Sirius and Vega."),
    F("F", "A yellow-white star a little hotter than the Sun."),
    G("G", "A yellow star like the Sun."),
    K("K", "An orange dwarf: a bit cooler and smaller than the Sun, and very long-lived."),
    M("M", "A red dwarf: small, cool and dim. About three in four stars near the Sun are red dwarfs."),
    D("D", "A white dwarf: the cooling, Earth-sized core left when a star like the Sun dies."),
    L("L", "A brown dwarf or very cool star, glowing mostly in infrared."),
    T("T", "A brown dwarf: too small to burn hydrogen, glowing faintly as it cools."),
    UNKNOWN("?", "Spectral type not in the catalogue.");

    companion object {
        fun of(spect: String): SpectralClass {
            // Class letters are upper case; lower-case prefixes such as "sd" (subdwarf), "d" (dwarf) or "k"
            // (Am-star notation) are dropped first, so "sdM4" is an M star and "DA2" a white dwarf.
            val s = spect.trim().dropWhile { it.isLowerCase() }
            if (s.isEmpty()) return UNKNOWN
            for (ch in s) {
                when (ch) {
                    'O' -> return O
                    'B' -> return B
                    'A' -> return A
                    'F' -> return F
                    'G' -> return G
                    'K' -> return K
                    'M' -> return M
                    'D' -> return D
                    'L' -> return L
                    'T' -> return T
                }
            }
            return UNKNOWN
        }
    }
}
