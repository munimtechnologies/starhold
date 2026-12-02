// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.munimtech.starhold.app.DebugBus
import com.munimtech.starhold.app.DebugCommand
import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.SpectralClass
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarRepository
import com.munimtech.starhold.scene.StarScene
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.windows.Subwindow
import com.pico.spatial.ui.design.windows.Toolbar
import com.pico.spatial.ui.design.windows.ToolbarDefaults
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialScaleGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import java.time.Year
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** The calendar year when the app starts; "light left it in ..." and "year 40,026" count from it. */
private val NOW_YEAR: Int = Year.now().value

/**
 * The star volume: the 3D field (SpatialView) with a floating label on the selected star, a side Subwindow
 * with the star card and view controls, and a bottom Toolbar with the time machine. The list of close
 * encounters opens in its own window (EncounterWindow), which the user can place beside the field.
 */
@Composable
fun FieldScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val catalog = remember { StarRepository.loadBundled(context) }
    val state = remember { AppState(catalog) }
    val scene = remember { StarScene() }

    val labelPanel = attachmentPanelComponent(size = panelSize(400.dp, 120.dp)) { StarLabel(state.selected, state.shownYears) }

    val openEncounters: () -> Unit = {
        try {
            navigator.openWindowContainer(EncounterStore.WINDOW_ID)
        } catch (e: Exception) {
            Log.w("Starhold", "could not open the encounters window", e)
        }
    }

    // Encounters are computed once from the catalogue and shared with the second window.
    LaunchedEffect(catalog) { EncounterStore.encounters = Encounters.find(catalog.others) }
    LaunchedEffect(state.selected) { EncounterStore.selected = state.selected }
    LaunchedEffect(state.shownYears) { EncounterStore.years = state.shownYears }
    LaunchedEffect(state.rangePc) { scene.setRange(state.rangePc) }
    LaunchedEffect(state.showUnknownMotion) { scene.setShowUnknownMotion(state.showUnknownMotion) }
    LaunchedEffect(state.selected, state.followPath) { scene.showTrail(if (state.followPath) state.selected else null) }

    // The encounters window asked to see a star at its closest approach.
    LaunchedEffect(EncounterStore.requestToken) {
        val s = EncounterStore.requested ?: return@LaunchedEffect
        showEncounter(s, state, scene)
    }

    // Animation loop (main thread; entities are main-thread objects).
    LaunchedEffect(scene) {
        var last = System.nanoTime()
        var sincePublish = 0.0
        var lastYears = Double.NaN
        while (isActive) {
            delay(33)
            val now = System.nanoTime()
            val dt = (now - last) / 1e9
            last = now
            state.tick(dt)
            scene.setRotation(state.yaw, state.pitch)
            val y = state.years()
            if (y != lastYears) {
                scene.setYears(y)
                lastYears = y
            }
            sincePublish += dt
            if (sincePublish >= 0.2) {
                sincePublish = 0.0
                state.publish()
                if (state.visibleCount != scene.visibleCount) state.visibleCount = scene.visibleCount
            }
        }
    }

    // Scripted commands for emulator tests and the demo recording (debug builds only).
    LaunchedEffect(scene) {
        DebugBus.commands.collect { c -> runCommand(c, state, scene, openEncounters) }
    }

    Box(modifier = modifier) {
        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(scene) {
                    detectSpatialTapGesture(context, TargetEntity.any { e -> StarScene.isStar(e) }) { v ->
                        val e = v.targetEntity ?: return@detectSpatialTapGesture
                        val s = scene.starOf(e)
                        if (s != null) {
                            scene.select(s)
                            state.selected = s
                        } else if (scene.isSunEntity(e)) {
                            scene.clearSelection()
                            state.selected = null
                        }
                    }
                }
                .pointerInput(scene) {
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = TargetEntity.hit(scene.pedestal),
                        onDragStart = { _, _ -> state.autoSpin = false },
                        onDrag = { v -> state.userDrag(v.dragAmount.x, v.dragAmount.y) },
                    )
                }
                .pointerInput(scene) {
                    // Two hands: pinch apart or together to grow or shrink the field.
                    detectSpatialScaleGesture(
                        context = context,
                        onScale = { v -> scene.setFieldScale(scene.currentScale() * v.scaleValue) },
                    )
                },
            initial = { content, _ ->
                scene.setStars(catalog.stars)
                scene.setRange(state.rangePc)
                scene.attachLabel(labelPanel)
                content.addEntity(scene.root)
                content.addEntity(scene.pedestal)
            },
        )
    }

    Subwindow { SidePanel(state, scene, openEncounters) }

    // cornerSize picks the basic Toolbar overload (the segmented overload also takes a single content lambda).
    Toolbar(cornerSize = ToolbarDefaults.CornerRadius) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = { state.play(if (state.playDirection == -1) 0 else -1) }) {
                Text(if (state.playDirection == -1) "Pause" else "◀ Past")
            }
            Button(onClick = { state.now() }) { Text("Now") }
            Button(onClick = { state.play(if (state.playDirection == 1) 0 else 1) }) {
                Text(if (state.playDirection == 1) "Pause" else "Future ▶")
            }
            Slider(
                value = state.slider,
                onValueChange = { state.setSliderFromUser(it) },
                valueRange = -1f..1f,
                modifier = Modifier.width(360.dp),
            )
            Column {
                Text(timeHeadline(state.shownYears), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                state.nearest?.let { n ->
                    Text("Nearest star: ${n.star.name}, ${StarMath.formatDistance(n.distPc)}", fontSize = 14.sp)
                }
            }
        }
    }
}

private fun showEncounter(s: Star, state: AppState, scene: StarScene) {
    val a = StarMath.closestApproach(s.pos, s.vel)
    scene.select(s)
    state.selected = s
    state.followPath = true
    state.rangePc = if (a.distPc < 4.0 && StarMath.norm(s.pos) < 9.0) 10.0 else 25.0
    state.travelTo(a.years)
    state.facePoint(StarMath.positionAt(s.pos, s.vel, a.years))
}

/** "Year 2026", or "38,000 years from now (year 40,026)", or "70,000 years ago". */
internal fun timeHeadline(years: Double): String {
    if (abs(years) < 50.0) return "Today, $NOW_YEAR"
    val y = NOW_YEAR + Math.round(years)
    val words = StarMath.formatYears(years)
    return if (abs(years) < 100_000.0) {
        val yr = if (y > 0) String.format(Locale.US, "year %,d", y) else String.format(Locale.US, "%,d BC", 1 - y)
        "$words ($yr)"
    } else {
        words
    }
}

/** The floating label: name, distance and colour class, plus how far it is at the time shown. */
@Composable
private fun StarLabel(s: Star?, years: Double) {
    if (s == null) return
    val c = StarMath.rgbFromTemperature(StarMath.temperatureFromBv(s.bv))
    val d = if (abs(years) >= 1.0 && s.rvKnown) StarMath.norm(StarMath.positionAt(s.pos, s.vel, years)) else s.distPc
    Column(
        modifier = Modifier
            .background(Color(0.03f, 0.04f, 0.09f, 0.84f), RoundedCornerShape(18.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(shorten(s.name, 30), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(c[0], c[1], c[2]))
        Text(
            StarMath.formatDistance(d) + if (abs(years) >= 1.0 && s.rvKnown) " then" else " away",
            fontSize = 16.sp,
            color = Color.White,
        )
    }
}

@Composable
private fun SidePanel(state: AppState, scene: StarScene, openEncounters: () -> Unit) {
    Column(
        modifier = Modifier.width(460.dp).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Starhold", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            "The ${state.catalog.others.size} known stars within 25 parsecs (82 light years) of the Sun, " +
                "placed in true 3D. The Milky Way's plane is level; the gold dots point to its centre.",
            fontSize = 15.sp,
        )

        HorizontalDivider()
        val s = state.selected
        if (s == null) {
            Text(
                "Look at a star to light it up and tap to read about it. The yellow dot in the middle is the Sun. " +
                    "Grab the base to turn the field; pinch with two hands to resize it.",
                fontSize = 16.sp,
            )
        } else {
            StarCard(s)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { state.followPath = !state.followPath }) {
                    Text(if (state.followPath) "Hide its path" else "Show its path")
                }
                if (s.rvKnown) {
                    Button(onClick = { showEncounter(s, state, scene) }) { Text("Go to its closest pass") }
                }
                Button(onClick = { state.selected = null; state.followPath = false; scene.clearSelection() }) { Text("Clear") }
            }
        }

        HorizontalDivider()
        Text("How far to show", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppState.RANGES.forEach { (pc, label) ->
                Button(onClick = { state.rangePc = pc }) {
                    Text(if (state.rangePc == pc) "● $label" else label, fontSize = 15.sp)
                }
            }
        }
        Text(
            "${state.visibleCount} stars shown. Rings: " +
                StarMath.ringsLy(state.rangePc).joinToString(", ") { "${it.toInt()}" } + " light years.",
            fontSize = 14.sp,
        )
        Button(onClick = openEncounters) { Text("Close encounters with the Sun") }

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = state.showUnknownMotion, onCheckedChange = { state.showUnknownMotion = it })
            Text(
                "Keep stars with no measured radial velocity when travelling in time " +
                    "(${state.catalog.others.size - state.catalog.withMotion} stars; their motion towards or away from us is unknown)",
                fontSize = 14.sp,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = state.autoSpin, onCheckedChange = { state.autoSpin = it })
            Text("Slow spin", fontSize = 15.sp)
        }

        HorizontalDivider()
        Text(
            "Stars move in straight lines at their catalogue velocities, which ignores the Galaxy's pull: good for " +
                "a few hundred thousand years, rougher beyond. Data: HYG database v4 (CC BY-SA 4.0). " +
                "Made with AI agents working for MV2, Munim, Inc. Code Apache-2.0.",
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun StarCard(s: Star) {
    val sc = SpectralClass.of(s.spect)
    val c = StarMath.rgbFromTemperature(StarMath.temperatureFromBv(s.bv))
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(s.name, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color(c[0], c[1], c[2]))
        if (s.ids.isNotEmpty()) Text(s.ids, fontSize = 13.sp)
        Text("${StarMath.formatDistance(s.distPc)} from the Sun", fontSize = 17.sp)
        Text(
            "The light reaching you now left it in ${StarMath.lightLeftYear(s.distPc, NOW_YEAR)}.",
            fontSize = 15.sp,
        )
        val type = if (s.spect.isNotEmpty()) "Type ${s.spect}. " else ""
        Text(type + sc.blurb, fontSize = 15.sp)
        if (!s.absMag.isNaN()) {
            Text("Shines ${fmtLum(StarMath.luminosity(s.absMag))} as bright as the Sun (visible light).", fontSize = 15.sp)
        }
        if (s.rvKnown) {
            val a = StarMath.closestApproach(s.pos, s.vel)
            Text(
                String.format(Locale.US, "Moving at %.0f km/s relative to the Sun. ", StarMath.speedKmS(s.vel)) +
                    (if (abs(a.years) < 50.0) "It is at its closest to us about now."
                    else "Closest to the Sun ${StarMath.formatYears(a.years)}, at ${StarMath.formatDistance(a.distPc)}."),
                fontSize = 15.sp,
            )
        } else {
            Text("No measured radial velocity: only its motion across the sky is known.", fontSize = 14.sp)
        }
    }
}

private fun fmtLum(l: Double): String = when {
    l >= 10.0 -> String.format(Locale.US, "%,.0f times", l)
    l >= 1.0 -> String.format(Locale.US, "%.1f times", l)
    l >= 0.01 -> String.format(Locale.US, "%.0f%%", l * 100)
    else -> String.format(Locale.US, "1/%,d", Math.round(1.0 / l))
}

private fun runCommand(c: DebugCommand, state: AppState, scene: StarScene, openEncounters: () -> Unit) {
    when (c.cmd) {
        "select" -> state.catalog.byName(c.arg)?.let { scene.select(it); state.selected = it }
        "encounter" -> {
            val i = (c.arg.toIntOrNull() ?: 1) - 1
            EncounterStore.encounters.getOrNull(i)?.let { showEncounter(it.star, state, scene) }
        }
        "encounters" -> openEncounters()
        "range" -> c.arg.toDoubleOrNull()?.let { state.rangePc = it.coerceIn(2.0, 25.0) }
        "years" -> c.arg.toDoubleOrNull()?.let { state.travelTo(it) }
        "past" -> state.play(-1)
        "future" -> state.play(1)
        "pause" -> state.play(0)
        "now" -> state.now()
        "path" -> state.followPath = c.arg != "off"
        "unknown" -> state.showUnknownMotion = c.arg != "off"
        "spin" -> state.autoSpin = c.arg != "off"
        "scale" -> c.arg.toFloatOrNull()?.let { scene.setFieldScale(it) }
        "clear" -> { state.selected = null; state.followPath = false; scene.clearSelection() }
    }
}

/** Cuts [s] to at most [max] characters, ending with an ellipsis when it had to cut. */
internal fun shorten(s: String, max: Int): String = if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"
