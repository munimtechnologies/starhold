// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.astro

import com.munimtech.starhold.data.Star

/** A star's closest pass by the Sun on a straight line, within the time machine's range. */
data class Encounter(val star: Star, val years: Double, val distPc: Double, val speedKmS: Double)

/** The nearest star to the Sun at some moment. */
data class Nearest(val star: Star, val distPc: Double)

object Encounters {
    /**
     * Faster than this relative to the Sun is almost always a bad catalogue velocity for a nearby disc star;
     * such stars are left out of the encounter list (they still move in the scene).
     */
    const val MAX_PLAUSIBLE_KM_S = 300.0

    /**
     * The closest straight-line approaches to the Sun within +-[maxYears], nearest first. Only stars with a
     * measured radial velocity count: without it the motion towards or away from us is unknown.
     */
    fun find(
        stars: List<Star>,
        maxYears: Double = StarMath.MAX_YEARS,
        maxDistPc: Double = 3.0,
        limit: Int = 12,
    ): List<Encounter> =
        stars.asSequence()
            .filter { !it.isSun && it.rvKnown }
            .mapNotNull { s ->
                val speed = StarMath.speedKmS(s.vel)
                if (speed > MAX_PLAUSIBLE_KM_S) return@mapNotNull null
                val a = StarMath.closestApproach(s.pos, s.vel)
                if (kotlin.math.abs(a.years) > maxYears || a.distPc > maxDistPc) null
                else Encounter(s, a.years, a.distPc, speed)
            }
            .sortedBy { it.distPc }
            .take(limit)
            .toList()

    /**
     * The star nearest the Sun [years] from now. Away from the present only stars with full 3D motion are
     * considered, because the others' distances are unknown once time moves.
     */
    fun nearestAt(stars: List<Star>, years: Double): Nearest? {
        val present = kotlin.math.abs(years) < 1.0
        var best: Star? = null
        var bestD = Double.MAX_VALUE
        for (s in stars) {
            if (s.isSun) continue
            if (!present && !s.rvKnown) continue
            val p = if (present) s.pos else StarMath.positionAt(s.pos, s.vel, years)
            val d = StarMath.norm(p)
            if (d < bestD) {
                bestD = d
                best = s
            }
        }
        return best?.let { Nearest(it, bestD) }
    }

    /** Distance (pc) from the Sun of [s] at each of [times]. */
    fun distanceCurve(s: Star, times: DoubleArray): DoubleArray =
        DoubleArray(times.size) { i -> StarMath.norm(StarMath.positionAt(s.pos, s.vel, times[i])) }
}
