// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.data

import com.munimtech.starhold.astro.StarMath
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gaia DR3 astrometry for the stars whose close passes by the Sun the app talks about.
 *
 * HYG's motions come mostly from Hipparcos (1997) and the old Gliese catalogue. For most stars that is fine at
 * this scale, but a close pass depends on the tiny sideways motion of a star coming almost straight at us, and
 * on one radial velocity, so a single bad number puts a star in the "close encounters" list that never comes
 * near us (or hides one that does). Every star HYG put inside 2.3 pc of the Sun within +-2 Myr was checked
 * against Gaia DR3 on 2026-12-04. What changed:
 *  - Gliese 710: Hipparcos had its sideways motion wrong; HYG puts its closest pass at 0.374 pc, Gaia DR3 gives
 *    about 0.05 pc (de la Fuente Marcos & de la Fuente Marcos 2022, RNAAS 6, 136; Bailer-Jones 2022, ApJL 935,
 *    L9, arXiv:2207.06258, 0.0636 pc with the Galaxy's pull included).
 *  - GJ 2005: HYG's radial velocity is -220 km/s (second closest pass, 0.74 pc); Gaia DR3 measures -29 km/s and
 *    Basri & Marcy (1995) -36 km/s, so it never comes within 5 pc.
 *  - Gl 358: HYG's radial velocity is +142 km/s (a pass at 1.87 pc); Gaia DR3 measures +18.1 km/s, closest 8.2 pc.
 *  - Gl 620.1 (HD 147513 and its white dwarf): HYG gives the white dwarf B +52 km/s, a white dwarf's spectrum
 *    is shifted by its own gravity, so its line velocity is not its motion. B shares A's motion (Gaia DR3
 *    +12.85 km/s); the pair passed 4.3 pc from the Sun 870,000 years ago, not 1.19 pc.
 *  - GJ 2097: HYG puts it at 6.41 pc (an old photometric distance); Gaia DR3's parallax puts it at 24.5 pc,
 *    and it never comes within 18 pc.
 *  - HD 63433 (HIP 38228, a young star with planets): radial velocity -18.7 -> -16.07 km/s; the pass moves from
 *    1.84 pc to 2.23 pc, at 1.35 Myr instead of 1.14 Myr.
 *  - Ross 248, Gliese 445, Barnard's Star: Gaia DR3 values, little change.
 *  - GJ 3106 is not a neighbour at all: HYG lists it at 13 pc (Gliese catalogue parallax 76.7 mas), but it is a
 *    B5 star, and Gaia DR3 source 512859059822896000 (G 9.91, 6.8 arcsec from the catalogue place) has a
 *    parallax of 0.937 mas, about 1,070 pc. It is left out of the 25 pc field ([NOT_NEARBY]).
 * Checked and left as HYG has them, because Gaia DR3 agrees: Gl 208 (1.63 pc, -515 kyr), Kapteyn's Star (2.16 pc,
 * -11 kyr), Gl 783 AB (2.05 pc, +40 kyr).
 *
 * Values: Gaia DR3 gaia_source (Gaia Collaboration, Vallenari et al. 2023), epoch J2016.0, queried from the
 * ESA Gaia archive on 2026-12-04 (ESA/Gaia/DPAC, CC BY-SA 3.0 IGO). Gaia DR3 source ids for the Gliese names were
 * taken from the Fifth Catalogue of Nearby Stars (CNS5, Golovin et al. 2023, A&A 670, A19). The 16 years between
 * J2016 and the catalogue's epoch move none of these stars by more than 0.002 pc, so positions are used as they are.
 *
 * Applied once, while the catalogue is read (StarCsv.parse), so the scene, the encounter list, the tour and the
 * data report all see the same numbers. Pure Kotlin, unit tested.
 */
object GaiaOverrides {
    /** One system's Gaia DR3 astrometry. [pmRaMasYr] is mu_alpha* (already multiplied by cos dec). */
    data class Astrometry(
        /** Gliese/GJ (or HD) designation as written in HYG's gl column (or as the star's name). */
        val designation: String,
        val hip: Int?,
        val gaiaDr3: Long,
        val raDeg: Double,
        val decDeg: Double,
        val parallaxMas: Double,
        val pmRaMasYr: Double,
        val pmDecMasYr: Double,
        val rvKmS: Double,
        val commonName: String,
    ) {
        val distPc: Double get() = 1000.0 / parallaxMas
    }

    /** A catalogue row that Gaia DR3 shows is far beyond the field; it is dropped while reading. */
    data class NotNearby(val designation: String, val gaiaDr3: Long, val parallaxMas: Double, val why: String) {
        val distPc: Double get() = 1000.0 / parallaxMas
    }

    /** A catalogue row matched to an entry; [companion] rows (B, C, ...) get the system's motion, not its position. */
    data class Match(val astrometry: Astrometry, val companion: Boolean)

    /** Tangential speed in km/s of a star [1] pc away moving [1] arcsecond per year (one au per year). */
    const val KM_S_PER_ARCSEC_YR_PC = 4.740470446

    const val SOURCE_NOTE = "motion from Gaia DR3"

    val TABLE: List<Astrometry> = listOf(
        Astrometry("Gl 710", 89825, 4270814637616488064L, 274.961836, -1.938613, 52.3963, -0.4141, -0.1085, -14.42, "Gliese 710"),
        Astrometry("GJ 2005", null, 2322561156529549440L, 6.18361, -27.13726, 129.3167, -92.739, 695.956, -28.98, "LHS 1070"),
        Astrometry("Gl 905", null, 1926461164913660160L, 355.48002, 44.17038, 316.4812, 112.527, -1591.65, -77.29, "Ross 248"),
        Astrometry("Gl 445", 57544, 1129149723913123456L, 176.93941, 78.6933, 190.3251, 748.418, 480.804, -111.51, "Gliese 445"),
        Astrometry("Gl 699", 87937, 4472832130942575872L, 269.4485, 4.73942, 546.9759, -801.551, 10362.394, -110.47, "Barnard's Star"),
        Astrometry("Gl 358", 47425, 5425628298649940608L, 144.940096, -41.06597, 104.0957, -527.1472, 357.0394, 18.06, "Gliese 358"),
        Astrometry("Gl 620.1", 80337, 6018047019138644480L, 246.005803, -39.192966, 77.5655, 73.7484, 3.3665, 12.85, "HD 147513"),
        Astrometry("GJ 2097", null, 3943234217765374336L, 196.767525, 20.810382, 40.8742, -94.9436, -81.5227, -12.18, "GJ 2097"),
        Astrometry("HD 63433", 38228, 875071278432954240L, 117.479368, 27.363133, 44.6848, -10.2201, -11.2353, -16.07, "HD 63433"),
    )

    val NOT_NEARBY: List<NotNearby> = listOf(
        NotNearby("GJ 3106", 512859059822896000L, 0.937, "a B5 star about 1,070 pc away; the old 76.7 mas parallax was wrong"),
    )

    /** Position in the catalogue's equatorial frame, parsecs. */
    fun equatorialPosition(a: Astrometry): DoubleArray {
        val u = StarMath.unitFromRaDec(a.raDeg, a.decDeg)
        val d = a.distPc
        return doubleArrayOf(u[0] * d, u[1] * d, u[2] * d)
    }

    /** Space velocity in the catalogue's equatorial frame, parsecs per year (radial + both proper motions). */
    fun equatorialVelocity(a: Astrometry): DoubleArray {
        val ra = Math.toRadians(a.raDeg)
        val dec = Math.toRadians(a.decDeg)
        val r = StarMath.unitFromRaDec(a.raDeg, a.decDeg)
        val east = doubleArrayOf(-sin(ra), cos(ra), 0.0)
        val north = doubleArrayOf(-sin(dec) * cos(ra), -sin(dec) * sin(ra), cos(dec))
        val vEast = KM_S_PER_ARCSEC_YR_PC * (a.pmRaMasYr / 1000.0) * a.distPc
        val vNorth = KM_S_PER_ARCSEC_YR_PC * (a.pmDecMasYr / 1000.0) * a.distPc
        val k = 1.0 / StarMath.KM_S_PER_PC_PER_YEAR
        return DoubleArray(3) { i -> (a.rvKmS * r[i] + vEast * east[i] + vNorth * north[i]) * k }
    }

    /** "Gl 710", "GL710" and "GJ 710" all become "GJ710"; a trailing component letter is kept ("GJ2005B"). */
    fun normalise(designation: String): String {
        val s = designation.uppercase().replace(" ", "")
        return if (s.startsWith("GL")) "GJ" + s.substring(2) else s
    }

    private fun names(star: Star): List<String> =
        (listOf(star.name) + star.ids.split(" · ")).map { it.trim() }.filter { it.isNotEmpty() }

    /** The entry for [star], matched on its Gliese/GJ designation (with or without a component letter) or HIP number. */
    fun match(star: Star): Match? {
        if (star.isSun) return null
        val candidates = names(star)
        for (a in TABLE) {
            val key = normalise(a.designation)
            for (n in candidates) {
                if (a.hip != null && n == "HIP ${a.hip}") return Match(a, companion = false)
                val nn = normalise(n)
                if (nn == key) return Match(a, companion = false)
                if (nn.length == key.length + 1 && nn.startsWith(key) && nn.last().isLetter()) {
                    return Match(a, companion = nn.last() != 'A')
                }
            }
        }
        return null
    }

    /** The [NOT_NEARBY] entry for [star] (exact designation, any component), or null. */
    fun notNearby(star: Star): NotNearby? {
        if (star.isSun) return null
        val normalised = names(star).map { normalise(it) }
        return NOT_NEARBY.firstOrNull { x ->
            val key = normalise(x.designation)
            normalised.any { nn -> nn == key || (nn.length == key.length + 1 && nn.startsWith(key) && nn.last().isLetter()) }
        }
    }

    /** [star] with Gaia DR3's motion (and, for the primary, its position and distance). */
    fun override(star: Star, m: Match): Star {
        val a = m.astrometry
        val vel = StarMath.equatorialToScene(equatorialVelocity(a))
        val extra = if (m.companion) listOf(SOURCE_NOTE) else listOf("Gaia DR3 ${a.gaiaDr3}", SOURCE_NOTE)
        val ids = (star.ids.split(" · ").map { it.trim() }.filter { it.isNotEmpty() } + extra).distinct().joinToString(" · ")
        return if (m.companion) {
            star.copy(vel = vel, rvKnown = true, rvKmS = a.rvKmS, ids = ids)
        } else {
            star.copy(
                distPc = a.distPc,
                pos = StarMath.equatorialToScene(equatorialPosition(a)),
                vel = vel,
                rvKnown = true,
                rvKmS = a.rvKmS,
                ids = ids,
            )
        }
    }

    fun apply(stars: List<Star>): List<Star> =
        stars.filter { notNearby(it) == null }.map { s -> match(s)?.let { override(s, it) } ?: s }

    /** True when [star]'s motion in the app comes from this table. */
    fun isOverridden(star: Star): Boolean = star.ids.contains(SOURCE_NOTE)
}
