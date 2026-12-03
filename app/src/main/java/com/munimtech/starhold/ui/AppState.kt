// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.munimtech.starhold.astro.Encounters
import com.munimtech.starhold.astro.Nearest
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.data.Star
import com.munimtech.starhold.data.StarCatalog
import com.munimtech.starhold.tour.TourPlayer
import com.munimtech.starhold.tour.TourStep

/**
 * All state of the star volume. Fields the panels show are Compose state; the per-frame animation fields
 * (yaw, pitch, the time slider while it plays) are plain vars, so the 30 Hz loop does not recompose the panels.
 */
class AppState(val catalog: StarCatalog) {
    // ---- shown in the UI
    var selected by mutableStateOf<Star?>(null)
    var rangePc by mutableStateOf(10.0)
    var autoSpin by mutableStateOf(true)
    var showUnknownMotion by mutableStateOf(false)
    var followPath by mutableStateOf(false)

    /** Chime from each star as it passes closest to the centre while the time machine runs. */
    var soundOn by mutableStateOf(true)

    /** The star the field is centred on ("stand here"); null = the Sun. */
    var viewFrom by mutableStateOf<Star?>(null)

    /** -1 = play backwards, 0 = stopped, +1 = play forwards. */
    var playDirection by mutableStateOf(0)

    /** Time slider position in [-1, 1] (cubic in years; see StarMath.yearsFromSlider). */
    var slider by mutableStateOf(0f)

    /** Years from now, rounded for the panels (updated a few times a second while playing). */
    var shownYears by mutableStateOf(0.0)
    var nearest by mutableStateOf<Nearest?>(Encounters.nearestAt(catalog.others, 0.0))
    var visibleCount by mutableStateOf(0)

    // ---- guided tour (the player is plain; what the panels show is Compose state)
    var tour: TourPlayer? = null
    var tourStep by mutableStateOf<TourStep?>(null)
    var tourIndex by mutableStateOf(0)
    var tourSize by mutableStateOf(0)
    var tourProgress by mutableStateOf(0f)

    // ---- animation (not Compose state)
    var yaw = 0.0
    var pitch = 0.30
    private var targetYaw: Double? = null
    private var targetPitch: Double? = null
    private var sliderPos = 0.0
    private var sliderTarget: Double? = null

    /** Seconds the slider takes to run from now to the end of the range at 1x. */
    val playSeconds = 40.0

    fun years(): Double = StarMath.yearsFromSlider(sliderPos)

    /** Largest range the catalogue fully covers around the current viewpoint (25 pc around the Sun). */
    fun maxRangePc(): Double = Viewpoint.coveredRangePc(viewFrom, catalog.rangePc).coerceIn(2.0, 25.0)

    /** Sets the range, never beyond what the catalogue covers around the viewpoint. */
    fun chooseRange(pc: Double) {
        rangePc = minOf(pc, maxRangePc())
    }

    /** Slider moved by the user. */
    fun setSliderFromUser(u: Float) {
        playDirection = 0
        sliderTarget = null
        sliderPos = u.toDouble().coerceIn(-1.0, 1.0)
        slider = sliderPos.toFloat()
    }

    /** Glides the time machine to [years] from now. */
    fun travelTo(years: Double) {
        playDirection = 0
        sliderTarget = StarMath.sliderFromYears(years)
    }

    fun now() = travelTo(0.0)

    fun play(direction: Int) {
        sliderTarget = null
        playDirection = direction.coerceIn(-1, 1)
    }

    fun userDrag(dx: Float, dy: Float) {
        autoSpin = false
        targetYaw = null
        targetPitch = null
        yaw += dx * DRAG_RAD_PER_UNIT
        pitch = (pitch - dy * DRAG_RAD_PER_UNIT).coerceIn(-1.4, 1.4)
    }

    /** Turns the field so the scene-frame point [p] (relative to the field's centre) faces the viewer. */
    fun facePoint(p: DoubleArray) {
        autoSpin = false
        val lon = kotlin.math.atan2(p[0], p[2])
        val horiz = kotlin.math.sqrt(p[0] * p[0] + p[2] * p[2])
        val lat = kotlin.math.atan2(p[1], horiz)
        targetYaw = -lon
        targetPitch = lat
    }

    /**
     * Advances animation by [dt] seconds. Returns true when the time slider moved by itself (playing or
     * gliding), which is when passing stars sound; a slider dragged by hand is not reported here.
     */
    fun tick(dt: Double): Boolean {
        if (autoSpin) yaw += SPIN_RAD_PER_S * dt
        targetYaw?.let { t ->
            yaw = StarMath.easeAngle(yaw, t, (dt * 3.0).coerceAtMost(1.0))
            if (yaw == t) targetYaw = null
        }
        targetPitch?.let { t ->
            pitch = StarMath.easeAngle(pitch, t, (dt * 3.0).coerceAtMost(1.0))
            if (pitch == t) targetPitch = null
        }
        val before = sliderPos
        if (playDirection != 0) {
            sliderPos = (sliderPos + playDirection * dt / playSeconds).coerceIn(-1.0, 1.0)
            if (sliderPos == 1.0 || sliderPos == -1.0) playDirection = 0
        }
        sliderTarget?.let { t ->
            val d = t - sliderPos
            sliderPos = if (kotlin.math.abs(d) < 1e-3) t else sliderPos + d * (dt * 2.5).coerceAtMost(1.0)
            if (sliderPos == t) sliderTarget = null
        }
        return sliderPos != before
    }

    /** Pushes the animated slider position into the Compose state the panels read (call a few times a second). */
    fun publish() {
        val y = years()
        if (slider != sliderPos.toFloat()) slider = sliderPos.toFloat()
        if (shownYears != y) {
            shownYears = y
            nearest = Encounters.nearestAt(catalog.others, y)
        }
        val p = tour?.progress()?.toFloat() ?: 0f
        if (tourProgress != p) tourProgress = p
    }

    companion object {
        const val SPIN_RAD_PER_S = 0.06

        /** Radians of turn per unit of SpatialDragValue.dragAmount (same feel as the globe app). */
        const val DRAG_RAD_PER_UNIT = 0.004

        val RANGES = listOf(5.0 to "5 pc", 10.0 to "10 pc", 25.0 to "25 pc")
    }
}
