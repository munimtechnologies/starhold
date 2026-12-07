// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.data

import com.munimtech.starhold.astro.SpectralClass
import com.munimtech.starhold.astro.StarMath

/**
 * White dwarfs' motion towards or away from us.
 *
 * A white dwarf packs about half the Sun's mass into a ball the size of the Earth, so light climbing out of it
 * loses energy: its spectral lines are shifted to the red by its own gravity, typically by 20-80 km/s (Sirius B:
 * 80.7 km/s, Joyce et al. 2018, MNRAS 481, 2361). A white dwarf's catalogue "radial velocity" is that shift plus its
 * real motion, and the two cannot be told apart without knowing its mass and radius. HYG carries such line
 * velocities for some white dwarfs (GJ 3121: +64 km/s, GJ 2092: +55 km/s), which put them on false close passes
 * by the Sun. So, while the catalogue is read:
 *  - a white dwarf in a multiple system (Gliese/GJ designation with a component letter, e.g. "Gl 166B") whose
 *    companion is an ordinary star with a measured radial velocity takes the companion's radial velocity, as
 *    astronomers do (orbital motion in these wide pairs is a few km/s at most); its own proper motion is kept;
 *  - every other white dwarf keeps only its motion across the sky, and its radial velocity counts as unknown,
 *    like any star without one.
 * Applied before [GaiaOverrides], so a system the Gaia table covers (Gl 620.1) still ends with Gaia's numbers.
 * Pure Kotlin, unit tested.
 */
object WhiteDwarfs {
    /** Added to [Star.ids] of a white dwarf whose radial velocity comes from its companion. */
    const val COMPANION_NOTE = "radial velocity of its companion"

    fun isWhiteDwarf(star: Star): Boolean = !star.isSun && SpectralClass.of(star.spect) == SpectralClass.D

    /** [vel] with the part along [pos] (towards or away from the Sun) removed. */
    fun tangential(pos: DoubleArray, vel: DoubleArray): DoubleArray {
        val r = StarMath.norm(pos)
        if (r <= 0.0) return vel.copyOf()
        val u = DoubleArray(3) { pos[it] / r }
        val vr = StarMath.dot(vel, u)
        return DoubleArray(3) { vel[it] - vr * u[it] }
    }

    /** Speed towards (negative) or away from (positive) the Sun, km/s. */
    fun radialKmS(pos: DoubleArray, vel: DoubleArray): Double {
        val r = StarMath.norm(pos)
        if (r <= 0.0) return 0.0
        return StarMath.dot(vel, pos) / r * StarMath.KM_S_PER_PC_PER_YEAR
    }

    /**
     * The system part of a Gliese/GJ designation with a component letter: "Gl 166B" -> "GJ166",
     * "Gl 620.1 B" -> "GJ620.1". Null for a designation without a component letter ("GJ 3121") or another
     * catalogue ("HIP 8709").
     */
    fun systemKey(designation: String): String? {
        val n = GaiaOverrides.normalise(designation)
        if (!n.startsWith("GJ") || n.length < 4) return null
        if (!n.last().isLetter()) return null
        val base = n.dropLast(1)
        if (!base.last().isDigit()) return null
        return base
    }

    private fun names(star: Star): List<String> =
        (listOf(star.name) + star.ids.split(" · ")).map { it.trim() }.filter { it.isNotEmpty() }

    /** Every star's Gliese/GJ system with its component letter (' ' when the designation has none). */
    private fun systems(stars: List<Star>): Map<String, List<Pair<Char, Star>>> {
        val members = HashMap<String, MutableList<Pair<Char, Star>>>()
        for (s in stars) {
            if (s.isSun) continue
            for (n in names(s)) {
                val norm = GaiaOverrides.normalise(n)
                if (!norm.startsWith("GJ")) continue
                val key = systemKey(n)
                if (key != null) {
                    members.getOrPut(key) { ArrayList() }.add(norm.last() to s)
                } else {
                    members.getOrPut(norm) { ArrayList() }.add(' ' to s)
                }
            }
        }
        return members
    }

    /** The ordinary star with a measured radial velocity that shares [wd]'s system (component A first), or null. */
    fun companion(wd: Star, stars: List<Star>): Star? = companion(wd, systems(stars))

    private fun companion(wd: Star, members: Map<String, List<Pair<Char, Star>>>): Star? =
        names(wd).mapNotNull { systemKey(it) }
            .flatMap { members[it].orEmpty() }
            .filter { (_, c) -> c != wd && c.rvKnown && !isWhiteDwarf(c) }
            .sortedBy { (letter, _) -> if (letter == ' ') 'A' else letter }
            .map { it.second }
            .firstOrNull()

    private fun fix(wd: Star, members: Map<String, List<Pair<Char, Star>>>): Star {
        val across = tangential(wd.pos, wd.vel)
        val c = companion(wd, members) ?: return wd.copy(vel = across, rvKnown = false, rvKmS = 0.0)
        val r = StarMath.norm(wd.pos)
        if (r <= 0.0) return wd.copy(vel = across, rvKnown = false, rvKmS = 0.0)
        val k = c.rvKmS / StarMath.KM_S_PER_PC_PER_YEAR
        val vel = DoubleArray(3) { across[it] + k * wd.pos[it] / r }
        val ids = (wd.ids.split(" · ").map { it.trim() }.filter { it.isNotEmpty() } + COMPANION_NOTE)
            .distinct().joinToString(" · ")
        return wd.copy(vel = vel, rvKnown = true, rvKmS = c.rvKmS, ids = ids)
    }

    fun apply(stars: List<Star>): List<Star> {
        if (stars.none { isWhiteDwarf(it) }) return stars
        val members = systems(stars)
        return stars.map { s -> if (isWhiteDwarf(s)) fix(s, members) else s }
    }

    /** True when [star]'s radial velocity was taken from its companion here. */
    fun tookCompanionRv(star: Star): Boolean = star.ids.contains(COMPANION_NOTE)
}
