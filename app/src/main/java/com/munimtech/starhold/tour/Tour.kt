// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.tour

import com.munimtech.starhold.astro.Encounter
import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.SpectralClass
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarCatalog
import java.util.Locale
import kotlin.math.roundToLong

/**
 * One stop of the guided tour: a caption plus what the volume should do while it is shown. Pure data, so the
 * script can be built and checked on the JVM; the UI applies it (FieldScreen.showTourStep).
 */
data class TourStep(
    val id: String,
    val title: String,
    val body: String,
    val seconds: Double,
    /** Star to select (with halo and floating label); null keeps or clears the selection, see [clearSelection]. */
    val select: Star? = null,
    val clearSelection: Boolean = false,
    val rangePc: Double? = null,
    /** Years from now the time machine glides to; null leaves it where it is. */
    val years: Double? = null,
    /** Draw the selected star's straight-line path and its closest point to the centre. */
    val showPath: Boolean = false,
    /** Turn the field so this point (parsecs, relative to the field's centre) faces the viewer. */
    val face: DoubleArray? = null,
    val spin: Boolean? = null,
    /** Star the field is centred on during this stop; null = the Sun (every other stop goes back home). */
    val viewFrom: Star? = null,
) {
    override fun equals(other: Any?): Boolean = other is TourStep && other.id == id
    override fun hashCode(): Int = id.hashCode()
}

/**
 * Builds the guided tour from the catalogue itself, so every number in a caption is the app's own data and
 * the tour adapts if the catalogue changes. Steps whose star is missing are left out. About 105 seconds.
 */
object TourScript {
    /** Shortest straight-line hop the handover search looks at, and how far ahead it looks (years). */
    const val HANDOVER_STEP_YEARS = 500.0
    const val HANDOVER_HORIZON_YEARS = 100_000.0

    /** Rough outer edge of the Oort cloud (pc), used only to choose the caption's wording. */
    const val OORT_EDGE_PC = 0.5

    /** Range (pc) of the "stand at another star" stop, if the catalogue covers it there. */
    const val VIEW_FROM_RANGE_PC = 10.0

    fun build(catalog: StarCatalog, encounters: List<Encounter> = Encounters.find(catalog.others)): List<TourStep> {
        val steps = ArrayList<TourStep>()
        val others = catalog.others
        if (others.isEmpty()) return steps

        // 1. Orientation.
        val inTen = others.filter { it.distPc <= 10.0 }
        steps += TourStep(
            id = "welcome",
            title = "The Sun's neighbourhood",
            body = String.format(
                Locale.US,
                "You are holding the %,d known stars within 82 light years of the Sun, each where it really is. " +
                    "The yellow dot in the middle is the Sun. The Milky Way's disc lies level, and the gold dots " +
                    "point to its centre, 26,000 light years away.",
                others.size,
            ),
            seconds = 11.0,
            clearSelection = true,
            rangePc = 25.0,
            years = 0.0,
            spin = true,
        )

        // 2. The nearest star now.
        val nearest = others.minByOrNull { it.distPc }!!
        steps += TourStep(
            id = "nearest",
            title = "Our nearest neighbour",
            body = "${nearest.name} is ${StarMath.formatDistance(nearest.distPc)} away. Its light takes " +
                "${lightYearsWords(nearest.distPc)} to reach us, yet at this scale it sits a finger's width from the Sun.",
            seconds = 12.0,
            select = nearest,
            rangePc = 5.0,
            years = 0.0,
            face = nearest.pos,
            spin = false,
        )

        // 3. What the neighbourhood is made of.
        val typed = inTen.filter { SpectralClass.of(it.spect) != SpectralClass.UNKNOWN }
        val red = typed.count { SpectralClass.of(it.spect) == SpectralClass.M }
        val invisible = inTen.count { !it.mag.isNaN() && it.mag > 6.0 }
        if (typed.size >= 10) {
            steps += TourStep(
                id = "red-dwarfs",
                title = "Mostly red dwarfs",
                body = String.format(
                    Locale.US,
                    "Within 33 light years, %d of the %d stars with a known type are red dwarfs: small, cool and dim. " +
                        "%d of these %d stars are too faint to see without a telescope.",
                    red, typed.size, invisible, inTen.size,
                ),
                seconds = 11.0,
                clearSelection = true,
                rangePc = 10.0,
                years = 0.0,
                spin = true,
            )
        }

        // 4. The brightest star in the sky.
        val brightest = others.filter { !it.mag.isNaN() }.minByOrNull { it.mag }
        if (brightest != null) {
            val lum = if (brightest.absMag.isNaN()) "" else
                " It gives off ${lumWords(StarMath.luminosity(brightest.absMag))} as much visible light as the Sun."
            steps += TourStep(
                id = "brightest",
                title = "The brightest star in our sky",
                body = "${brightest.name} looks brightest from Earth because it is both luminous and close: " +
                    "${StarMath.formatDistance(brightest.distPc)}.$lum",
                seconds = 11.0,
                select = brightest,
                rangePc = if (brightest.distPc <= 9.5) 10.0 else 25.0,
                years = 0.0,
                face = brightest.pos,
                spin = false,
            )
        }

        // 5. Neighbours change: the first time a different star becomes the nearest.
        handover(others)?.let { h ->
            steps += TourStep(
                id = "handover",
                title = "Neighbours change",
                body = "Every star is moving. Follow them forward: ${StarMath.formatYears(h.years)}, " +
                    "${h.next.name} takes over from ${h.previous.name} as the nearest star, " +
                    "${StarMath.formatDistance(h.distPc)} from the Sun.",
                seconds = 14.0,
                select = h.next,
                rangePc = 5.0,
                years = h.years,
                showPath = true,
                face = StarMath.positionAt(h.next.pos, h.next.vel, h.years),
                spin = false,
            )
        }

        // 6. The closest encounter in the time machine's range.
        encounters.firstOrNull()?.let { e ->
            val au = (e.distPc * StarMath.AU_PER_PC).roundToLong()
            val where = if (e.distPc < OORT_EDGE_PC) {
                String.format(Locale.US, "inside the Oort cloud of comets, about %,d times the Earth-Sun distance", au)
            } else {
                StarMath.formatDistance(e.distPc) + " from the Sun"
            }
            steps += TourStep(
                id = "encounter",
                title = "The closest call",
                body = "${e.star.name} is ${StarMath.formatDistance(e.star.distPc)} away today. On a straight line " +
                    "it passes $where, ${StarMath.formatYears(e.years)}, the closest pass of any star here. " +
                    String.format(Locale.US, "It moves at %.0f km/s relative to us.", e.speedKmS),
                seconds = 16.0,
                select = e.star,
                rangePc = if (e.star.distPc < 9.0) 10.0 else 25.0,
                years = e.years,
                showPath = true,
                face = StarMath.positionAt(e.star.pos, e.star.vel, e.years),
                spin = false,
            )
        }

        // 7. Stand at the nearest naked-eye star and look back at the Sun.
        viewFromStep(catalog)?.let { steps += it }

        // 8. Hand back to the user.
        steps += TourStep(
            id = "yours",
            title = "Now it's yours",
            body = "Tap any star to read about it or to stand at it, slide through four million years of time, or " +
                "open Close encounters to see which stars come nearest. Grab the base to turn the field.",
            seconds = 10.0,
            clearSelection = true,
            rangePc = 10.0,
            years = 0.0,
            spin = true,
        )
        return steps
    }

    /** The "stand there" stop: the field re-centred on the nearest naked-eye star, the Sun one star among many. */
    fun viewFromStep(catalog: StarCatalog): TourStep? {
        val o = Viewpoint.tourViewpoint(catalog.others, catalog.rangePc) ?: return null
        val within = Viewpoint.coveredRangePc(o, catalog.rangePc)
        val sky = Viewpoint.skyFrom(o, catalog.others, within)
        val sun = Viewpoint.sunFrom(o)
        val rank = Viewpoint.sunRank(sky)
        if (rank == 0) return null
        val withinLy = String.format(Locale.US, "%.0f", within * StarMath.LY_PER_PC)
        val ranking = when {
            rank == 1 -> "Of the stars within $withinLy light years of it, none looks brighter than the Sun."
            rank <= 3 -> "Of the stars within $withinLy light years of it, only " +
                sky.take(rank - 1).joinToString(" and ") { it.name } + " look" + (if (rank == 2) "s" else "") +
                " brighter."
            else -> "Of the stars within $withinLy light years of it, the Sun is the ${Viewpoint.ordinal(rank)} brightest."
        }
        val companions = Viewpoint.companions(o, catalog.others)
        val companionNote = if (companions.isEmpty()) "" else
            " (" + companions.joinToString(" and ") { it.name } + ", in the same system, is left out.)"
        return TourStep(
            id = "view-from",
            title = "The Sun from ${o.name}",
            body = String.format(
                Locale.US,
                "Now stand at %s, %s away. From there the Sun is just another star, of magnitude %.1f, " +
                    "at RA %s, Dec %s, opposite to where we see %s. ",
                o.name, StarMath.formatDistance(o.distPc), sun.apparentMag,
                Viewpoint.formatRa(sun.raDeg), Viewpoint.formatDec(sun.decDeg), o.name,
            ) + ranking + companionNote,
            seconds = 15.0,
            clearSelection = true,
            rangePc = minOf(VIEW_FROM_RANGE_PC, within),
            years = 0.0,
            face = Viewpoint.sunPosition(o, 0.0),
            spin = false,
            viewFrom = o,
        )
    }

    /** The first change of nearest star after today (straight lines, stars with full 3D motion). */
    data class Handover(val years: Double, val previous: Star, val next: Star, val distPc: Double)

    fun handover(
        stars: List<Star>,
        step: Double = HANDOVER_STEP_YEARS,
        horizon: Double = HANDOVER_HORIZON_YEARS,
    ): Handover? {
        // t = 1 year, not 0: away from the present only stars with a radial velocity count, so compare like with like.
        var prev = Encounters.nearestAt(stars, 1.0) ?: return null
        var t = step
        while (t <= horizon) {
            val n = Encounters.nearestAt(stars, t) ?: return null
            if (n.star != prev.star) {
                // Show the moment shortly after the change, rounded to a readable number of years.
                val shown = (t / 100.0).roundToLong() * 100.0
                return Handover(shown, prev.star, n.star, n.distPc)
            }
            prev = n
            t += step
        }
        return null
    }

    fun totalSeconds(steps: List<TourStep>): Double = steps.sumOf { it.seconds }

    private fun lightYearsWords(pc: Double): String {
        val ly = pc * StarMath.LY_PER_PC
        return if (ly < 10.0) String.format(Locale.US, "%.1f years", ly) else String.format(Locale.US, "%.0f years", ly)
    }

    internal fun lumWords(l: Double): String = when {
        l >= 10.0 -> String.format(Locale.US, "%,.0f times", l)
        l >= 1.0 -> String.format(Locale.US, "%.1f times", l)
        l >= 0.01 -> "only " + String.format(Locale.US, "%.0f%%", l * 100)
        else -> String.format(Locale.US, "1/%,d", Math.round(1.0 / l))
    }
}

/**
 * Plays a tour: advances through the steps on a clock, with next/previous/stop. Holds no SDK or Compose
 * types; the UI calls [tick] from its animation loop and applies whatever step it returns.
 */
class TourPlayer(private val steps: List<TourStep>) {
    var index = -1
        private set
    private var elapsed = 0.0

    val running: Boolean get() = index in steps.indices
    val current: TourStep? get() = steps.getOrNull(index)
    val size: Int get() = steps.size

    /** Starts from the first step and returns it (null for an empty tour). */
    fun start(): TourStep? = jump(0)

    fun stop() {
        index = -1
        elapsed = 0.0
    }

    fun next(): TourStep? = if (running) jump(index + 1) else null

    fun previous(): TourStep? = if (running) jump((index - 1).coerceAtLeast(0)) else null

    /** Advances the clock; returns the new step when one begins, otherwise null. Ends after the last step. */
    fun tick(dt: Double): TourStep? {
        val s = current ?: return null
        elapsed += dt
        if (elapsed < s.seconds) return null
        return jump(index + 1)
    }

    /** Fraction of the current step already shown, 0..1. */
    fun progress(): Double = current?.let { (elapsed / it.seconds).coerceIn(0.0, 1.0) } ?: 0.0

    private fun jump(i: Int): TourStep? {
        elapsed = 0.0
        if (i !in steps.indices) {
            index = -1
            return null
        }
        index = i
        return steps[i]
    }
}
