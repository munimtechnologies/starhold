// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarCatalog
import com.munimtech.starhold.tour.TourPlayer
import com.munimtech.starhold.tour.TourScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TourTest {
    private fun star(
        id: Int,
        name: String,
        pos: DoubleArray,
        vel: DoubleArray = doubleArrayOf(0.0, 0.0, 0.0),
        rv: Boolean = true,
        spect: String = "M3V",
        mag: Double = 10.0,
        absMag: Double = 12.0,
    ) = Star(
        id = id, name = name, spect = spect, distPc = StarMath.norm(pos), mag = mag, absMag = absMag, bv = 1.4,
        pos = pos, vel = vel, rvKnown = rv, rvKmS = if (rv) 10.0 else 0.0, constellation = "", ids = "",
    )

    // A: nearest now (1.3 pc), drifting sideways, so it is closest today. B: 2.02 pc now, approaching on a path
    // that misses the Sun by 0.3 pc at +100 kyr, so it overtakes A near +36,650 yr. C: bright A star, at rest.
    // D: passes 0.05 pc from the Sun at +1 Myr. Plus a dozen dim red dwarfs between 3 and 9 pc with no RV.
    private val a = star(1, "Alpha", doubleArrayOf(1.3, 0.0, 0.0), vel = doubleArrayOf(0.0, 0.0, 2e-6))
    private val b = star(2, "Beta", doubleArrayOf(0.3, 2.0, 0.0), vel = doubleArrayOf(0.0, -2e-5, 0.0))
    private val c = star(3, "Gamma", doubleArrayOf(0.0, 0.0, -2.6), spect = "A1V", mag = -1.4, absMag = 1.4)
    private val d = star(4, "Delta", doubleArrayOf(19.0, 0.05, 0.0), vel = doubleArrayOf(-1.9e-5, 0.0, 0.0), spect = "K7V")
    private val dwarfs = (0 until 12).map { i -> star(10 + i, "Dwarf $i", doubleArrayOf(3.0 + 0.5 * i, 0.0, 1.0), rv = false, mag = 11.0) }
    private val sun = star(0, "the Sun", doubleArrayOf(0.0, 0.0, 0.0), rv = false, spect = "G2V", mag = -26.7, absMag = 4.83)
    private val catalog = StarCatalog(listOf(sun, a, b, c, d) + dwarfs, 25.0, "test")

    @Test
    fun scriptCoversEveryStopInOrder() {
        val steps = TourScript.build(catalog)
        assertEquals(
            listOf("welcome", "nearest", "red-dwarfs", "brightest", "handover", "encounter", "view-from", "yours"),
            steps.map { it.id },
        )
        val total = TourScript.totalSeconds(steps)
        assertTrue("tour lasts $total s", total in 70.0..115.0)
        steps.forEach {
            assertTrue("${it.id} has a title", it.title.isNotBlank())
            assertTrue("${it.id} caption too long (${it.body.length})", it.body.length in 40..320)
        }
    }

    @Test
    fun stopsUseTheRightStars() {
        val byId = TourScript.build(catalog).associateBy { it.id }
        assertEquals(a, byId.getValue("nearest").select)
        // The brightest in the sky is the bright A star, not the Sun (the Sun is never one of the "others").
        assertEquals(c, byId.getValue("brightest").select)
        assertEquals(d, byId.getValue("encounter").select)
        assertTrue(byId.getValue("encounter").body.contains("Oort cloud"))
        assertEquals(1_000_000.0, byId.getValue("encounter").years!!, 1.0)
        assertEquals(b, byId.getValue("handover").select)
        assertTrue(byId.getValue("welcome").clearSelection)
        assertEquals(0.0, byId.getValue("yours").years!!, 0.0)
    }

    @Test
    fun viewFromStandsAtTheNearestNakedEyeStarAndOnlyThere() {
        val steps = TourScript.build(catalog)
        val v = steps.first { it.id == "view-from" }
        // Gamma (mag -1.4, 2.6 pc) is the only naked-eye star. From it the Sun is 2.6 pc away:
        // 4.83 + 5 log10(0.26) = 1.905, brighter than every other star there (all are dim red or orange dwarfs).
        assertEquals(c, v.viewFrom)
        assertTrue(v.body, v.body.contains("magnitude 1.9,"))
        assertTrue(v.body, v.body.contains("none looks brighter than the Sun"))
        assertEquals("The Sun from Gamma", v.title)
        assertEquals(10.0, v.rangePc!!, 0.0)
        // The field turns to face the Sun, which sits at +2.6 pc on Z as seen from Gamma.
        assertEquals(2.6, v.face!![2], 1e-12)
        assertTrue(v.clearSelection)
        // Every other stop is seen from the Sun.
        steps.filter { it.id != "view-from" }.forEach { assertNull(it.id, it.viewFrom) }
    }

    @Test
    fun redDwarfCountComesFromTheCatalogue() {
        val body = TourScript.build(catalog).first { it.id == "red-dwarfs" }.body
        // Within 10 pc: a, b, c (A star), 12 dwarfs = 15 typed stars, 14 of them M; 14 fainter than mag 6.
        assertTrue(body, body.contains("14 of the 15 stars"))
        assertTrue(body, body.contains("14 of these 15 stars"))
    }

    @Test
    fun handoverFindsTheFirstChangeOfNearestStar() {
        val h = TourScript.handover(catalog.others)
        assertNotNull(h)
        h!!
        assertEquals(a, h.previous)
        assertEquals(b, h.next)
        // Beta at sqrt(0.09 + (2 - 2e-5 t)^2) drops below Alpha at sqrt(1.69 + (2e-6 t)^2) at t = 36,649 yr;
        // the 500-year search first sees it at 37,000 yr, when Beta is 1.295 pc away.
        assertEquals(37_000.0, h.years, 1e-9)
        assertEquals(1.2952, h.distPc, 1e-3)
    }

    @Test
    fun noHandoverWhenNothingMoves() {
        val still = listOf(star(1, "A", doubleArrayOf(1.0, 0.0, 0.0)), star(2, "B", doubleArrayOf(2.0, 0.0, 0.0)))
        assertNull(TourScript.handover(still))
        val ids = TourScript.build(StarCatalog(still, 25.0, "t"), emptyList()).map { it.id }
        assertFalse(ids.contains("handover"))
        assertFalse(ids.contains("encounter"))
        assertFalse(ids.contains("red-dwarfs"))
        // Neither star is visible to the naked eye, so there is nowhere to stand.
        assertFalse(ids.contains("view-from"))
    }

    @Test
    fun emptyCatalogueGivesNoTour() {
        assertTrue(TourScript.build(StarCatalog.EMPTY, emptyList()).isEmpty())
        val p = TourPlayer(emptyList())
        assertNull(p.start())
        assertFalse(p.running)
    }

    @Test
    fun playerAdvancesOnTheClockAndEnds() {
        val steps = TourScript.build(catalog)
        val p = TourPlayer(steps)
        assertEquals("welcome", p.start()!!.id)
        assertNull(p.tick(5.0))
        assertEquals(5.0 / steps[0].seconds, p.progress(), 1e-9)
        assertEquals("nearest", p.tick(steps[0].seconds)!!.id)
        assertEquals("red-dwarfs", p.next()!!.id)
        assertEquals("nearest", p.previous()!!.id)
        var guard = 0
        while (p.running && guard++ < 1000) p.tick(1.0)
        assertFalse(p.running)
        assertNull(p.current)
        assertNull(p.next())
    }

    @Test
    fun luminosityWords() {
        assertEquals("25 times", TourScript.lumWords(25.4))
        assertEquals("2.5 times", TourScript.lumWords(2.5))
        assertEquals("only 45%", TourScript.lumWords(0.45))
        assertEquals("1/200", TourScript.lumWords(0.005))
    }
}
