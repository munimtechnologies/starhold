// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.munimtech.starhold.ui.EncounterStore
import com.munimtech.starhold.ui.EncounterWindow
import com.munimtech.starhold.ui.FieldScreen
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize

/** Size of the star volume; must match pico.spatial.windowcontainer.defaultsize in AndroidManifest.xml. */
private val VOLUME_SIZE = 1400.dp

/**
 * Two WindowContainers: the star volume (the default one, configured in AndroidManifest.xml) and a planar
 * "Close encounters" window that the volume opens on demand and the user can place beside it.
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme {
                FieldScreen(Modifier.windowConstraints(width = VOLUME_SIZE, height = VOLUME_SIZE, depth = VOLUME_SIZE))
            }
        }

        WindowContainer(
            id = EncounterStore.WINDOW_ID,
            form = Form.Planar,
            defaultSize = WindowContainerSize(width = 980.dp, height = 1100.dp),
            enableMaterialBackground = true,
        ) {
            PicoTheme {
                EncounterWindow(Modifier.windowConstraints(minWidth = 980.dp, minHeight = 1100.dp))
            }
        }
    }
