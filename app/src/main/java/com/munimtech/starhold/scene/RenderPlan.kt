// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.scene

import kotlin.math.log10

/**
 * Pure planning for how the star field is drawn (no PICO SDK types, so it is unit-tested on the JVM).
 *
 * Why: PICO's own guideline for shared-space apps (spatial-sdk-guideline, reference/performance-budgets.md in
 * github.com/Pico-Developer/PICO-Intelligent-Plugins, read 2026-12-02) budgets about 30 active entities and about
 * 80 draw calls per frame at 90 fps. Up to v0.3 Starhold drew one entity per star (every catalogued star within
 * 25 pc), each with its own collider and hover effect, plus one entity per dot of the galactic plane, the
 * pointer to the galactic centre and the selected star's path. From v0.4 those dots are GPU instances
 * (ModelComponent.meshInstances, MeshInstancesResource): one batch per star colour, one each for the plane, the
 * pointer and the path, and only a small pool of invisible tap targets follows the stars that look brightest
 * from the centre of the field.
 */
object RenderPlan {
    /** PICO's shared-space guideline: active entities per frame (practical guideline, not a hard limit). */
    const val SHARED_SPACE_ENTITY_BUDGET = 30

    /** PICO's shared-space guideline: draw calls per frame. */
    const val SHARED_SPACE_DRAW_CALL_BUDGET = 80

    /** Invisible tap targets that follow the stars on show, brightest-looking first. */
    const val PICK_POOL = 150

    /** Star colour buckets (one material, and one instanced batch, each). */
    const val COLOUR_BUCKETS = 20

    /** Dots of the galactic-plane ring, the galactic-centre pointer and the selected star's path. */
    const val PLANE_DOTS = 96
    const val CENTRE_DOTS = 7
    const val TRAIL_DOTS = 56

    /** Positional sound emitters reused round-robin (v0.5); at most 3 chimes sound in one frame. */
    const val SOUND_POOL = 8

    /**
     * The scene outside the dots: field root, star/trail/pick roots, the Sun, 3 light-year rings, the selection
     * halo, the floating label, the pedestal, the closest-approach marker (12) and the sound emitters (8) =
     * 20 entities. Of those the Sun, the rings, the halo, the label panel, the pedestal and the marker draw
     * (8), and the Sun and the pedestal have colliders (2).
     */
    const val FIXED_ENTITIES = 12 + SOUND_POOL
    const val FIXED_DRAWS = 8
    const val FIXED_COLLIDERS = 2

    /**
     * Apparent magnitude of a star of absolute magnitude [absMag] seen from [distPc] parsecs (no dust); unknown
     * absolute magnitude gives +infinity (never chosen before a star with a known one).
     */
    fun apparentMag(absMag: Double, distPc: Double): Double {
        if (absMag.isNaN()) return Double.POSITIVE_INFINITY
        return absMag + 5.0 * log10(distPc.coerceAtLeast(1e-3)) - 5.0
    }

    /**
     * The stars that get a tap target: only those on show, the brightest-looking (smallest apparent magnitude)
     * first, ties by catalogue order. At most [k]. NaN counts as unknown (last).
     */
    fun pickTargets(shown: BooleanArray, apparentMags: DoubleArray, k: Int): IntArray {
        if (k <= 0) return IntArray(0)
        val idx = ArrayList<Int>()
        for (i in shown.indices) if (shown[i] && i < apparentMags.size) idx += i
        fun key(i: Int): Double = apparentMags[i].let { if (it.isNaN()) Double.POSITIVE_INFINITY else it }
        idx.sortWith(compareBy<Int> { key(it) }.thenBy { it })
        val n = minOf(k, idx.size)
        return IntArray(n) { idx[it] }
    }

    /** Rough per-frame cost of one way of drawing the scene. */
    data class Cost(val entities: Int, val drawCalls: Int, val colliders: Int)

    /**
     * v0.3: one entity and one draw call per star on show (each with a collider), and per plane, pointer and
     * path dot ([pathShown] adds the path's dots).
     */
    fun entityMode(starsShown: Int, pathShown: Boolean = false): Cost {
        val decor = PLANE_DOTS + CENTRE_DOTS + if (pathShown) TRAIL_DOTS else 0
        return Cost(
            entities = FIXED_ENTITIES + starsShown + decor,
            drawCalls = FIXED_DRAWS + starsShown + decor,
            colliders = FIXED_COLLIDERS + starsShown,
        )
    }

    /**
     * v0.4: one entity and one draw call per non-empty star colour batch ([colourBatches]) and per decoration
     * batch (plane and pointer, plus the path when shown), plus the tap targets (entities with colliders,
     * nothing drawn).
     */
    fun instancedMode(starsShown: Int, colourBatches: Int, pathShown: Boolean = false, pickPool: Int = PICK_POOL): Cost {
        val decor = 2 + if (pathShown) 1 else 0
        val picks = minOf(pickPool, starsShown)
        return Cost(
            entities = FIXED_ENTITIES + colourBatches + decor + picks,
            drawCalls = FIXED_DRAWS + colourBatches + decor,
            colliders = FIXED_COLLIDERS + picks,
        )
    }
}
