// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.Star
import org.junit.Assert.assertEquals
import org.junit.Test

class EncountersTest {
    private fun star(id: Int, pos: DoubleArray, vel: DoubleArray, rv: Boolean) = Star(
        id = id, name = "S$id", spect = "M", distPc = StarMath.norm(pos), mag = 10.0,
        absMag = 12.0, bv = 1.5, pos = pos, vel = vel, rvKnown = rv, rvKmS = if (rv) 10.0 else 0.0,
        constellation = "", ids = "",
    )

    private val sun = star(0, doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0), false)
    private val a = star(1, doubleArrayOf(2.0, 1.0, 0.0), doubleArrayOf(-1e-5, 0.0, 0.0), true) // 1 pc at +200 kyr
    private val tooLate = star(2, doubleArrayOf(0.0, 3.0, 0.0), doubleArrayOf(0.0, -1e-6, 0.0), true) // 0 pc at +3 Myr
    private val noRv = star(3, doubleArrayOf(0.0, 0.0, 0.8), doubleArrayOf(1e-6, 0.0, 0.0), false)
    private val tooFast = star(4, doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(-1e-3, 0.0, 0.0), true) // ~978 km/s
    private val e = star(5, doubleArrayOf(0.0, 0.0, 1.5), doubleArrayOf(1e-6, 0.0, 0.0), true) // 1.5 pc now
    private val all = listOf(sun, a, tooLate, noRv, tooFast, e)

    @Test
    fun findsEncountersNearestFirst() {
        val list = Encounters.find(all)
        assertEquals(listOf(1, 5), list.map { it.star.id })
        assertEquals(200_000.0, list[0].years, 1e-6)
        assertEquals(1.0, list[0].distPc, 1e-9)
        assertEquals(9.78, list[0].speedKmS, 0.01)
        assertEquals(0.0, list[1].years, 1e-9)
    }

    @Test
    fun respectsLimits() {
        assertEquals(listOf(1), Encounters.find(all, maxDistPc = 1.2).map { it.star.id })
        assertEquals(listOf(5), Encounters.find(all, maxYears = 100_000.0).map { it.star.id })
        assertEquals(1, Encounters.find(all, limit = 1).size)
    }

    @Test
    fun nearestStarDependsOnTime() {
        // Now every star counts, including the one without a radial velocity.
        assertEquals(3, Encounters.nearestAt(all, 0.0)!!.star.id)
        // In 200,000 years star 1 is at 1 pc, nearer than star 5 (1.52 pc); star 3 no longer counts.
        val n = Encounters.nearestAt(all, 200_000.0)!!
        assertEquals(1, n.star.id)
        assertEquals(1.0, n.distPc, 1e-9)
    }

    @Test
    fun distanceCurve() {
        val d = Encounters.distanceCurve(a, doubleArrayOf(0.0, 200_000.0, 400_000.0))
        assertEquals(kotlin.math.sqrt(5.0), d[0], 1e-12)
        assertEquals(1.0, d[1], 1e-12)
        assertEquals(kotlin.math.sqrt(5.0), d[2], 1e-12)
    }
}
