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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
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
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.audio.StarCue
import com.munimtech.starhold.audio.StarCues
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarRepository
import com.munimtech.starhold.scene.StarScene
import com.munimtech.starhold.tour.TourPlayer
import com.munimtech.starhold.tour.TourScript
import com.munimtech.starhold.tour.TourStep
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.windows.Subwindow
import com.pico.spatial.ui.design.windows.Toolbar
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
 * with the star card, the guided tour and view controls, and a bottom Toolbar with the time machine. The list
 * of close encounters opens in its own window (EncounterWindow), which the user can place beside the field.
 * "Stand here" re-centres the field on another star, so the Sun becomes one dot in that star's sky. While the
 * time machine runs, each star chimes from its own place as it passes closest to the centre.
 */
@Composable
fun FieldScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val catalog = remember { StarRepository.loadBundled(context) }
    val state = remember { AppState(catalog) }
    val scene = remember { StarScene() }
    // How the dots are drawn right now (GPU instances or one entity each), shown in the side window's footer.
    val renderInfo = remember { mutableStateOf("") }

    val labelPanel = attachmentPanelComponent(size = panelSize(400.dp, 120.dp)) {
        StarLabel(state.selected, state.shownYears, state.viewFrom)
    }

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
    LaunchedEffect(state.viewFrom) {
        scene.setViewpoint(state.viewFrom)
        // Never show farther than the catalogue covers around the new centre.
        if (state.rangePc > state.maxRangePc()) state.rangePc = state.maxRangePc()
    }

    // The encounters window asked to see a star at its closest approach.
    LaunchedEffect(EncounterStore.requestToken) {
        val s = EncounterStore.requested ?: return@LaunchedEffect
        stopTour(state)
        showEncounter(s, state, scene)
    }

    // Animation loop (main thread; entities are main-thread objects).
    LaunchedEffect(scene) {
        var last = System.nanoTime()
        var sincePublish = 0.0
        var lastYears = Double.NaN
        var frames = 0
        // Sound cues: every star's closest pass by the current viewpoint, in time order; rebuilt when the
        // viewpoint changes. cueYears is where the cursor was last frame (NaN = nothing to compare with yet).
        var cues: List<StarCue> = emptyList()
        var cueTimes = DoubleArray(0)
        var cueDists = DoubleArray(0)
        var cueFrom: Star? = null
        var cuesBuilt = false
        var cueYears = Double.NaN
        while (isActive) {
            delay(33)
            val now = System.nanoTime()
            val dt = (now - last) / 1e9
            last = now
            state.tour?.let { p ->
                val step = p.tick(dt)
                if (step != null) showTourStep(step, p, state, scene)
                if (!p.running) stopTour(state)
            }
            val moved = state.tick(dt)
            scene.setRotation(state.yaw, state.pitch)
            val y = state.years()
            if (y != lastYears) {
                scene.setYears(y)
                lastYears = y
            }
            if (!cuesBuilt || cueFrom != state.viewFrom) {
                cueFrom = state.viewFrom
                cues = StarCues.build(catalog.others, cueFrom)
                cueTimes = StarCues.times(cues)
                cueDists = StarCues.distances(cues)
                cuesBuilt = true
                cueYears = y
            }
            // Each star the running clock carried past its closest approach this frame chimes from its own place.
            if (moved && state.soundOn && !cueYears.isNaN()) {
                val passed = StarCues.passed(cueTimes, cueYears, y)
                for (i in StarCues.audible(passed, cueDists)) scene.playStar(cues[i].star, cues[i].distPc)
            }
            cueYears = y
            // Re-aim the tap targets at the stars now on show (instanced drawing; throttled inside).
            scene.frame()
            if (++frames % 30 == 0) {
                val info = scene.renderSummary()
                if (info != renderInfo.value) renderInfo.value = info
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
                            // Tapping a star means the user has taken over: the tour steps aside.
                            stopTour(state)
                            scene.select(s)
                            state.selected = s
                        } else if (scene.isSunEntity(e)) {
                            stopTour(state)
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
                scene.loadSound(context)
                scene.sky.entities().forEach { content.addEntity(it) }
                content.addEntity(scene.pedestal)
                Log.i("Starhold", "scene ready: ${scene.renderSummary()}; sound ${if (scene.soundAvailable) "on" else "unavailable"}")
            },
        )
    }

    Subwindow { SidePanel(state, scene, openEncounters, renderInfo.value) }

    // cornerSize picks the basic Toolbar overload (the segmented overload also takes a single content lambda).
    Toolbar(cornerSize = 32.dp) {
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
                val o = state.viewFrom
                if (o != null) {
                    val d = StarMath.norm(Viewpoint.sunPosition(o, state.shownYears))
                    Text("Standing at ${shorten(o.name, 22)}: the Sun is ${StarMath.formatDistance(d)} away", fontSize = 14.sp)
                } else {
                    state.nearest?.let { n ->
                        Text("Nearest star: ${n.star.name}, ${StarMath.formatDistance(n.distPc)}", fontSize = 14.sp)
                    }
                }
            }
            Button(onClick = { if (state.tourStep == null) startTour(state, scene) else stopTour(state) }) {
                Text(if (state.tourStep == null) "Tour" else "End tour")
            }
        }
    }
}

private fun showEncounter(s: Star, state: AppState, scene: StarScene) {
    // Encounters are passes by the Sun, so they are always shown from the Sun.
    state.viewFrom = null
    val a = StarMath.closestApproach(s.pos, s.vel)
    scene.select(s)
    state.selected = s
    state.followPath = true
    state.rangePc = if (a.distPc < 4.0 && StarMath.norm(s.pos) < 9.0) 10.0 else 25.0
    state.travelTo(a.years)
    state.facePoint(StarMath.positionAt(s.pos, s.vel, a.years))
}

/** Re-centres the field on [s] (if the catalogue covers enough around it) and turns it to face the Sun. */
private fun standAt(s: Star, state: AppState) {
    if (!Viewpoint.canStandAt(s, state.catalog.rangePc)) return
    state.viewFrom = s
    state.followPath = false
    state.chooseRange(minOf(state.rangePc, Viewpoint.coveredRangePc(s, state.catalog.rangePc)))
    state.facePoint(Viewpoint.sunPosition(s, state.years()))
}

private fun goHome(state: AppState) {
    state.viewFrom = null
}

// ------------------------------------------------------------------ guided tour

/** Builds the tour from the catalogue (captions carry the app's own numbers) and shows its first stop. */
private fun startTour(state: AppState, scene: StarScene) {
    val encounters = EncounterStore.encounters.ifEmpty { Encounters.find(state.catalog.others) }
    val player = TourPlayer(TourScript.build(state.catalog, encounters))
    val first = player.start()
    if (first == null) {
        stopTour(state)
        return
    }
    state.tour = player
    state.tourSize = player.size
    showTourStep(first, player, state, scene)
}

private fun stopTour(state: AppState) {
    state.tour?.stop()
    state.tour = null
    state.tourStep = null
    state.tourProgress = 0f
}

private fun tourMove(state: AppState, scene: StarScene, forward: Boolean) {
    val p = state.tour ?: return
    val step = if (forward) p.next() else p.previous()
    if (step == null) stopTour(state) else showTourStep(step, p, state, scene)
}

/** Applies one stop: viewpoint, selection, range, time, path, facing and spin, then shows its caption. */
private fun showTourStep(step: TourStep, player: TourPlayer, state: AppState, scene: StarScene) {
    // The viewpoint first: the range is capped by what the catalogue covers around it.
    state.viewFrom = step.viewFrom
    if (step.clearSelection) {
        state.selected = null
        scene.clearSelection()
    }
    step.select?.let {
        scene.select(it)
        state.selected = it
    }
    state.followPath = step.showPath && state.selected != null
    step.rangePc?.let { state.chooseRange(it) }
    step.years?.let { state.travelTo(it) }
    step.face?.let { state.facePoint(it) }
    step.spin?.let { state.autoSpin = it }
    state.tourStep = step
    state.tourIndex = player.index
    state.tourProgress = 0f
}

/** The caption card of the running tour, at the top of the side panel. */
@Composable
private fun TourCard(state: AppState, scene: StarScene) {
    val step = state.tourStep ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0.10f, 0.13f, 0.25f, 0.92f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Tour · ${state.tourIndex + 1} of ${state.tourSize}", fontSize = 13.sp, color = Color(0.70f, 0.80f, 1.0f))
        Text(step.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(step.body, fontSize = 16.sp, color = Color.White)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color(1f, 1f, 1f, 0.15f), RoundedCornerShape(2.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(state.tourProgress.coerceIn(0.01f, 1f))
                    .height(4.dp)
                    .background(Color(0.55f, 0.70f, 1.0f, 1f), RoundedCornerShape(2.dp)),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { tourMove(state, scene, forward = false) }) { Text("Back") }
            Button(onClick = { tourMove(state, scene, forward = true) }) { Text("Next") }
            Button(onClick = { stopTour(state) }) { Text("End tour") }
        }
    }
}

/** While standing at another star: where the Sun is in its sky and the brightest stars there. */
@Composable
private fun ViewpointCard(state: AppState) {
    val o = state.viewFrom ?: return
    val within = Viewpoint.coveredRangePc(o, state.catalog.rangePc)
    val sky = remember(o) { Viewpoint.skyFrom(o, state.catalog.others, within) }
    val sun = remember(o) { Viewpoint.sunFrom(o) }
    val rank = Viewpoint.sunRank(sky)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0.20f, 0.14f, 0.05f, 0.92f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("Standing at ${o.name}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(
            String.format(
                Locale.US,
                "Today the Sun is %s away: a magnitude %.1f star at RA %s, Dec %s, opposite to where we see %s.",
                StarMath.formatDistance(sun.distPc), sun.apparentMag,
                Viewpoint.formatRa(sun.raDeg), Viewpoint.formatDec(sun.decDeg), shorten(o.name, 24),
            ),
            fontSize = 15.sp,
            color = Color.White,
        )
        if (rank > 0) {
            Text(
                String.format(Locale.US, "Brightest in this sky, of the stars within %.0f light years (the Sun is %s):",
                    within * StarMath.LY_PER_PC, Viewpoint.ordinal(rank)),
                fontSize = 14.sp,
                color = Color(1f, 0.90f, 0.70f),
            )
        }
        sky.take(5).forEach {
            Text(
                String.format(Locale.US, "%s  ·  magnitude %.1f", shorten(it.name, 28), it.apparentMag),
                fontSize = 14.sp,
                fontWeight = if (it.star == null) FontWeight.Bold else FontWeight.Normal,
                color = Color.White,
            )
        }
        Button(onClick = { goHome(state) }) { Text("Back to the Sun") }
    }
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

/** The floating label: name, plus how far it is from the field's centre at the time shown. */
@Composable
private fun StarLabel(s: Star?, years: Double, viewFrom: Star?) {
    if (s == null) return
    val c = StarMath.rgbFromTemperature(StarMath.temperatureFromBv(s.bv))
    val moving = abs(years) >= 1.0 && s.rvKnown
    val d = StarMath.norm(Viewpoint.relativePosition(s, viewFrom, if (moving) years else 0.0))
    val words = when {
        viewFrom != null && viewFrom == s -> "you are here"
        viewFrom != null -> StarMath.formatDistance(d) + " from " + shorten(viewFrom.name, 16)
        moving -> StarMath.formatDistance(d) + " then"
        else -> StarMath.formatDistance(d) + " away"
    }
    Column(
        modifier = Modifier
            .background(Color(0.03f, 0.04f, 0.09f, 0.84f), RoundedCornerShape(18.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(shorten(s.name, 30), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(c[0], c[1], c[2]))
        Text(words, fontSize = 16.sp, color = Color.White)
    }
}

@Composable
private fun SidePanel(state: AppState, scene: StarScene, openEncounters: () -> Unit, renderInfo: String) {
    Column(
        modifier = Modifier.width(460.dp).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Starhold", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        if (state.tourStep != null) {
            TourCard(state, scene)
        } else if (state.viewFrom != null) {
            ViewpointCard(state)
        } else {
            Text(
                "The ${state.catalog.others.size} known stars within 25 parsecs (82 light years) of the Sun, " +
                    "placed in true 3D. The Milky Way's plane is level; the gold dots point to its centre.",
                fontSize = 15.sp,
            )
            Button(onClick = { startTour(state, scene) }) { Text("Take the guided tour") }
        }

        HorizontalDivider()
        val s = state.selected
        if (s == null) {
            Text(
                "Look at a star to light it up and tap to read about it. The yellow dot is the Sun. " +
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
                    Button(onClick = { stopTour(state); showEncounter(s, state, scene) }) { Text("Go to its closest pass") }
                }
                Button(onClick = { state.selected = null; state.followPath = false; scene.clearSelection() }) { Text("Clear") }
            }
            if (s != state.viewFrom && Viewpoint.canStandAt(s, state.catalog.rangePc)) {
                Button(onClick = { stopTour(state); standAt(s, state) }) { Text("Stand here and look back at the Sun") }
            }
        }

        HorizontalDivider()
        Text("How far to show", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppState.RANGES.forEach { (pc, label) ->
                Button(onClick = { state.chooseRange(pc) }) {
                    Text(if (state.rangePc == pc) "● $label" else label, fontSize = 15.sp)
                }
            }
        }
        Text(
            "${state.visibleCount} stars shown. Rings: " +
                StarMath.ringsLy(state.rangePc).joinToString(", ") { "${it.toInt()}" } + " light years." +
                (if (state.viewFrom != null) String.format(Locale.US, " The catalogue is complete to %.1f pc around here.", state.maxRangePc()) else ""),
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
            Switch(checked = state.soundOn, onCheckedChange = { state.soundOn = it })
            Text(
                "Sound: as time runs, each star chimes from its own place when it passes closest to the centre " +
                    "(within 3 pc). Hotter stars ring higher, closer passes louder.",
                fontSize = 14.sp,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = state.autoSpin, onCheckedChange = { state.autoSpin = it })
            Text("Slow spin", fontSize = 15.sp)
        }

        HorizontalDivider()
        if (scene.sky.available) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = scene.sky.on, onCheckedChange = { scene.sky.setOn(it) })
            Text("Sky window (experimental): see the stars through a pane in your room. Pinch to grow them past its edges.", fontSize = 14.sp)
        }
        if (renderInfo.isNotEmpty()) Text("Drawing: $renderInfo", fontSize = 12.sp, color = Color(0.70f, 0.76f, 0.85f, 1f))
        Text(
            "Stars move in straight lines at their catalogue velocities, which ignores the Galaxy's pull: good for " +
                "a few hundred thousand years, rougher beyond. Brightness seen from another star uses each star's " +
                "visual absolute magnitude and ignores dust. Data: HYG database v4 (CC BY-SA 4.0); motions of the closest-passing stars from ESA Gaia DR3 (CC BY-SA 3.0 IGO). " +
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
        "range" -> c.arg.toDoubleOrNull()?.let { state.chooseRange(it.coerceIn(2.0, 25.0)) }
        "years" -> c.arg.toDoubleOrNull()?.let { state.travelTo(it) }
        "past" -> state.play(-1)
        "future" -> state.play(1)
        "pause" -> state.play(0)
        "now" -> state.now()
        "path" -> state.followPath = c.arg != "off"
        "unknown" -> state.showUnknownMotion = c.arg != "off"
        "spin" -> state.autoSpin = c.arg != "off"
        // adb ... --es cmd sound --es arg off: silence the chimes (on by default).
        "sound" -> state.soundOn = c.arg != "off"
        "scale" -> c.arg.toFloatOrNull()?.let { scene.setFieldScale(it) }
        "clear" -> { state.selected = null; state.followPath = false; scene.clearSelection() }
        // adb ... --es cmd stand --es arg "Rigil Kentaurus"; arg sun (or nothing) goes back to the Sun.
        "stand" -> {
            val target = if (c.arg.isBlank() || c.arg.equals("sun", ignoreCase = true)) null else state.catalog.byName(c.arg)
            if (target == null) goHome(state) else standAt(target, state)
        }
        // adb ... --es cmd tour [--es arg next|back|stop]; no arg starts it from the beginning.
        "tour" -> when (c.arg) {
            "stop" -> stopTour(state)
            "next" -> tourMove(state, scene, forward = true)
            "back" -> tourMove(state, scene, forward = false)
            else -> startTour(state, scene)
        }
        // --es arg entities|instanced: draw the dots as one entity each (v0.3) or as GPU instances (v0.4 default),
        // to compare frame time with `pico-cli perf` on the same scene. Logs the mode actually in use.
        // adb ... --es cmd window --es arg on|off: show the field through the sky window (v0.6) or back in the room.
        "window" -> scene.sky.setOn(c.arg != "off")
        "render" -> {
            scene.setInstanced(c.arg != "entities")
            Log.i("Starhold", "render: ${scene.renderSummary()}")
        }
    }
}

/** Cuts [s] to at most [max] characters, ending with an ellipsis when it had to cut. */
internal fun shorten(s: String, max: Int): String = if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"
