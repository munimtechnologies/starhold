// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.munimtech.starhold.astro.Encounter
import com.munimtech.starhold.data.Star

/**
 * State shared between the star volume and the separate "Close encounters" window. Both WindowContainers run
 * in the same process and compose on the main thread, so plain Compose state is enough.
 */
object EncounterStore {
    /** WindowContainer id of the encounters window (declared in Main.kt). */
    const val WINDOW_ID = "encounters"

    /** Closest straight-line passes by the Sun, nearest first (computed once by the volume). */
    var encounters by mutableStateOf<List<Encounter>>(emptyList())

    /** The star selected in the volume, plotted in the window. */
    var selected by mutableStateOf<Star?>(null)

    /** Years from now the time machine shows; the window marks it on its plot. */
    var years by mutableStateOf(0.0)

    /** A star the window asks the volume to show at its closest approach; [requestToken] changes each time. */
    var requested by mutableStateOf<Star?>(null)
    var requestToken by mutableStateOf(0)

    fun request(s: Star) {
        requested = s
        requestToken++
    }
}
