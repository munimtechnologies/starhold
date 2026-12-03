// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.audio.StarCues
import com.munimtech.starhold.audio.Tones
import com.munimtech.starhold.data.StarCatalog
import com.munimtech.starhold.data.StarCsv
import com.munimtech.starhold.scene.RenderPlan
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
 * seen from the nearest stars you can stand at, the guided tour exactly as the app will narrate it (it
 * doubles as the demo video script), what drawing the field costs per frame in each render mode, and the
 * sound cues the time machine will play.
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
        line("")

        // Drawing cost per frame for each range, seen from the Sun today, with a selected star's path shown.
        line(
            "drawing cost per frame vs PICO's shared-space guideline (~${RenderPlan.SHARED_SPACE_ENTITY_BUDGET} active " +
                "entities, ~${RenderPlan.SHARED_SPACE_DRAW_CALL_BUDGET} draw calls), path shown:"
        )
        var fullField = RenderPlan.instancedMode(0, 0)
        for (range in listOf(5.0, 10.0, 25.0)) {
            val inRange = cat.others.filter { it.distPc <= range }
            val colours = inRange.map {
                StarMath.colourBucket(StarMath.temperatureFromBv(it.bv), RenderPlan.COLOUR_BUCKETS)
            }.distinct().size
            val e = RenderPlan.entityMode(inRange.size, pathShown = true)
            val i = RenderPlan.instancedMode(inRange.size, colourBatches = colours, pathShown = true)
            if (range == 25.0) fullField = i
            line(
                String.format(
                    Locale.US,
                    "  %4.0f pc %5d stars: one entity each -> %5d entities, %5d draw calls, %5d colliders; " +
                        "GPU instances (%2d colours) -> %3d entities, %2d draw calls, %3d colliders",
                    range, inRange.size, e.entities, e.drawCalls, e.colliders, colours, i.entities, i.drawCalls, i.colliders,
                )
            )
        }
        val tapped = RenderPlan.pickTargets(
            BooleanArray(cat.others.size) { true },
            DoubleArray(cat.others.size) { RenderPlan.apparentMag(cat.others[it].absMag, cat.others[it].distPc) },
            RenderPlan.PICK_POOL,
        )
        val faintest = tapped.lastOrNull()?.let { RenderPlan.apparentMag(cat.others[it].absMag, cat.others[it].distPc) }
        line(
            String.format(
                Locale.US,
                "  at 25 pc the %d tap targets cover every star down to apparent magnitude %.2f seen from the Sun; " +
                    "every star on show has one when %d or fewer are on show (5 pc: %d, 10 pc: %d)",
                tapped.size, faintest ?: Double.NaN, RenderPlan.PICK_POOL,
                cat.others.count { it.distPc <= 5.0 }, cat.others.count { it.distPc <= 10.0 },
            )
        )
        line("")

        // Sound: the chimes the time machine plays, one per star as it passes closest to the Sun.
        val cues = StarCues.build(cat.others)
        val bands = IntArray(Tones.BANDS)
        cues.forEach { bands[Tones.band(StarMath.temperatureFromBv(it.star.bv))]++ }
        line(
            String.format(
                Locale.US,
                "sound cues from the Sun (closest passes within %.1f pc in +-%.0f Myr, stars with rv and a plausible speed): %d; " +
                    "%d in the past, %d ahead; pitch bands (%.0f Hz low to %.0f Hz high): %s",
                StarCues.MAX_CUE_DIST_PC, StarMath.MAX_YEARS / 1e6, cues.size,
                cues.count { it.years < 0 }, cues.count { it.years >= 0 },
                Tones.bandHz(0), Tones.bandHz(Tones.BANDS - 1), bands.joinToString("/"),
            )
        )
        line("  in time order (year, distance, star, pitch, volume):")
        cues.forEach {
            val k = StarMath.temperatureFromBv(it.star.bv)
            line(
                String.format(
                    Locale.US, "  %+12.0f yr  %6.3f pc  %-28s %5.0f K  %5.0f Hz  vol %.2f",
                    it.years, it.distPc, it.star.name, k, Tones.bandHz(Tones.band(k)), Tones.volume(it.distPc),
                )
            )
        }
        // The chimes heard during the 40 s play from now to +2 Myr, and the busiest 1 s of it (3 at most sound per frame).
        val ahead = cues.filter { it.years >= 0 }
        var busiest = 0
        for (c in ahead) {
            // Years covered by one second of play around this cue: the slider is cubic in years.
            val u = StarMath.sliderFromYears(c.years)
            val lo = StarMath.yearsFromSlider(u - 0.5 / 40.0)
            val hi = StarMath.yearsFromSlider(u + 0.5 / 40.0)
            busiest = maxOf(busiest, ahead.count { it.years in lo..hi })
        }
        line("  playing forward from now: ${ahead.size} chimes in 40 s; busiest second holds $busiest")

        File("build").mkdirs()
        File("build/starhold-data-report.txt").writeText(sb.toString())

        assertTrue("too few stars parsed: ${cat.others.size}", cat.others.size > 300)
        val nearest = cat.others.minByOrNull { it.distPc }!!
        assertTrue("nearest star is ${nearest.name} at ${nearest.distPc} pc", nearest.distPc < 1.5)
        assertTrue("tour has only ${tour.size} stops", tour.size >= 5)
        assertTrue(
            "instanced full field needs ${fullField.drawCalls} draw calls",
            fullField.drawCalls <= RenderPlan.SHARED_SPACE_DRAW_CALL_BUDGET,
        )
        assertTrue("no sound cues: nothing passes within 3 pc", cues.isNotEmpty())
        // Every encounter the app lists is also a chime, and in the same order of time when sorted.
        val cueStars = cues.map { it.star }.toSet()
        assertTrue("an encounter has no chime", enc.all { it.star in cueStars })
    }
}
