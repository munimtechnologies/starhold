// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.data.StarCatalog
import com.munimtech.starhold.data.StarCsv
import com.munimtech.starhold.tour.TourScript
import java.io.File
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs only when the build has bundled the real catalogue (ci/build-headless.sh does). Checks it parsed sanely
 * and writes build/starhold-data-report.txt: counts, the nearest stars, the encounter list the app will show,
 * the nearest star to the Sun every 10,000 years from 100,000 years ago to 100,000 years ahead, the Sun as
 * seen from the nearest stars you can stand at, and the guided tour exactly as the app will narrate it (it
 * doubles as the demo video script).
 */
class CatalogReportTest {
    @Test
    fun reportOnTheBundledCatalogue() {
        val f = File("src/main/assets/hyg_25pc.csv")
        assumeTrue("bundled catalogue not present; skipped", f.exists())
        val cat = StarCatalog(StarCsv.parse(f.readText(), 25.0), 25.0, "HYG")
        val sb = StringBuilder()
        fun line(s: String) { sb.append(s).append('\n') }
        line("stars within 25 pc (excluding the Sun): ${cat.others.size}")
        line("with a radial velocity: ${cat.withMotion}")
        line("Sun row present: ${cat.sun != null}")
        line("")
        line("nearest 15 stars now:")
        cat.others.sortedBy { it.distPc }.take(15).forEach {
            line(String.format(Locale.US, "  %-28s %8.3f pc  rv %s  %s", it.name, it.distPc, if (it.rvKnown) "yes" else "no ", it.spect))
        }
        line("")
        line("closest straight-line approaches within +-2 Myr, < 3 pc (as shown in the app):")
        val enc = Encounters.find(cat.others, limit = 25)
        enc.forEach {
            line(String.format(Locale.US, "  %-28s %8.3f pc  %+12.0f yr  %6.1f km/s  now %6.2f pc  rv %+.1f", it.star.name, it.distPc, it.years, it.speedKmS, it.star.distPc, it.star.rvKmS))
        }
        line("")
        line("nearest star to the Sun over time (stars with full 3D motion):")
        var t = -100_000.0
        while (t <= 100_000.0) {
            val n = Encounters.nearestAt(cat.others, t)
            line(String.format(Locale.US, "  %+9.0f yr  %-28s %6.3f pc", t, n?.star?.name ?: "-", n?.distPc ?: Double.NaN))
            t += 10_000.0
        }
        line("")
        line("speed distribution (km/s) of stars with rv: " +
            cat.others.filter { it.rvKnown }.map { StarMath.speedKmS(it.vel) }.sorted().let { s ->
                if (s.isEmpty()) "-" else String.format(Locale.US, "min %.1f, median %.1f, max %.1f", s.first(), s[s.size / 2], s.last())
            })
        line("")

        // "Stand at another star": the Sun seen from the 10 nearest stars the app lets you stand at.
        val standable = cat.others.filter { Viewpoint.canStandAt(it, cat.rangePc) }
        line("stars you can stand at: ${standable.size} (full 3D motion, catalogue complete >= ${Viewpoint.MIN_COVERED_PC} pc around)")
        line("tour viewpoint (nearest naked-eye star): ${Viewpoint.tourViewpoint(cat.others, cat.rangePc)?.name ?: "-"}")
        line("the Sun seen from the 10 nearest of them (sky = stars with known abs. mag. within the covered radius):")
        standable.sortedBy { it.distPc }.take(10).forEach { o ->
            val within = Viewpoint.coveredRangePc(o, cat.rangePc)
            val sky = Viewpoint.skyFrom(o, cat.others, within)
            val sun = Viewpoint.sunFrom(o)
            val rank = Viewpoint.sunRank(sky)
            line(String.format(
                Locale.US, "  from %-24s %6.3f pc: Sun mag %5.2f at RA %s Dec %s; rank %d of %d within %.1f pc",
                o.name, o.distPc, sun.apparentMag, Viewpoint.formatRa(sun.raDeg), Viewpoint.formatDec(sun.decDeg),
                rank, sky.size, within,
            ))
            line("      brightest: " + sky.take(5).joinToString("; ") {
                String.format(Locale.US, "%s %.2f (%.2f pc)", it.name, it.apparentMag, it.distPc)
            })
            val comp = Viewpoint.companions(o, cat.others)
            if (comp.isNotEmpty()) {
                line("      same-system companions (not ranked): " + comp.joinToString("; ") {
                    String.format(Locale.US, "%s at %.4f pc in the catalogue", it.name, StarMath.norm(Viewpoint.relativePosition(it, o, 0.0)))
                })
            }
        }
        line("")

        val tour = TourScript.build(cat, Encounters.find(cat.others))
        line(String.format(Locale.US, "guided tour (%d stops, %.0f s):", tour.size, TourScript.totalSeconds(tour)))
        tour.forEachIndexed { i, s ->
            line(String.format(Locale.US, "  %d. [%s, %.0f s] %s", i + 1, s.id, s.seconds, s.title))
            line("     " + s.body)
            val what = listOfNotNull(
                s.viewFrom?.let { "stand at ${it.name}" },
                s.select?.let { "select ${it.name}" },
                if (s.clearSelection) "clear selection" else null,
                s.rangePc?.let { String.format(Locale.US, "range %.1f pc", it) },
                s.years?.let { "time ${StarMath.formatYears(it)}" },
                if (s.showPath) "show path" else null,
                s.spin?.let { if (it) "spin" else "no spin" },
            )
            line("     -> " + what.joinToString(", "))
        }
        File("build").mkdirs()
        File("build/starhold-data-report.txt").writeText(sb.toString())

        assertTrue("too few stars parsed: ${cat.others.size}", cat.others.size > 300)
        val nearest = cat.others.minByOrNull { it.distPc }!!
        assertTrue("nearest star is ${nearest.name} at ${nearest.distPc} pc", nearest.distPc < 1.5)
        assertTrue("tour has only ${tour.size} stops", tour.size >= 5)
    }
}
