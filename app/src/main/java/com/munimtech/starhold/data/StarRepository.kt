// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.data

import android.content.Context
import android.util.Log

/** Loads the star catalogue bundled with the app (works offline). */
object StarRepository {
    private const val TAG = "StarRepository"

    /** Every HYG star within 25 pc, cut from the HYG database at build time by ci/HygSubset.java. */
    const val BUNDLED_ASSET = "hyg_25pc.csv"
    const val RANGE_PC = 25.0

    fun loadBundled(context: Context): StarCatalog =
        try {
            val text = context.assets.open(BUNDLED_ASSET).bufferedReader().use { it.readText() }
            StarCatalog(StarCsv.parse(text, RANGE_PC), RANGE_PC, "HYG database v4 (CC BY-SA 4.0)")
        } catch (e: Exception) {
            Log.e(TAG, "bundled star catalogue missing or unreadable", e)
            StarCatalog.EMPTY
        }
}
