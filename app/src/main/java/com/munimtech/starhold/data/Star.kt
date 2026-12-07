// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.data

import com.munimtech.starhold.astro.StarMath

/**
 * One star from the HYG catalogue. [pos] and [vel] are already in the scene frame (galactic plane horizontal),
 * in parsecs and parsecs per year, with the Sun at the origin.
 */
data class Star(
    val id: Int,
    val name: String,
    val spect: String,
    val distPc: Double,
    val mag: Double,
    val absMag: Double,
    val bv: Double,
    val pos: DoubleArray,
    val vel: DoubleArray,
    /** True when the catalogue has a radial velocity, so [vel] is the full 3D motion, not just across the sky. */
    val rvKnown: Boolean,
    val rvKmS: Double,
    val constellation: String,
    /** Other catalogue names, e.g. "HIP 70890 · Gl 551". */
    val ids: String,
) {
    val isSun: Boolean get() = id == 0 || distPc <= 1e-4

    override fun equals(other: Any?): Boolean = other is Star && other.id == id
    override fun hashCode(): Int = id
}

/** The stars within [rangePc] parsecs of the Sun, and the Sun itself if the catalogue lists it. */
class StarCatalog(val stars: List<Star>, val rangePc: Double, val source: String) {
    val sun: Star? = stars.firstOrNull { it.isSun }
    val others: List<Star> = stars.filter { !it.isSun }
    val withMotion: Int = others.count { it.rvKnown }

    fun byName(name: String): Star? {
        val q = name.trim()
        return others.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: others.firstOrNull { it.name.contains(q, ignoreCase = true) || it.ids.contains(q, ignoreCase = true) }
    }

    companion object {
        val EMPTY = StarCatalog(emptyList(), 0.0, "")
    }
}

/**
 * Parses HYG-format CSV (any column order, header row required, fields optionally quoted). Rows with a
 * missing or dubious distance (HYG marks those with 100000 pc) or beyond [maxDistPc] are skipped.
 */
object StarCsv {
    /** HYG's placeholder distance for missing or dubious parallaxes. */
    const val DUBIOUS_DIST_PC = 100_000.0

    fun parse(text: String, maxDistPc: Double = 25.0): List<Star> {
        val lines = text.lineSequence().filter { it.isNotBlank() }.iterator()
        if (!lines.hasNext()) return emptyList()
        val header = splitCsv(lines.next()).map { it.trim().lowercase() }
        fun col(n: String) = header.indexOf(n)
        val iId = col("id"); val iDist = col("dist")
        val iX = col("x"); val iY = col("y"); val iZ = col("z")
        if (iId < 0 || iDist < 0 || iX < 0 || iY < 0 || iZ < 0) return emptyList()
        val iVx = col("vx"); val iVy = col("vy"); val iVz = col("vz")
        val iRv = col("rv"); val iMag = col("mag"); val iAbs = col("absmag"); val iCi = col("ci")
        val iSpect = col("spect"); val iProper = col("proper"); val iBayer = col("bayer"); val iFlam = col("flam")
        val iCon = col("con"); val iGl = col("gl"); val iHip = col("hip"); val iHd = col("hd")

        val out = ArrayList<Star>()
        while (lines.hasNext()) {
            val f = splitCsv(lines.next())
            fun s(i: Int) = if (i >= 0 && i < f.size) f[i].trim() else ""
            fun d(i: Int) = s(i).toDoubleOrNull() ?: Double.NaN
            val id = s(iId).toIntOrNull() ?: continue
            val dist = d(iDist)
            if (dist.isNaN() || dist < 0.0 || dist >= DUBIOUS_DIST_PC || dist > maxDistPc) continue
            val eqPos = doubleArrayOf(d(iX), d(iY), d(iZ))
            if (eqPos.any { it.isNaN() }) continue
            val eqVel = doubleArrayOf(d(iVx), d(iVy), d(iVz)).map { if (it.isNaN()) 0.0 else it }.toDoubleArray()
            val rv = d(iRv)
            val con = s(iCon)
            val hip = s(iHip).takeIf { it.isNotEmpty() && it != "0" }
            val hd = s(iHd).takeIf { it.isNotEmpty() && it != "0" }
            val gl = s(iGl)
            val name = displayName(id, s(iProper), s(iBayer), s(iFlam), con, gl, hip, hd)
            val ids = listOfNotNull(hip?.let { "HIP $it" }, gl.ifEmpty { null }, hd?.let { "HD $it" })
                .filter { it != name }
                .joinToString(" · ")
            out += Star(
                id = id,
                name = name,
                spect = s(iSpect),
                distPc = dist,
                mag = d(iMag),
                absMag = d(iAbs),
                bv = d(iCi),
                pos = StarMath.equatorialToScene(eqPos),
                vel = StarMath.equatorialToScene(eqVel),
                rvKnown = !rv.isNaN() && rv != 0.0,
                rvKmS = if (rv.isNaN()) 0.0 else rv,
                constellation = con,
                ids = ids,
            )
        }
        return GaiaOverrides.apply(WhiteDwarfs.apply(out))
    }

    fun displayName(
        id: Int,
        proper: String,
        bayer: String,
        flam: String,
        con: String,
        gl: String,
        hip: String?,
        hd: String?,
    ): String = when {
        id == 0 || proper.equals("Sol", ignoreCase = true) -> "the Sun"
        proper.isNotEmpty() -> proper
        bayer.isNotEmpty() && con.isNotEmpty() -> "${greek(bayer)} $con"
        flam.isNotEmpty() && con.isNotEmpty() -> "$flam $con"
        gl.isNotEmpty() -> gl
        hip != null -> "HIP $hip"
        hd != null -> "HD $hd"
        else -> "HYG $id"
    }

    private val GREEK = mapOf(
        "alp" to "α", "bet" to "β", "gam" to "γ", "del" to "δ", "eps" to "ε", "zet" to "ζ", "eta" to "η",
        "the" to "θ", "iot" to "ι", "kap" to "κ", "lam" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "omi" to "ο", "pi" to "π", "rho" to "ρ", "sig" to "σ", "tau" to "τ", "ups" to "υ", "phi" to "φ",
        "chi" to "χ", "psi" to "ψ", "ome" to "ω",
    )

    /** "Alp" -> "α", "Alp-1" -> "α1", "Eps" -> "ε"; anything unknown is returned unchanged. */
    fun greek(bayer: String): String {
        val letters = bayer.takeWhile { it.isLetter() }
        val rest = bayer.drop(letters.length).filter { it.isDigit() }
        val g = GREEK[letters.lowercase()] ?: return bayer
        return g + rest
    }

    /** Splits one CSV line; handles quoted fields with commas and doubled quotes. */
    fun splitCsv(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"'); i++
                    } else {
                        quoted = false
                    }
                } else {
                    sb.append(c)
                }
            } else {
                when (c) {
                    '"' -> quoted = true
                    ',' -> { out += sb.toString(); sb.setLength(0) }
                    '\r' -> {}
                    else -> sb.append(c)
                }
            }
            i++
        }
        out += sb.toString()
        return out
    }
}
