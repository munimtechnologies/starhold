// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.GaiaOverrides
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarCsv
import com.munimtech.starhold.data.WhiteDwarfs
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * White dwarfs' radial velocities. Hand-checked numbers from the HYG v4 rows used below:
 *   GJ 3121 (DAs): position (9.330583, 4.963735, 11.33433) pc, |p| = 15.4967 pc; velocity (3.335e-5, 1.784e-5,
 *     5.423e-5) pc/yr, |v| = 6.6116e-5 pc/yr = 64.65 km/s. v . p / |p| = 1.014389e-3 / 15.49728 = 6.54558e-5 pc/yr
 *     = 64.00 km/s, HYG's rv: all of its line velocity, gravitational redshift included. Across the sky:
 *     |v|^2 - v_r^2 = 4.371381e-9 - 4.284462e-9 = 8.692e-11 -> 9.323e-6 pc/yr = 9.12 km/s. On HYG's straight line it
 *     passed 15.497 * 9.12 / 64.65 = 2.19 pc from the Sun 232,000 years ago.
 *   Sirius B (Gl 244B, DA2): HYG has no rv (0); Sirius A (Gl 244A) has -9.4 km/s, which B now shares.
 */
class WhiteDwarfsTest {
    private fun star(
        id: Int, name: String, spect: String, pos: DoubleArray, vel: DoubleArray, rv: Double, ids: String = "",
    ) = Star(
        id = id, name = name, spect = spect, distPc = StarMath.norm(pos), mag = 12.0, absMag = 12.0, bv = 0.2,
        pos = pos, vel = vel, rvKnown = rv != 0.0, rvKmS = rv, constellation = "", ids = ids,
    )

    private val gj3121Pos = doubleArrayOf(9.330583, 4.963735, 11.33433)
    private val gj3121Vel = doubleArrayOf(0.00003335, 0.00001784, 0.00005423)

    @Test
    fun aLoneWhiteDwarfKeepsOnlyItsMotionAcrossTheSky() {
        assertEquals(64.0, WhiteDwarfs.radialKmS(gj3121Pos, gj3121Vel), 0.05)
        val wd = star(8692, "GJ 3121", "DAs", gj3121Pos, gj3121Vel, rv = 64.0, ids = "HIP 8709")
        val out = WhiteDwarfs.apply(listOf(wd)).single()
        assertFalse(out.rvKnown)
        assertEquals(0.0, out.rvKmS, 0.0)
        assertEquals(0.0, WhiteDwarfs.radialKmS(out.pos, out.vel), 1e-9)
        assertEquals(9.12, StarMath.speedKmS(out.vel), 0.05)
        for (i in 0..2) assertEquals(gj3121Pos[i], out.pos[i], 0.0)
        assertFalse(WhiteDwarfs.tookCompanionRv(out))
        // With HYG's line velocity it passed about 2.2 pc from the Sun; now it is not in the list at all.
        val old = Encounters.find(listOf(wd)).single()
        assertEquals(2.19, old.distPc, 0.02)
        assertEquals(-232_000.0, old.years, 2_000.0)
        assertTrue(Encounters.find(listOf(out)).isEmpty())
    }

    @Test
    fun aWhiteDwarfInABinaryTakesItsCompanionsRadialVelocity() {
        val keidPos = doubleArrayOf(2.179524, 4.432894, -0.66374)
        val keid = star(19799, "Keid", "K1V", keidPos, doubleArrayOf(0.00002462, -0.00007258, -0.00007609), rv = -42.7,
            ids = "HIP 19849 · Gl 166A · HD 26965")
        val bPos = doubleArrayOf(2.203473, 4.486451, -0.67203)
        val bVel = doubleArrayOf(0.00003361, -0.00005259, -0.00008045)
        val b = star(118281, "Gl 166B", "DA4", bPos, bVel, rv = -21.0, ids = "HD 26976")
        val c = star(118282, "Gl 166C", "dM4.5e", doubleArrayOf(2.202917, 4.485319, -0.671861),
            doubleArrayOf(0.00002249, -0.00007525, -0.00007708), rv = -45.9)
        assertSame(keid, WhiteDwarfs.companion(b, listOf(c, b, keid)))

        val out = WhiteDwarfs.apply(listOf(keid, b, c))
        assertSame(keid, out[0])
        assertSame(c, out[2])
        val ob = out[1]
        assertTrue(ob.rvKnown)
        assertEquals(-42.7, ob.rvKmS, 0.0)
        assertEquals(-42.7, WhiteDwarfs.radialKmS(ob.pos, ob.vel), 1e-6)
        val before = WhiteDwarfs.tangential(bPos, bVel)
        val after = WhiteDwarfs.tangential(ob.pos, ob.vel)
        for (i in 0..2) assertEquals(before[i], after[i], 1e-15)
        assertEquals("HD 26976 · ${WhiteDwarfs.COMPANION_NOTE}", ob.ids)
        assertTrue(WhiteDwarfs.tookCompanionRv(ob))
    }

    @Test
    fun noUsableCompanionMeansUnknown() {
        val p = doubleArrayOf(-7.83, 15.0, 2.14)
        val v = doubleArrayOf(-0.0000238, 0.0000082, -0.000144)
        // Both components are white dwarfs (GJ 1102 A and B).
        val a = star(118500, "GJ 1102A", "DC9", p, v, rv = 30.0)
        val b = star(118501, "GJ 1102B", "DC9", p, v, rv = 30.0)
        val both = WhiteDwarfs.apply(listOf(a, b))
        assertTrue(both.none { it.rvKnown })
        // The companion is an ordinary star but has no radial velocity either (GJ 1060 A and B).
        val wd = star(118226, "GJ 1060A", "DA5", p, v, rv = 25.0)
        val m = star(118227, "GJ 1060B", "sdM3", p, v, rv = 0.0)
        assertNull(WhiteDwarfs.companion(wd, listOf(wd, m)))
        assertFalse(WhiteDwarfs.apply(listOf(wd, m))[0].rvKnown)
    }

    @Test
    fun onlyWhiteDwarfsChange() {
        val sun = star(0, "the Sun", "G2V", doubleArrayOf(0.000005, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0), rv = 0.0)
        val m = star(1, "Gl 1", "M1.5V", gj3121Pos, gj3121Vel, rv = 64.0)
        val sd = star(2, "GJ 1060B", "sdM3", gj3121Pos, gj3121Vel, rv = 64.0)
        val list = listOf(sun, m, sd)
        assertSame(list, WhiteDwarfs.apply(list))
        assertFalse(WhiteDwarfs.isWhiteDwarf(sd))
        assertTrue(WhiteDwarfs.isWhiteDwarf(star(3, "Van Maanen's Star", "DG", gj3121Pos, gj3121Vel, rv = 54.0)))
        assertTrue(WhiteDwarfs.isWhiteDwarf(star(4, "GJ 2092", "DA/F", gj3121Pos, gj3121Vel, rv = 55.0)))
    }

    @Test
    fun systemKeys() {
        assertEquals("GJ166", WhiteDwarfs.systemKey("Gl 166B"))
        assertEquals("GJ620.1", WhiteDwarfs.systemKey("Gl 620.1B"))
        assertEquals("GJ2005", WhiteDwarfs.systemKey("GJ 2005 B"))
        assertNull(WhiteDwarfs.systemKey("GJ 3121"))
        assertNull(WhiteDwarfs.systemKey("HIP 8709"))
        assertNull(WhiteDwarfs.systemKey("Gl 1"))
    }

    @Test
    fun theParserAppliesItBeforeTheGaiaTable() {
        val csv = listOf(
            "id,hip,hd,gl,proper,dist,rv,mag,absmag,spect,ci,x,y,z,vx,vy,vz,con",
            "0,,,,Sol,0.000005,0,-26.7,4.85,G2V,0.656,0.000005,0,0,0,0,0,",
            "8692,8709,,GJ 3121,,15.4967,64.0,12.44,11.489,DAs,0.17,9.330583,4.963735,11.33433,0.00003335,0.00001784,0.00005423,And",
            "32263,32349,48915,Gl 244A,Sirius,2.6371,-9.4,-1.44,1.454,A0m...,0.009,-0.494323,2.476731,-0.758485,0.00000953,-0.00001207,-0.00001221,CMa",
            "118441,,,Gl 244B,,2.6371,0.0,8.44,11.334,DA2,-0.03,-0.494379,2.476814,-0.75847,0.00000768,-0.00000297,-0.00001473,CMa",
            "80058,80300,,Gl 620.1B,,13.1579,52.0,11.01,10.414,DA,-0.165,-4.163462,-9.303609,-8.321719,-0.00001243,-0.00003957,-0.00003363,Sco",
            "80095,80337,147513,Gl 620.1A,,12.7779,17.0,5.37,4.838,G3/G5V,0.625,-4.027174,-9.047466,-8.07489,-0.00000142,-0.00001426,-0.00001082,Sco",
        ).joinToString("\n")
        val stars = StarCsv.parse(csv, 25.0).associateBy { it.id }
        assertFalse(stars.getValue(8692).rvKnown)
        val siriusB = stars.getValue(118441)
        assertTrue(siriusB.rvKnown)
        assertEquals(-9.4, siriusB.rvKmS, 0.0)
        assertEquals(-9.4, WhiteDwarfs.radialKmS(siriusB.pos, siriusB.vel), 1e-6)
        assertEquals(-9.4, stars.getValue(32263).rvKmS, 0.0)
        // Gl 620.1B first takes A's catalogue rv (+17.0), then the Gaia table sets the system's +12.85.
        val b620 = stars.getValue(80058)
        assertEquals(12.85, b620.rvKmS, 1e-9)
        assertTrue(GaiaOverrides.isOverridden(b620))
        assertTrue(Encounters.find(stars.values.filter { !it.isSun }).none { it.star.id == 8692 })
    }

    /**
     * On the real catalogue (present when ci/build-headless.sh bundled it): every white dwarf, what it got, and
     * the encounter list as the app now shows it. Writes build/starhold-whitedwarf-report.txt and prints it.
     */
    @Test
    fun reportOnTheBundledCatalogue() {
        val f = File("src/main/assets/hyg_25pc.csv")
        assumeTrue("bundled catalogue not present; skipped", f.exists())
        val text = f.readText()
        val raw = StarCsv.parse(text.replace("\r", ""), 25.0)
        val wds = raw.filter { WhiteDwarfs.isWhiteDwarf(it) }
        val sb = StringBuilder()
        fun line(s: String) { sb.append(s).append('\n') }
        val withCompanion = wds.filter { it.rvKnown }
        line("white dwarfs within 25 pc: ${wds.size}; radial velocity from a companion: ${withCompanion.size}; unknown: ${wds.size - withCompanion.size}")
        for (s in withCompanion.sortedBy { it.distPc }) {
            line(String.format(Locale.US, "  %-16s %-8s %6.2f pc  rv %7.2f km/s  [%s]", s.name, s.spect, s.distPc, s.rvKmS, s.ids))
        }
        val all = Encounters.find(raw.filter { !it.isSun }, limit = 1000)
        line("")
        line("all ${all.size} passes within 3 pc (+-2 Myr), white dwarfs marked:")
        all.forEach { e ->
            line(
                String.format(
                    Locale.US, "  %-22s %.3f pc at %+,.0f yr%s%s", e.star.name, e.distPc, e.years,
                    if (WhiteDwarfs.isWhiteDwarf(e.star)) "  (white dwarf)" else "",
                    if (GaiaOverrides.isOverridden(e.star)) "  (Gaia DR3)" else "",
                )
            )
        }
        File("build").mkdirs()
        File("build/starhold-whitedwarf-report.txt").writeText(sb.toString())
        println(sb)

        assertTrue("only ${wds.size} white dwarfs", wds.size > 100)
        assertTrue(all.none { it.star.name == "GJ 3121" || it.star.name == "GJ 2092" })
        assertTrue(all.filter { WhiteDwarfs.isWhiteDwarf(it.star) }.all { WhiteDwarfs.tookCompanionRv(it.star) })
        val siriusB = raw.first { it.name == "Gl 244B" }
        assertTrue(siriusB.rvKnown)
        assertEquals(-9.4, siriusB.rvKmS, 0.0)
    }
}
