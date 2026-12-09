// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.scene

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3

/**
 * The sky window (v0.6, experimental): instead of floating free in the room, the star field can sit behind a
 * framed pane, so you look *through* a window into the Sun's neighbourhood. Grow the field with two hands and
 * it fills the window and runs on past its edges, as the sky does.
 *
 * PICO Spatial SDK portals: the pane is a plane with a [PortalMaterial] and a [PortalComponent] whose target is
 * the [world] entity (marked with [PortalWorldComponent]); whatever hangs under [world] is drawn only through
 * the pane. The pane and the world are siblings, as the SDK requires. "Room" mode (the default) keeps the field
 * where it always was, under [room]; switching moves the field's root between [room] and [world], so nothing is
 * rebuilt and the switch can always be undone.
 *
 * Not yet checked on the PICO emulator: which way the plane faces (so the pane is double-sided), and whether
 * taps reach stars seen through it. Until it is, the switch says "experimental" and Room stays the default.
 */
class SkyWindow(private val field: Entity) {
    companion object {
        private const val TAG = "SkyWindow"

        /** The pane: a little wider than the field at its starting size (radius 0.27 m), in front of it. */
        const val WIDTH_M = 0.66f
        const val HEIGHT_M = 0.62f
        const val CORNER_M = 0.04f
        val PANE_CENTER = Vector3(0f, 0.05f, 0.31f)
    }

    /** Holds the field in Room mode. */
    val room = Entity().apply { setName("room-holder") }

    /** Holds the field in Window mode; drawn only through the pane. */
    val world = Entity().apply { setName("sky-world") }

    private var pane: ModelEntity? = null

    /** True while the field is behind the pane. Compose state, so switches and debug commands stay in step. */
    var on by mutableStateOf(false)
        private set

    /** Why the window could not be built or switched, if it failed; null otherwise. */
    var failure: String? = null
        private set

    init {
        room.addChild(field)
        try {
            world.components.set(PortalWorldComponent())
            val p = ModelEntity(MeshResource.createPlane(WIDTH_M, HEIGHT_M, CORNER_M), PortalMaterial())
            p.setName("sky-window")
            // targetEntity, enable, doubleSide, allowClipping, allowEntityCrossing
            p.components.set(PortalComponent(world, true, true, true, true))
            p.components.set(TransformComponent(PANE_CENTER, Quat(0f, 0f, 0f, 1f), Vector3(1f, 1f, 1f)))
            p.enabled = false
            pane = p
        } catch (e: Exception) {
            failure = e.toString()
            Log.w(TAG, "sky window unavailable", e)
        }
    }

    /** False when the SDK could not build the pane; the switch is then hidden. */
    val available: Boolean get() = pane != null

    /** Everything to add to the SpatialView content, in place of the field's root. */
    fun entities(): List<Entity> = listOfNotNull(room, world, pane)

    /** Puts the field behind the pane ([want] true) or back in the room. Returns the mode now in use. */
    fun setOn(want: Boolean): Boolean {
        val p = pane ?: return false
        if (want == on) return on
        try {
            field.setParent(if (want) world else room)
            p.enabled = want
            on = want
        } catch (e: Exception) {
            failure = e.toString()
            Log.w(TAG, "could not switch the sky window", e)
            field.setParent(room)
            p.enabled = false
            on = false
        }
        Log.i(TAG, "sky window ${if (on) "on" else "off"}")
        return on
    }
}
