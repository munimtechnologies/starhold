// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.munimtech.starhold.astro.Encounter
import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.Star
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Text
import java.util.Locale

/** Fixed plot geometry, so labels (Compose Text, in dp) and drawing (pixels) share one scale. */
private object CurvePlot {
    const val W_DP = 900f
    const val H_DP = 240f
    const val SAMPLES = 160
}

/**
 * The "Close encounters" window: the stars in the catalogue whose straight-line paths bring them closest to
 * the Sun within two million years either way, nearest first, each with a button that sends the volume to
 * that moment. Below, a plot of the selected star's distance from the Sun against time, with "now" and the
 * time machine's current moment marked.
 */
@Composable
fun EncounterWindow(modifier: Modifier = Modifier) {
    val list = EncounterStore.encounters
    Column(modifier = modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Close encounters with the Sun", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "Stars in the field whose paths pass within 3 parsecs (about 10 light years) of the Sun between two " +
                "million years ago and two million years from now, assuming straight-line motion. Only stars with " +
                "a measured radial velocity can be placed in time.",
            fontSize = 15.sp,
        )
        HorizontalDivider()
        if (list.isEmpty()) {
            Text("No encounters found in the bundled catalogue.", fontSize = 16.sp)
        }
        list.take(10).forEachIndexed { i, e -> EncounterRow(i + 1, e) }
        HorizontalDivider()
        val s = EncounterStore.selected
        if (s != null && s.rvKnown) {
            DistanceCurve(s, EncounterStore.years)
        } else {
            Text("Select a star with a measured radial velocity to plot its distance from the Sun over time.", fontSize = 14.sp)
        }
        Text(
            "Catalogue velocities carry errors, and the Galaxy's gravity bends paths over millions of years, so " +
                "treat the far encounters as approximate. Stars now beyond 25 parsecs are not in this list.",
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun EncounterRow(rank: Int, e: Encounter) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("$rank", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(28.dp))
        Column(modifier = Modifier.width(560.dp)) {
            Text(e.star.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "${StarMath.formatDistance(e.distPc)} from the Sun, ${StarMath.formatYears(e.years)}" +
                    String.format(Locale.US, " · %.0f km/s", e.speedKmS),
                fontSize = 14.sp,
            )
        }
        Button(onClick = { EncounterStore.request(e.star) }) { Text("Show me") }
    }
}

@Composable
private fun DistanceCurve(s: Star, years: Double) {
    val a = remember(s) { StarMath.closestApproach(s.pos, s.vel) }
    val times = remember(s) {
        val lo = (minOf(0.0, a.years) - maxOf(100_000.0, 0.5 * kotlin.math.abs(a.years))).coerceAtLeast(-StarMath.MAX_YEARS)
        val hi = (maxOf(0.0, a.years) + maxOf(100_000.0, 0.5 * kotlin.math.abs(a.years))).coerceAtMost(StarMath.MAX_YEARS)
        DoubleArray(CurvePlot.SAMPLES) { i -> lo + (hi - lo) * i / (CurvePlot.SAMPLES - 1) }
    }
    val dist = remember(s) { Encounters.distanceCurve(s, times) }
    val maxD = remember(dist) { (dist.maxOrNull() ?: 1.0).coerceAtLeast(0.5) }
    val t0 = times.first()
    val t1 = times.last()

    Text(
        "${s.name}: distance from the Sun, ${StarMath.formatYears(t0)} to ${StarMath.formatYears(t1)}",
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Box(
        modifier = Modifier
            .size(CurvePlot.W_DP.dp, CurvePlot.H_DP.dp)
            .drawBehind {
                val px = size.width / CurvePlot.W_DP
                fun x(t: Double) = ((t - t0) / (t1 - t0) * CurvePlot.W_DP * px).toFloat()
                fun y(d: Double) = ((1.0 - d / maxD) * (CurvePlot.H_DP - 20f) * px + 10f * px).toFloat()
                drawLine(Color(1f, 1f, 1f, 0.5f), Offset(0f, y(0.0)), Offset(x(t1), y(0.0)), strokeWidth = 1.5f * px)
                if (t0 < 0.0 && t1 > 0.0) {
                    drawLine(
                        Color(1f, 1f, 1f, 0.6f),
                        Offset(x(0.0), 0f),
                        Offset(x(0.0), CurvePlot.H_DP * px),
                        strokeWidth = 1.5f * px,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * px, 6f * px)),
                    )
                }
                if (years in t0..t1) {
                    drawLine(Color(1f, 0.82f, 0.4f, 0.9f), Offset(x(years), 0f), Offset(x(years), CurvePlot.H_DP * px), strokeWidth = 2f * px)
                }
                for (i in 1 until times.size) {
                    drawLine(
                        Color(0.55f, 0.78f, 1f, 1f),
                        Offset(x(times[i - 1]), y(dist[i - 1])),
                        Offset(x(times[i]), y(dist[i])),
                        strokeWidth = 3f * px,
                    )
                }
                drawCircle(Color(1f, 0.35f, 0.65f, 1f), radius = 6f * px, center = Offset(x(a.years), y(a.distPc)))
            },
    ) {
        Text(
            String.format(Locale.US, "%.1f ly", maxD * StarMath.LY_PER_PC),
            fontSize = 12.sp,
            modifier = Modifier.offset(x = 6.dp, y = 2.dp),
        )
        Text("Sun", fontSize = 12.sp, modifier = Modifier.offset(x = 6.dp, y = (CurvePlot.H_DP - 26f).dp))
    }
    Text(
        "Pink: closest pass, ${StarMath.formatDistance(a.distPc)} ${StarMath.formatYears(a.years)}. " +
            "Dashed: today. Gold: the moment the field shows.",
        fontSize = 13.sp,
    )
}
