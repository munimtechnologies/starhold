// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import com.munimtech.starhold.scene.RenderPlan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderPlanTest {
    @Test
    fun apparentMagnitudeFollowsTheDistanceModulus() {
        // At 10 pc apparent equals absolute; every factor of 10 in distance adds 5 magnitudes.
        assertEquals(4.83, RenderPlan.apparentMag(4.83, 10.0), 1e-9)
        assertEquals(5.0, RenderPlan.apparentMag(0.0, 100.0), 1e-9)
        assertEquals(-5.0, RenderPlan.apparentMag(0.0, 1.0), 1e-9)
        // α Centauri A (M_V about 4.38) from 1.34 pc looks about magnitude 0.0.
        assertEquals(0.0, RenderPlan.apparentMag(4.38, 1.34), 0.05)
        // Unknown absolute magnitude sorts last; a zero distance is clamped, not infinite.
        assertEquals(Double.POSITIVE_INFINITY, RenderPlan.apparentMag(Double.NaN, 3.0), 0.0)
        assertTrue(RenderPlan.apparentMag(5.0, 0.0).isFinite())
    }

    @Test
    fun picksOnlyShownStarsBrightestFirst() {
        val shown = booleanArrayOf(true, false, true, true, true)
        // Index 1 is the brightest but hidden; 2 and 4 tie, catalogue order breaks the tie.
        val mags = doubleArrayOf(9.0, -1.0, 3.5, 6.0, 3.5)
        assertArrayEquals(intArrayOf(2, 4, 3), RenderPlan.pickTargets(shown, mags, 3))
    }

    @Test
    fun unknownBrightnessComesLast() {
        val shown = BooleanArray(4) { true }
        val mags = doubleArrayOf(Double.NaN, 12.0, Double.POSITIVE_INFINITY, 2.0)
        assertArrayEquals(intArrayOf(3, 1, 0, 2), RenderPlan.pickTargets(shown, mags, 10))
    }

    @Test
    fun pickPoolNeverExceedsWhatIsShown() {
        val shown = booleanArrayOf(true, false, false)
        val mags = doubleArrayOf(5.0, 5.0, 5.0)
        assertArrayEquals(intArrayOf(0), RenderPlan.pickTargets(shown, mags, 10))
        assertEquals(0, RenderPlan.pickTargets(shown, mags, 0).size)
        assertEquals(0, RenderPlan.pickTargets(BooleanArray(0), DoubleArray(0), 5).size)
    }

    @Test
    fun instancingFitsTheDrawCallBudgetWhereEntitiesDoNot() {
        // A full 25 pc field holds a few thousand catalogued stars.
        val stars = 2000
        val entities = RenderPlan.entityMode(stars, pathShown = true)
        val batches = RenderPlan.instancedMode(stars, colourBatches = RenderPlan.COLOUR_BUCKETS, pathShown = true)
        assertFalse(entities.drawCalls <= RenderPlan.SHARED_SPACE_DRAW_CALL_BUDGET)
        assertTrue(batches.drawCalls <= RenderPlan.SHARED_SPACE_DRAW_CALL_BUDGET)
        assertEquals(RenderPlan.FIXED_DRAWS + RenderPlan.COLOUR_BUCKETS + 3, batches.drawCalls)
        assertEquals(RenderPlan.FIXED_COLLIDERS + RenderPlan.PICK_POOL, batches.colliders)
        assertTrue(batches.entities < entities.entities / 5)
        // Even with the decoration alone (no stars), v0.3 drew over 100 dots one entity at a time.
        assertTrue(RenderPlan.entityMode(0).drawCalls > 100)
        assertEquals(RenderPlan.FIXED_DRAWS + 2, RenderPlan.instancedMode(0, colourBatches = 0).drawCalls)
    }
}
