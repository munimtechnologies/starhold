// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.StarCatalog
import com.munimtech.starhold.data.StarCsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarCsvTest {
    /** HYG v3/v4 column order. */
    private val cols = listOf(
        "id", "hip", "hd", "hr", "gl", "bf", "proper", "ra", "dec", "dist", "pmra", "pmdec", "rv", "mag", "absmag",
        "spect", "ci", "x", "y", "z", "vx", "vy", "vz", "rarad", "decrad", "pmrarad", "pmdecrad", "bayer", "flam",
        "con", "comp", "comp_primary", "base", "lum", "var", "var_min", "var_max",
    )

    private fun row(vararg kv: Pair<String, String>): String {
        val m = kv.toMap()
        return cols.joinToString(",") { c -> m[c]?.let { v -> if (v.contains(',')) "\"$v\"" else v } ?: "" }
    }

    private val header = cols.joinToString(",") { "\"$it\"" }

    private val sample = listOf(
        header,
        row("id" to "0", "proper" to "Sol", "dist" to "0.000005", "mag" to "-26.7", "absmag" to "4.85",
            "spect" to "G2V", "ci" to "0.656", "x" to "0.000005", "y" to "0", "z" to "0"),
        // A nearby star with a radial velocity, at the north celestial pole (equatorial +Z), 5 pc away.
        row("id" to "10", "hip" to "70890", "gl" to "Gl 551", "proper" to "Test Proxima", "dist" to "5.0",
            "rv" to "-22.4", "mag" to "11.0", "absmag" to "15.5", "spect" to "M5.5Ve", "ci" to "1.807",
            "x" to "0", "y" to "0", "z" to "5.0", "vx" to "0.00001", "vy" to "0", "vz" to "-0.00002", "con" to "Cen"),
        // No proper name, no radial velocity: named from its Bayer letter.
        row("id" to "11", "hip" to "16537", "dist" to "3.2", "rv" to "0", "absmag" to "6.19", "spect" to "K2V",
            "ci" to "0.881", "x" to "3.2", "y" to "0", "z" to "0", "bayer" to "Eps", "con" to "Eri"),
        // Only a Gliese number, with a comma in a quoted field elsewhere.
        row("id" to "12", "gl" to "GJ 1061", "dist" to "3.67", "absmag" to "15.3", "spect" to "M5.5V",
            "x" to "0", "y" to "3.67", "z" to "0", "base" to "a, b"),
        // Dubious parallax (HYG's 100000 pc placeholder): dropped.
        row("id" to "13", "hip" to "1", "dist" to "100000", "x" to "100000", "y" to "0", "z" to "0"),
        // Beyond 25 pc: dropped.
        row("id" to "14", "hip" to "2", "dist" to "30.0", "x" to "30.0", "y" to "0", "z" to "0"),
        // Unreadable distance: dropped.
        row("id" to "15", "hip" to "3", "dist" to "", "x" to "1", "y" to "0", "z" to "0"),
    ).joinToString("\n")

    @Test
    fun splitsQuotedFields() {
        assertEquals(listOf("1", "a, b", "say \"hi\"", ""), StarCsv.splitCsv("1,\"a, b\",\"say \"\"hi\"\"\","))
        assertEquals(listOf("x", "y"), StarCsv.splitCsv("x,y\r"))
    }

    @Test
    fun parsesAndFilters() {
        val stars = StarCsv.parse(sample, 25.0)
        assertEquals(listOf(0, 10, 11, 12), stars.map { it.id })
        val cat = StarCatalog(stars, 25.0, "test")
        assertNotNull(cat.sun)
        assertEquals(3, cat.others.size)
        assertEquals(1, cat.withMotion)
    }

    @Test
    fun namesAndIds() {
        val stars = StarCsv.parse(sample, 25.0).associateBy { it.id }
        assertEquals("the Sun", stars[0]!!.name)
        assertEquals("Test Proxima", stars[10]!!.name)
        assertEquals("HIP 70890 · Gl 551", stars[10]!!.ids)
        assertEquals("ε Eri", stars[11]!!.name)
        assertEquals("GJ 1061", stars[12]!!.name)
        assertEquals("α1", StarCsv.greek("Alp-1"))
        assertEquals("Foo", StarCsv.greek("Foo"))
        assertEquals("HYG 99", StarCsv.displayName(99, "", "", "", "", "", null, null))
        assertEquals("61 Cyg", StarCsv.displayName(5, "", "", "61", "Cyg", "Gl 820", "104214", null))
    }

    @Test
    fun convertsToTheGalacticSceneFrame() {
        val s = StarCsv.parse(sample, 25.0).first { it.id == 10 }
        assertEquals(5.0, StarMath.norm(s.pos), 1e-9)
        val expected = StarMath.equatorialToScene(doubleArrayOf(0.0, 0.0, 5.0))
        for (i in 0..2) assertEquals(expected[i], s.pos[i], 1e-12)
        assertTrue(s.rvKnown)
        assertEquals(-22.4, s.rvKmS, 1e-12)
        val v = StarMath.equatorialToScene(doubleArrayOf(0.00001, 0.0, -0.00002))
        for (i in 0..2) assertEquals(v[i], s.vel[i], 1e-15)
        val eps = StarCsv.parse(sample, 25.0).first { it.id == 11 }
        assertFalse(eps.rvKnown)
    }

    @Test
    fun catalogueLookup() {
        val cat = StarCatalog(StarCsv.parse(sample, 25.0), 25.0, "test")
        assertEquals(10, cat.byName("test proxima")!!.id)
        assertEquals(10, cat.byName("70890")!!.id)
        assertEquals(12, cat.byName("GJ 1061")!!.id)
    }

    @Test
    fun badInputGivesNothing() {
        assertTrue(StarCsv.parse("").isEmpty())
        assertTrue(StarCsv.parse("a,b,c\n1,2,3").isEmpty())
    }
}
