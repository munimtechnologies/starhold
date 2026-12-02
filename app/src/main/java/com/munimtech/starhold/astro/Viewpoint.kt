// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.astro

import com.munimtech.starhold.data.Star
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.log10

/** One star in the sky of a viewpoint; [star] is null for the Sun. */
data class SkyStar(val star: Star?, val name: String, val distPc: Double, val apparentMag: Double)

/** How the Sun looks from somewhere else: distance, apparent magnitude, and where in the sky (J2000). */
data class SunView(val distPc: Double, val apparentMag: Double, val raDeg: Double, val decDeg: Double)

/**
 * "Stand at another star": the field re-centred on a nearby star, so the Sun becomes one dot among many.
 * Everything here is pure maths on catalogue values (no SDK types), so it is unit tested on the JVM.
 *
 * The bundled catalogue holds every star within [catalogue range] of the Sun, so around a star d parsecs away
 * it is complete only out to (range - d). The app never shows a viewpoint's sky beyond that radius.
 */
object Viewpoint {
    /** Faintest apparent magnitude a person sees without a telescope under a dark sky. */
    const val NAKED_EYE_MAG = 6.0

    /** A viewpoint must have the catalogue complete at least this far around it (parsecs). */
    const val MIN_COVERED_PC = 5.0

    /**
     * Stars closer than this to the viewpoint (parsecs, about 4,000 au) are treated as members of the same
     * multiple system. Catalogue distances of a pair's members come from separate parallaxes, so their
     * computed separation is not reliable at this scale; they are listed apart and never ranked.
     */
    const val COMPANION_PC = 0.02

    /** Apparent magnitude of a star of absolute magnitude [absMag] seen from [distPc] parsecs. */
    fun apparentMag(absMag: Double, distPc: Double): Double =
        if (absMag.isNaN() || distPc <= 0.0) Double.NaN else absMag + 5.0 * log10(distPc / 10.0)

    /** Where [s] is relative to the viewpoint [o] (null = the Sun), [years] from now, in scene parsecs. */
    fun relativePosition(s: Star, o: Star?, years: Double): DoubleArray {
        val p = StarMath.positionAt(s.pos, s.vel, years)
        if (o == null) return p
        val q = StarMath.positionAt(o.pos, o.vel, years)
        return doubleArrayOf(p[0] - q[0], p[1] - q[1], p[2] - q[2])
    }

    /** Velocity of [s] relative to the viewpoint [o] (null = the Sun), parsecs per year. */
    fun relativeVelocity(s: Star, o: Star?): DoubleArray =
        if (o == null) s.vel else doubleArrayOf(s.vel[0] - o.vel[0], s.vel[1] - o.vel[1], s.vel[2] - o.vel[2])

    /** Where the Sun is relative to the viewpoint [o], [years] from now (the Sun sits at the scene origin). */
    fun sunPosition(o: Star?, years: Double): DoubleArray {
        if (o == null) return doubleArrayOf(0.0, 0.0, 0.0)
        val q = StarMath.positionAt(o.pos, o.vel, years)
        return doubleArrayOf(-q[0], -q[1], -q[2])
    }

    /** Radius (pc) around [o] inside which the catalogue holds every star; the full range around the Sun. */
    fun coveredRangePc(o: Star?, catalogueRangePc: Double): Double =
        if (o == null) catalogueRangePc else (catalogueRangePc - o.distPc).coerceAtLeast(0.0)

    /**
     * True when the app offers "Stand here" for [s]: the catalogue must be complete at least [MIN_COVERED_PC]
     * around it, and its full 3D motion must be known so that the time machine still makes sense from there.
     */
    fun canStandAt(s: Star, catalogueRangePc: Double): Boolean =
        !s.isSun && s.rvKnown && coveredRangePc(s, catalogueRangePc) >= MIN_COVERED_PC

    /** Scene-frame vector back to equatorial J2000. The frame change is a rotation, so its inverse is the transpose. */
    fun sceneToEquatorial(v: DoubleArray): DoubleArray = DoubleArray(3) { j ->
        val e = DoubleArray(3)
        e[j] = 1.0
        StarMath.dot(v, StarMath.equatorialToScene(e))
    }

    /** Right ascension (0 to 360) and declination (degrees) of an equatorial vector. */
    fun raDec(eq: DoubleArray): DoubleArray {
        val r = StarMath.norm(eq)
        if (r == 0.0) return doubleArrayOf(0.0, 0.0)
        var ra = Math.toDegrees(atan2(eq[1], eq[0]))
        if (ra < 0.0) ra += 360.0
        val dec = Math.toDegrees(asin((eq[2] / r).coerceIn(-1.0, 1.0)))
        return doubleArrayOf(ra, dec)
    }

    /** The Sun seen from [o], [years] from now (straight-line motion). */
    fun sunFrom(o: Star, years: Double = 0.0): SunView {
        val toSun = sunPosition(o, years)
        val d = StarMath.norm(toSun)
        val rd = raDec(sceneToEquatorial(toSun))
        return SunView(d, apparentMag(StarMath.SUN_ABS_MAG, d), rd[0], rd[1])
    }

    /** Members of [o]'s own system: catalogue stars closer to it than [COMPANION_PC] (never [o] itself). */
    fun companions(o: Star, stars: List<Star>): List<Star> =
        stars.filter { it != o && !it.isSun && StarMath.norm(relativePosition(it, o, 0.0)) < COMPANION_PC }

    /**
     * Every star in [o]'s sky with a known absolute magnitude within [withinPc] of it, the Sun included and
     * [o]'s own companions left out, brightest first, [years] from now.
     */
    fun skyFrom(o: Star, stars: List<Star>, withinPc: Double, years: Double = 0.0): List<SkyStar> {
        val out = ArrayList<SkyStar>()
        val sun = sunFrom(o, years)
        if (sun.distPc <= withinPc) out += SkyStar(null, "the Sun", sun.distPc, sun.apparentMag)
        val skip = companions(o, stars).toSet()
        for (s in stars) {
            if (s == o || s.isSun || s.absMag.isNaN() || s in skip) continue
            val d = StarMath.norm(relativePosition(s, o, years))
            if (d < COMPANION_PC || d > withinPc) continue
            out += SkyStar(s, s.name, d, apparentMag(s.absMag, d))
        }
        out.sortBy { it.apparentMag }
        return out
    }

    /** The Sun's place (1 = brightest) in [sky], or 0 when it is not in it. */
    fun sunRank(sky: List<SkyStar>): Int = sky.indexOfFirst { it.star == null } + 1

    /**
     * The star the guided tour stands at: the nearest star to the Sun that people see without a telescope,
     * among those the app can stand at.
     */
    fun tourViewpoint(stars: List<Star>, catalogueRangePc: Double): Star? =
        stars.filter { !it.mag.isNaN() && it.mag <= NAKED_EYE_MAG && canStandAt(it, catalogueRangePc) }
            .minByOrNull { it.distPc }

    /** "1st", "2nd", "3rd", "4th", "11th", "21st" ... */
    fun ordinal(k: Int): String {
        val suffix = if (k % 100 in 11..13) "th" else when (k % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$k$suffix"
    }

    /** Right ascension in hours and minutes, e.g. "2h 40m". */
    fun formatRa(raDeg: Double): String {
        val totalMin = Math.round(raDeg / 15.0 * 60.0).toInt() % (24 * 60)
        return "${totalMin / 60}h ${totalMin % 60}m"
    }

    /** Declination in whole degrees with a sign, e.g. "+61°". */
    fun formatDec(decDeg: Double): String {
        val d = Math.round(decDeg).toInt()
        return if (d >= 0) "+$d°" else "−${-d}°"
    }
}
