// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.GaiaOverrides
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarCsv
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The Gaia DR3 overrides. Expected numbers worked out by hand from the table (straight-line motion; tangential
 * speed = 4.74047 * proper motion [arcsec/yr] * distance [pc]; closest = d * v_t / v; time = d * v_r / v^2):
 *   Gliese 710: d = 1000 / 52.3963 = 19.085 pc; proper motion 0.4281 mas/yr -> 0.0387 km/s across the sky;
 *     closest pass 19.085 * 0.0387 / 14.42 = 0.0513 pc (about 10,570 au), 19.085 pc / 14.42 km/s = 1.294 Myr ahead.
 *     Published: 0.052 pc at 1.29 Myr (de la Fuente Marcos 2022), 0.0636 pc with the Galaxy's pull (Bailer-Jones 2022).
 *   Barnard's Star: 10.393 arcsec/yr at 1.8282 pc -> 90.08 km/s across, with -110.47 km/s radial -> 142.5 km/s.
 *   GJ 2005: 0.7021 arcsec/yr at 7.733 pc -> 25.74 km/s across, -28.98 radial -> closest 5.1 pc, not the 0.74 pc
 *     HYG's -220 km/s gave.
 *   Gl 358: d = 9.6065 pc, 636.68 mas/yr -> 28.994 km/s across, +18.06 radial -> v 34.159; closest 8.154 pc,
 *     145,390 years ago (HYG's +142 km/s gave 1.87 pc).
 *   Gl 620.1 A: d = 12.8923 pc, 73.825 mas/yr -> 4.5119 km/s across, +12.85 radial -> v 13.619; closest 4.2711 pc,
 *     873,340 years ago.
 *   GJ 2097: d = 24.4653 pc, 125.141 mas/yr -> 14.5135 km/s across, -12.18 radial -> v 18.947; closest 18.740 pc,
 *     811,630 years ahead.
 *   HD 63433 (HIP 38228): d = 22.3789 pc, 15.1882 mas/yr -> 1.6113 km/s across, -16.07 radial -> v 16.1506;
 *     closest 2.2327 pc, 1,348,110 years ahead.
 */
class GaiaOverridesTest {
    private fun entry(designation: String) = GaiaOverrides.TABLE.first { it.designation == designation }

    /** A catalogue row with deliberately wrong (old) motion, as HYG might carry it. */
    private fun hygStar(id: Int, name: String, ids: String, pos: DoubleArray, rv: Double = -13.8) = Star(
        id = id, name = name, spect = "K7Vk", distPc = StarMath.norm(pos), mag = 9.7, absMag = 8.2, bv = 1.4,
        pos = pos, vel = doubleArrayOf(1e-6, -2e-6, 1.4e-5), rvKnown = true, rvKmS = rv, constellation = "Ser", ids = ids,
    )

    private fun overridden(name: String, ids: String, pos: DoubleArray = doubleArrayOf(1.0, -19.0, -0.6)): Star {
        val s = hygStar(7, name, ids, pos)
        val m = GaiaOverrides.match(s)
        assertNotNull("no override matched $name / $ids", m)
        return GaiaOverrides.override(s, m!!)
    }

    @Test
    fun gliese710PassesInsideTheOortCloudIn1point29MillionYears() {
        val s = overridden("Gl 710", "HIP 89825 · HD 168442")
        assertEquals(19.085, s.distPc, 0.001)
        val a = StarMath.closestApproach(s.pos, s.vel)
        assertTrue("closest pass ${a.distPc} pc", a.distPc < 0.07)
        assertEquals(0.0513, a.distPc, 0.0015)
        assertEquals(10_570.0, a.distPc * StarMath.AU_PER_PC, 300.0)
        assertTrue("pass at ${a.years} years", a.years in 1.2e6..1.4e6)
        assertEquals(1.294e6, a.years, 0.005e6)
        assertEquals(14.42, StarMath.speedKmS(s.vel), 0.01)
        assertTrue(s.ids, s.ids.contains("Gaia DR3 4270814637616488064") && s.ids.contains(GaiaOverrides.SOURCE_NOTE))
        assertTrue(GaiaOverrides.isOverridden(s))
    }

    @Test
    fun theRadialVelocityAndSpeedSurviveTheRotationIntoTheSceneFrame() {
        val barnard = overridden("Barnard's Star", "HIP 87937 · Gl 699")
        assertEquals(142.54, StarMath.speedKmS(barnard.vel), 0.1)
        val radial = StarMath.dot(barnard.pos, barnard.vel) / StarMath.norm(barnard.pos) * StarMath.KM_S_PER_PC_PER_YEAR
        assertEquals(-110.47, radial, 1e-3)
        assertEquals(1000.0 / 546.9759, StarMath.norm(barnard.pos), 1e-9)
        // The position is Gaia's direction: RA 269.4485, Dec +4.73942.
        val eq = GaiaOverrides.equatorialPosition(entry("Gl 699"))
        val expected = StarMath.equatorialToScene(eq)
        for (i in 0..2) assertEquals(expected[i], barnard.pos[i], 1e-12)
    }

    @Test
    fun gj2005NoLongerComesClose() {
        val s = overridden("GJ 2005", "", doubleArrayOf(6.0, 0.6, -3.5))
        assertEquals(-28.98, s.rvKmS, 1e-9)
        val a = StarMath.closestApproach(s.pos, s.vel)
        assertEquals(5.13, a.distPc, 0.05)
        assertTrue(Encounters.find(listOf(s)).isEmpty())
    }

    @Test
    fun gliese358sOldRadialVelocityWasWrong() {
        val s = overridden("Gl 358", "HIP 47425")
        assertEquals(18.06, s.rvKmS, 1e-9)
        assertEquals(9.6065, s.distPc, 0.0005)
        assertEquals(34.159, StarMath.speedKmS(s.vel), 0.01)
        val a = StarMath.closestApproach(s.pos, s.vel)
        assertEquals(8.154, a.distPc, 0.01)
        assertEquals(-145_390.0, a.years, 1_500.0)
        assertTrue(Encounters.find(listOf(s)).isEmpty())
    }

    @Test
    fun hd147513AndItsWhiteDwarfShareOneSlowMotion() {
        val a = overridden("Gl 620.1A", "HIP 80337 · HD 147513")
        assertEquals(12.8923, a.distPc, 0.0005)
        assertEquals(12.85, a.rvKmS, 1e-9)
        val pa = StarMath.closestApproach(a.pos, a.vel)
        assertEquals(4.2711, pa.distPc, 0.005)
        assertEquals(-873_340.0, pa.years, 2_000.0)
        assertTrue(Encounters.find(listOf(a)).isEmpty())

        // The white dwarf: matched as a companion through its own designation (its HIP number differs).
        val pos = StarMath.equatorialToScene(GaiaOverrides.equatorialPosition(entry("Gl 620.1")))
        val b = hygStar(9, "Gl 620.1B", "HIP 80300", pos, rv = 52.0)
        val m = GaiaOverrides.match(b)
        assertNotNull(m)
        assertTrue(m!!.companion)
        val ob = GaiaOverrides.override(b, m)
        assertEquals(12.85, ob.rvKmS, 1e-9)
        for (i in 0..2) assertEquals(a.vel[i], ob.vel[i], 1e-15)
        assertTrue(Encounters.find(listOf(ob)).isEmpty())
    }

    @Test
    fun gj2097IsFourTimesFartherThanHygSays() {
        val s = overridden("GJ 2097", "", doubleArrayOf(-5.7, -1.7, 2.3))
        assertEquals(24.4653, s.distPc, 0.0005)
        assertTrue(s.distPc < 25.0)
        val a = StarMath.closestApproach(s.pos, s.vel)
        assertEquals(18.740, a.distPc, 0.02)
        assertEquals(811_630.0, a.years, 2_000.0)
        assertTrue(Encounters.find(listOf(s)).isEmpty())
    }

    @Test
    fun hd63433StillPassesWithinThreeParsecsButLater() {
        val s = overridden("HIP 38228", "HD 63433")
        assertEquals(22.3789, s.distPc, 0.0005)
        assertTrue(s.ids, s.ids.contains("Gaia DR3 875071278432954240"))
        val a = StarMath.closestApproach(s.pos, s.vel)
        assertEquals(2.2327, a.distPc, 0.003)
        assertEquals(1_348_110.0, a.years, 3_000.0)
        val enc = Encounters.find(listOf(s))
        assertEquals(1, enc.size)
        assertEquals(16.1506, enc[0].speedKmS, 0.01)
    }

    @Test
    fun gj3106IsADistantStarAndIsDropped() {
        val pos = doubleArrayOf(5.2, 2.46, 11.7)
        val x = GaiaOverrides.notNearby(hygStar(10, "GJ 3106", "", pos))
        assertNotNull(x)
        assertEquals(1067.0, x!!.distPc, 1.0)
        assertNull(GaiaOverrides.notNearby(hygStar(11, "GJ 31060", "", pos)))
        assertNull(GaiaOverrides.notNearby(hygStar(12, "Gl 710", "HIP 89825", pos)))
        val kept = GaiaOverrides.apply(listOf(hygStar(10, "GJ 3106", "", pos), hygStar(13, "Gl 1", "", pos)))
        assertEquals(listOf(13), kept.map { it.id })
    }

    @Test
    fun matchesDesignationsHipNumbersAndCompanions() {
        val pos = doubleArrayOf(6.0, 0.6, -3.5)
        assertNotNull(GaiaOverrides.match(hygStar(1, "Gl 710", "HIP 89825", pos)))
        assertNotNull(GaiaOverrides.match(hygStar(2, "HD 168442", "HIP 89825", pos)))
        assertNotNull(GaiaOverrides.match(hygStar(3, "Ross 248", "Gl 905", pos)))
        assertNotNull(GaiaOverrides.match(hygStar(4, "GJ 2005A", "", pos)))
        assertFalse(GaiaOverrides.match(hygStar(4, "GJ 2005A", "", pos))!!.companion)
        assertNull(GaiaOverrides.match(hygStar(5, "Gl 7100", "HIP 898250", pos)))
        assertNull(GaiaOverrides.match(hygStar(6, "Proxima Centauri", "HIP 70890 · Gl 551", pos)))
        assertNull(GaiaOverrides.match(hygStar(6, "Gl 358.1", "", pos)))
        assertEquals("GJ710", GaiaOverrides.normalise("Gl 710"))
        assertEquals("GJ2005B", GaiaOverrides.normalise("GJ 2005 B"))

        // A companion takes the system's motion but keeps its own place.
        val b = hygStar(8, "GJ 2005B", "", pos)
        val m = GaiaOverrides.match(b)!!
        assertTrue(m.companion)
        val ob = GaiaOverrides.override(b, m)
        for (i in 0..2) assertEquals(pos[i], ob.pos[i], 0.0)
        assertEquals(-28.98, ob.rvKmS, 1e-9)
        assertFalse(ob.ids.contains("Gaia DR3 2322561156529549440"))
        assertTrue(GaiaOverrides.isOverridden(ob))
    }

    @Test
    fun theParserAppliesTheOverrides() {
        val csv = listOf(
            "id,hip,hd,gl,proper,dist,rv,mag,absmag,spect,ci,x,y,z,vx,vy,vz,con",
            "0,,,,Sol,0.000005,0,-26.7,4.85,G2V,0.656,0.000005,0,0,0,0,0,",
            "88000,89825,168442,Gl 710,,19.3,-13.8,9.66,8.23,K7Vk,1.37,1.6677,-19.217,-0.6533,0.0000005,0.000013,0.0000009,Ser",
            "70000,70890,,Gl 551,Proxima Centauri,1.295,-22.4,11.0,15.5,M5.5Ve,1.807,-0.47,-0.36,-1.16,0.0000001,0.000002,0.00002,Cen",
            "118083,,,GJ 3106,,13.0378,-7.0,10.07,9.494,B5,0.47,5.202182,2.457266,11.699318,-0.000003,-0.00000194,-0.00000624,Cas",
        ).joinToString("\n")
        val stars = StarCsv.parse(csv, 25.0).associateBy { it.id }
        val gl710 = stars.getValue(88000)
        assertEquals(-14.42, gl710.rvKmS, 1e-9)
        assertEquals(19.085, gl710.distPc, 0.001)
        assertEquals("Gl 710", gl710.name)
        assertEquals("HIP 89825 · HD 168442 · Gaia DR3 4270814637616488064 · motion from Gaia DR3", gl710.ids)
        val proxima = stars.getValue(70000)
        assertEquals(-22.4, proxima.rvKmS, 1e-12)
        assertFalse(GaiaOverrides.isOverridden(proxima))
        assertEquals(1.295, proxima.distPc, 1e-12)
        assertFalse("GJ 3106 should be dropped", stars.containsKey(118083))
        assertEquals(3, stars.size)
    }

    /**
     * On the real catalogue (present when ci/build-headless.sh bundled it): which rows took an override or were
     * dropped, and the encounter list as the app now shows it. Writes build/starhold-gaia-report.txt and prints it.
     */
    @Test
    fun reportOnTheBundledCatalogue() {
        val f = File("src/main/assets/hyg_25pc.csv")
        assumeTrue("bundled catalogue not present; skipped", f.exists())
        val text = f.readText()
        val stars = StarCsv.parse(text, 25.0)
        val sb = StringBuilder()
        fun line(s: String) { sb.append(s).append('\n') }
        line("Gaia DR3 overrides applied (${GaiaOverrides.TABLE.size} systems in the table):")
        val hit = stars.filter { GaiaOverrides.isOverridden(it) }
        for (s in hit) {
            val a = StarMath.closestApproach(s.pos, s.vel)
            line(
                String.format(
                    Locale.US, "  %-22s HYG id %6d  %6.3f pc  rv %7.2f km/s  closest %.4f pc (%,.0f au) at %+,.0f yr  [%s]",
                    s.name, s.id, s.distPc, s.rvKmS, a.distPc, a.distPc * StarMath.AU_PER_PC, a.years, s.ids,
                )
            )
        }
        for (t in GaiaOverrides.TABLE) {
            if (hit.none { GaiaOverrides.match(it)?.astrometry == t }) line("  not found in the catalogue: ${t.designation} (${t.commonName})")
        }
        val raw = text.lineSequence().count { it.isNotBlank() } - 1
        line("rows dropped as not nearby: ${GaiaOverrides.NOT_NEARBY.joinToString { "${it.designation} (${it.why})" }}")
        line("catalogue rows read: $raw, stars kept: ${stars.size}")
        line("")
        val enc = Encounters.find(stars.filter { !it.isSun })
        line("encounter list as the app shows it (within 3 pc, +-2 Myr, nearest first):")
        enc.forEachIndexed { i, e ->
            line(
                String.format(
                    Locale.US, "  %2d. %-22s %.4f pc (%,.0f au) at %+,.0f yr, %.1f km/s%s",
                    i + 1, e.star.name, e.distPc, e.distPc * StarMath.AU_PER_PC, e.years, e.speedKmS,
                    if (GaiaOverrides.isOverridden(e.star)) "  (Gaia DR3)" else "",
                )
            )
        }
        val all = Encounters.find(stars.filter { !it.isSun }, limit = 1000)
        line("")
        line("all ${all.size} passes within 3 pc (+-2 Myr):")
        all.forEach { e ->
            line(String.format(Locale.US, "  %-22s %.3f pc at %+,.0f yr%s", e.star.name, e.distPc, e.years, if (GaiaOverrides.isOverridden(e.star)) "  (Gaia DR3)" else ""))
        }
        File("build").mkdirs()
        File("build/starhold-gaia-report.txt").writeText(sb.toString())
        println(sb)

        assertTrue("no Gliese 710 override applied", hit.any { GaiaOverrides.match(it)?.astrometry?.designation == "Gl 710" })
        val first = enc.first()
        assertTrue("closest encounter is ${first.star.name} at ${first.distPc} pc", first.distPc < 0.07 && first.years in 1.2e6..1.4e6)
        val gone = setOf("GJ 2005", "Gl 358", "Gl 620.1", "GJ 2097")
        assertTrue(all.none { GaiaOverrides.match(it.star)?.astrometry?.designation in gone })
        assertTrue(stars.none { GaiaOverrides.notNearby(it) != null })
    }
}
