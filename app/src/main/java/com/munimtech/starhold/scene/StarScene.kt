// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.scene

import android.content.Context
import android.net.Uri
import android.util.Log
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.audio.Tones
import com.munimtech.starhold.data.Star
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LookAtComponent
import com.pico.spatial.core.ecs.LookAtForwardDirection
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PolygonFillMode
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The 3D content of the volume: the viewpoint at the centre (the Sun, or another star the user stands at), one
 * glowing dot per nearby star (coloured by temperature, sized by luminosity), light-year rings, a ring of dots
 * marking the Milky Way's plane, a short line of dots pointing to the galactic centre, a selection halo with a
 * floating label, the selected star's straight-line path through time with its closest point to the centre,
 * a small pool of positional sound emitters (a star chimes from its own place as it passes closest), and a
 * pedestal the user grabs to turn the field. Every method must run on the main thread.
 *
 * Two ways to draw the dots (see [RenderPlan]): GPU instances, one batch per star colour plus one each for the
 * plane, the pointer and the path, with a small pool of invisible tap targets on the brightest-looking stars
 * (the default from v0.4); or one entity per dot, each star with its own collider (v0.3 and earlier). If
 * instancing fails at runtime the scene falls back to entities by itself; `adb ... --es cmd render --es arg
 * entities|instanced` switches by hand for comparison with `pico-cli perf`.
 */
class StarScene {
    companion object {
        private const val TAG = "StarScene"

        /** Radius (metres) of the field at the current range. */
        const val FIELD_RADIUS = 0.27f
        val FIELD_CENTER = Vector3(0f, 0.05f, 0f)
        private const val STAR_PREFIX = "s:"
        private const val SUN_NAME = "sun"
        private const val PICK_FREE = "pick-free"

        /** Draw the dots as GPU instances; false = one entity per dot, as up to v0.3. */
        const val PREFER_INSTANCED = true

        /** Radius of the shared unit dot mesh (1 mm); every instance is scaled up from it. */
        private const val UNIT_R = 0.001f

        private const val PLANE_DOT_R = 0.0016f
        private const val TRAIL_DOT_R = 0.0017f

        /** Tap targets are re-chosen at most this often (the time machine changes the sky every frame). */
        private const val PICK_REFRESH_NS = 400_000_000L

        private val NO_TURN = Quat(0f, 0f, 0f, 1f)

        fun isStar(e: Entity): Boolean {
            val n = e.getName()
            return n.startsWith(STAR_PREFIX) || n == SUN_NAME
        }
    }

    /** Turning, scalable root: everything in the field hangs under it. */
    val root = Entity().apply { setName("field-root") }

    /** v0.6 sky window: holds [root] in the room or behind a portal pane; FieldScreen adds sky.entities(). */
    val sky: SkyWindow by lazy { SkyWindow(root) }
    private val starRoot = Entity().apply { setName("star-root") }
    private val trailRoot = Entity().apply { setName("trail-root") }
    private val pickRoot = Entity().apply { setName("pick-root") }

    private val meshCache = HashMap<Int, MeshResource>()
    private val shapeCache = HashMap<Int, ShapeResource>()
    private val physics = PhysicsMaterialResource()
    private val colourMaterials = HashMap<Int, PhysicallyBasedMaterial>()
    private var unitMeshOrNull: MeshResource? = null

    /** True while the dots are drawn as GPU instances. */
    var instanced = PREFER_INSTANCED
        private set

    private val planeMat: PhysicallyBasedMaterial = fade(Color4(0.75f, 0.80f, 1.0f, 1f), 0.45f)
    private val centreMat: PhysicallyBasedMaterial = glow(1.0f, 0.78f, 0.55f)
    private val trailMat: PhysicallyBasedMaterial = fade(Color4(1f, 1f, 1f, 1f), 0.7f)

    private val sun: ModelEntity
    private val rings = ArrayList<ModelEntity>()
    private val closestDot: ModelEntity
    private val halo: ModelEntity
    val pedestal: ModelEntity

    private val label = Entity().apply { setName("label") }
    private var labelAttached = false

    private val emitters = ArrayList<Entity>()
    private val tones = arrayOfNulls<AudioResource>(Tones.BANDS)
    private var nextEmitter = 0
    private var soundReady = false

    /** One dot layer per star colour bucket, and the three decoration layers; rebuilt when the mode changes. */
    private val starLayers = HashMap<Int, DotLayer>()
    private var planeLayer: DotLayer? = null
    private var centreLayer: DotLayer? = null
    private var trailLayer: DotLayer? = null

    private var stars: List<Star> = emptyList()
    private var bucket = IntArray(0)
    private var radius = FloatArray(0)

    /** The layer (colour bucket) each star is drawn in now, -1 when it is not on show. */
    private var slot = IntArray(0)
    private var shown = BooleanArray(0)

    /** Apparent magnitude of each star seen from the centre of the field at the time shown (+inf when hidden). */
    private var appMag = DoubleArray(0)

    private val pickers = ArrayList<Entity>()
    private val pickerKeys = ArrayList<Int>()
    private val pickerStar = ArrayList<Int>()
    private var pickDirty = false
    private var lastPickNs = 0L

    private var rangePc = 25.0
    private var years = 0.0
    private var showUnknownMotion = false
    private var fieldScale = 1f
    private var yaw = 0.0
    private var pitch = 0.0

    /** The star the field is centred on; null = the Sun. */
    private var viewFrom: Star? = null
    private var sunShown = true

    var selected: Star? = null
        private set
    private var trailFor: Star? = null

    /** Number of stars on show (the Sun not counted). */
    var visibleCount = 0
        private set

    init {
        place(root, FIELD_CENTER)
        root.addChild(starRoot)
        root.addChild(trailRoot)
        root.addChild(pickRoot)
        trailRoot.enabled = false

        sun = ModelEntity(MeshResource.createSphere(0.0075f), glow(1.0f, 0.86f, 0.45f))
        sun.setName(SUN_NAME)
        sun.components.set(CollisionComponent(collisionShape = listOf(ShapeResource.createSphere(0.014f)), physicsMaterial = physics))
        sun.components.set(InteractableComponent())
        sun.components.set(HoverEffectComponent())
        root.addChild(sun)

        repeat(3) { i ->
            val r = ModelEntity(MeshResource.createSphere(1f), wire(Color4(0.55f, 0.70f, 1.0f, 1f), 0.10f + 0.04f * i))
            r.setName("ring:$i")
            root.addChild(r)
            rings += r
        }

        closestDot = ModelEntity(MeshResource.createSphere(0.0045f), glow(1.0f, 0.35f, 0.65f))
        closestDot.setName("closest")
        trailRoot.addChild(closestDot)

        halo = ModelEntity(MeshResource.createSphere(1f), wire(Color4(1f, 1f, 1f, 1f), 0.9f))
        halo.setName("halo")
        halo.enabled = false
        root.addChild(halo)

        label.enabled = false
        root.addChild(label)

        // Sound emitters: plain entities under the turning root, moved to a star's place just before it chimes.
        repeat(RenderPlan.SOUND_POOL) { i ->
            val e = Entity()
            e.setName("sound:$i")
            root.addChild(e)
            emitters += e
        }

        val stand = PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(0.14f, 0.15f, 0.19f, 1f))
            setRoughness(0.6f)
            setMetallic(0.3f)
        }
        pedestal = ModelEntity(MeshResource.createCylinder(height = 0.03f, radius = 0.16f), stand)
        pedestal.setName("pedestal")
        place(pedestal, Vector3(FIELD_CENTER.x, FIELD_CENTER.y - FIELD_RADIUS - 0.07f, FIELD_CENTER.z))
        pedestal.components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createBox(Vector3(0.32f, 0.05f, 0.32f))),
                physicsMaterial = physics,
            )
        )
        pedestal.components.set(InteractableComponent())
        pedestal.components.set(HoverEffectComponent())

        layoutRings()
        guarded("first build") { rebuildLayers() }
    }

    // ---------------------------------------------------------------- the two ways to draw dots

    /** Entity fallback for a [DotLayer]: one ModelEntity per dot, sized by its own mesh (as up to v0.3). */
    private inner class EntityDots(
        private val material: PhysicallyBasedMaterial,
        private val parent: Entity,
        /** Stars: each dot gets a collider, an interactable and the system hover effect. */
        private val pickable: Boolean,
    ) : DotLayer {
        private val entities = HashMap<String, ModelEntity>()
        private val keys = HashMap<String, Int>()
        private val on = HashSet<String>()

        override val size: Int get() = on.size

        override fun put(id: String, position: Vector3, radius: Float) {
            val key = sizeKey(radius)
            val old = entities[id]
            val e: ModelEntity = if (old != null && keys[id] == key) {
                old
            } else {
                old?.destroy()
                val m = ModelEntity(meshFor(key), material)
                m.setName(id)
                if (pickable) {
                    m.components.set(CollisionComponent(collisionShape = listOf(shapeFor(key)), physicsMaterial = physics))
                    m.components.set(InteractableComponent())
                    // System hover highlight: the star the user looks at (eye tracking) or points at lights up.
                    m.components.set(HoverEffectComponent())
                }
                parent.addChild(m)
                entities[id] = m
                keys[id] = key
                m
            }
            place(e, position)
            if (!e.selfEnabled) e.enabled = true
            on += id
        }

        override fun remove(id: String) {
            entities[id]?.let { if (it.selfEnabled) it.enabled = false }
            on -= id
        }

        override fun clear() {
            entities.values.forEach { it.enabled = false }
            on.clear()
        }

        override fun destroy() {
            entities.values.forEach { it.destroy() }
            entities.clear()
            keys.clear()
            on.clear()
        }
    }

    private fun newLayer(name: String, material: PhysicallyBasedMaterial, parent: Entity, pickable: Boolean): DotLayer =
        if (instanced) InstancedDots(name, unitMesh(), UNIT_R, material, parent) else EntityDots(material, parent, pickable)

    private fun unitMesh(): MeshResource =
        unitMeshOrNull ?: MeshResource.createSphere(UNIT_R).also { unitMeshOrNull = it }

    private fun sizeKey(r: Float): Int = (r * 20000f).roundToInt().coerceAtLeast(1)

    private fun meshFor(key: Int): MeshResource = meshCache.getOrPut(key) { MeshResource.createSphere(key / 20000f) }

    /** Colliders are larger than the dots so dim red dwarfs are easy to point at. */
    private fun shapeFor(key: Int): ShapeResource =
        shapeCache.getOrPut(key) { ShapeResource.createSphere(key / 20000f * 1.6f + 0.004f) }

    private fun starLayer(b: Int): DotLayer = starLayers.getOrPut(b) { newLayer("stars-$b", materialFor(b), starRoot, pickable = true) }

    private fun starId(i: Int): String = STAR_PREFIX + i

    /** Removes every dot layer (whatever mode built it); a broken instanced batch is hidden and left alone. */
    private fun teardownLayers() {
        val all = starLayers.values.toList() + listOfNotNull(planeLayer, centreLayer, trailLayer)
        for (l in all) {
            try {
                l.destroy()
            } catch (t: Throwable) {
                Log.w(TAG, "could not remove a dot layer", t)
                try {
                    (l as? InstancedDots)?.entity?.enabled = false
                } catch (t2: Throwable) {
                    Log.w(TAG, "could not hide a broken batch", t2)
                }
            }
        }
        starLayers.clear()
        planeLayer = null
        centreLayer = null
        trailLayer = null
        slot.fill(-1)
        hidePickers()
    }

    /** Builds every dot layer in the current mode and places all dots. */
    private fun rebuildLayers() {
        teardownLayers()
        val plane = newLayer("plane", planeMat, root, pickable = false).also { planeLayer = it }
        // The galactic plane: a horizontal ring of faint dots at the edge of the field.
        for (i in 0 until RenderPlan.PLANE_DOTS) {
            val a = 2 * PI * i / RenderPlan.PLANE_DOTS
            plane.put(
                "plane:$i",
                Vector3((FIELD_RADIUS * 1.04f * sin(a)).toFloat(), 0f, (FIELD_RADIUS * 1.04f * cos(a)).toFloat()),
                PLANE_DOT_R,
            )
        }
        // A short dotted pointer outside the field towards the centre of the Milky Way (scene -Z).
        val centre = newLayer("centre", centreMat, root, pickable = false).also { centreLayer = it }
        for (i in 0 until RenderPlan.CENTRE_DOTS) {
            centre.put("centre:$i", Vector3(0f, 0f, -(FIELD_RADIUS * (1.10f + 0.035f * i))), 0.0022f + 0.0006f * i)
        }
        trailLayer = newLayer("trail", trailMat, trailRoot, pickable = false)
        refresh()
        layoutTrail()
        pickDirty = true
    }

    /**
     * Runs [block]; if it fails while drawing GPU instances, switches to one entity per dot for good and
     * rebuilds. A failure in entity mode is passed on, as in v0.3.
     */
    private fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            if (!instanced) throw t
            Log.w(TAG, "GPU instancing failed ($what); drawing one entity per star", t)
            instanced = false
            rebuildLayers()
        }
    }

    /** Switches between GPU instances and one entity per dot (debug command `render`). Returns the mode now in use. */
    fun setInstanced(on: Boolean): Boolean {
        if (on == instanced) return instanced
        teardownLayers()
        instanced = on
        guarded("switch") { rebuildLayers() }
        Log.i(TAG, "render mode: ${renderSummary()}")
        return instanced
    }

    /** One line on how the scene is drawn now, for the side panel and the test log. */
    fun renderSummary(): String {
        return if (instanced) {
            val colour = starLayers.values.count { it.size > 0 }
            val decor = listOfNotNull(planeLayer, centreLayer).count { it.size > 0 } +
                if (trailFor != null && (trailLayer?.size ?: 0) > 0) 1 else 0
            "GPU instances: $visibleCount stars in $colour colour batches, $decor other batches, " +
                "${pickers.count { it.selfEnabled }} tap targets"
        } else {
            "one entity per dot: $visibleCount stars"
        }
    }

    // ---------------------------------------------------------------- building

    fun setStars(list: List<Star>) {
        hidePickers()
        for (l in starLayers.values) {
            try {
                l.destroy()
            } catch (t: Throwable) {
                Log.w(TAG, "could not remove a star layer", t)
            }
        }
        starLayers.clear()
        stars = list.filter { !it.isSun }
        val n = stars.size
        bucket = IntArray(n) { StarMath.colourBucket(StarMath.temperatureFromBv(stars[it].bv), RenderPlan.COLOUR_BUCKETS) }
        radius = FloatArray(n) { StarMath.dotRadiusMetres(stars[it].absMag).toFloat() }
        slot = IntArray(n) { -1 }
        shown = BooleanArray(n)
        appMag = DoubleArray(n) { Double.POSITIVE_INFINITY }
        guarded("stars") { refresh() }
    }

    private fun materialFor(bucket: Int): PhysicallyBasedMaterial =
        colourMaterials.getOrPut(bucket) {
            val c = StarMath.rgbFromTemperature(StarMath.bucketTemperature(bucket, RenderPlan.COLOUR_BUCKETS))
            PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(c[0], c[1], c[2], 1f))
                setEmissiveColor(Color4(c[0] * 0.9f, c[1] * 0.9f, c[2] * 0.9f, 1f))
                setRoughness(0.5f)
                setMetallic(0f)
            }
        }

    private fun glow(r: Float, g: Float, b: Float): PhysicallyBasedMaterial =
        PhysicallyBasedMaterial.create().apply {
            setBaseColor(Color4(r, g, b, 1f))
            setEmissiveColor(Color4(r, g, b, 1f))
            setRoughness(0.4f)
            setMetallic(0f)
        }

    /** Translucent solid; needs a blending mode other than the default OPAQUE for opacity to apply. */
    private fun fade(color: Color4, opacity: Float): PhysicallyBasedMaterial =
        PhysicallyBasedMaterial.create(BlendingMode.FADE).apply {
            setBaseColor(color)
            setEmissiveColor(color)
            setOpacity(opacity)
        }

    /** See-through wireframe. */
    private fun wire(color: Color4, opacity: Float): PhysicallyBasedMaterial =
        PhysicallyBasedMaterial.create(BlendingMode.FADE).apply {
            setBaseColor(color)
            setEmissiveColor(color)
            setOpacity(opacity)
            setPolygonFillMode(PolygonFillMode.LINE)
        }

    // ---------------------------------------------------------------- sound

    /**
     * Writes the synthesised star chimes (one per temperature band) to the cache and loads them as audio
     * resources. Any failure (missing codec, emulator without audio) just leaves the time machine silent.
     */
    fun loadSound(context: Context) {
        try {
            val dir = File(context.cacheDir, "tones").apply { mkdirs() }
            for (b in 0 until Tones.BANDS) {
                val f = File(dir, "star_$b.wav")
                if (!f.exists() || f.length() <= 44L) f.writeBytes(Tones.wav(Tones.pluck(Tones.bandHz(b))))
                tones[b] = AudioResource.load("star-band-$b", Uri.fromFile(f), context)
            }
            soundReady = true
        } catch (t: Throwable) {
            Log.w(TAG, "star chimes unavailable", t)
            soundReady = false
        }
    }

    /** True when the chimes loaded and nothing has failed since. */
    val soundAvailable: Boolean get() = soundReady

    /**
     * Rings [s]'s chime from where it is in the field right now (spatial audio): pitch from its temperature,
     * volume from how close its pass is ([distPc]).
     */
    fun playStar(s: Star, distPc: Double) {
        if (!soundReady) return
        val res = tones[Tones.band(StarMath.temperatureFromBv(s.bv))] ?: return
        try {
            val e = emitters[nextEmitter]
            nextEmitter = (nextEmitter + 1) % emitters.size
            e.components.set(ObjectAudioComponent(volume = Tones.volume(distPc)))
            place(e, vec(Viewpoint.relativePosition(s, viewFrom, years), metresPerPc()))
            e.playAudio(res)
        } catch (t: Throwable) {
            Log.w(TAG, "could not play a star chime; muting", t)
            soundReady = false
        }
    }

    // ---------------------------------------------------------------- tap targets (instanced mode)

    /** Call once per UI frame: re-chooses which stars carry the tap targets when the sky has changed (throttled). */
    fun frame() {
        if (!instanced || !pickDirty) return
        val now = System.nanoTime()
        if (now - lastPickNs < PICK_REFRESH_NS) return
        lastPickNs = now
        pickDirty = false
        try {
            choosePicks()
        } catch (t: Throwable) {
            Log.w(TAG, "could not place tap targets", t)
        }
    }

    /** Puts the pool of invisible colliders on the stars on show that look brightest from the centre. */
    private fun choosePicks() {
        val chosen = RenderPlan.pickTargets(shown, appMag, RenderPlan.PICK_POOL)
        while (pickers.size < chosen.size) {
            val e = Entity()
            e.setName(PICK_FREE)
            e.components.set(CollisionComponent(collisionShape = listOf(shapeFor(1)), physicsMaterial = physics))
            e.components.set(InteractableComponent())
            e.components.set(HoverEffectComponent())
            place(e, Vector3(0f, 0f, 0f))
            pickRoot.addChild(e)
            pickers += e
            pickerKeys += 1
            pickerStar += -1
        }
        for (k in pickers.indices) {
            val e = pickers[k]
            if (k < chosen.size) {
                val i = chosen[k]
                e.setName(starId(i))
                val key = sizeKey(radius[i])
                if (pickerKeys[k] != key) {
                    e.components.set(CollisionComponent(collisionShape = listOf(shapeFor(key)), physicsMaterial = physics))
                    pickerKeys[k] = key
                }
                pickerStar[k] = i
            } else {
                pickerStar[k] = -1
                if (e.selfEnabled) {
                    e.setName(PICK_FREE)
                    e.enabled = false
                }
            }
        }
        placePicks()
    }

    /** Keeps each tap target on its star as the stars move (cheap; the choice itself is throttled). */
    private fun placePicks() {
        if (!instanced || pickers.isEmpty()) return
        val k = metresPerPc()
        for (j in pickers.indices) {
            val i = pickerStar[j]
            val e = pickers[j]
            if (i >= 0 && i < stars.size && shown[i]) {
                place(e, vec(Viewpoint.relativePosition(stars[i], viewFrom, years), k))
                if (!e.selfEnabled) e.enabled = true
            } else if (e.selfEnabled) {
                e.setName(PICK_FREE)
                e.enabled = false
            }
        }
    }

    private fun hidePickers() {
        for (j in pickers.indices) {
            pickerStar[j] = -1
            pickers[j].setName(PICK_FREE)
            pickers[j].enabled = false
        }
        pickDirty = true
    }

    // ---------------------------------------------------------------- floating label

    /** Gives the label its 2D panel (built by the UI) and makes it face the viewer; failures leave no label. */
    fun attachLabel(panel: AttachmentPanelComponent) {
        try {
            label.components.set(panel)
            label.components.set(
                LookAtComponent().apply {
                    setViewerAsTarget()
                    alignLocalUpToWorldUp = true
                    lookAtForwardDirection = LookAtForwardDirection.POSITIVE_Z
                }
            )
            labelAttached = true
            showSelection()
        } catch (t: Throwable) {
            Log.w(TAG, "floating label unavailable", t)
            labelAttached = false
        }
    }

    // ---------------------------------------------------------------- view state

    private fun metresPerPc(): Double = FIELD_RADIUS / rangePc

    fun setRange(pc: Double) {
        rangePc = pc.coerceIn(2.0, 25.0)
        layoutRings()
        guarded("range") {
            layoutTrail()
            refresh()
        }
    }

    fun setYears(t: Double) {
        years = t.coerceIn(-StarMath.MAX_YEARS, StarMath.MAX_YEARS)
        guarded("time") { refresh() }
    }

    fun setShowUnknownMotion(on: Boolean) {
        showUnknownMotion = on
        guarded("unknown motion") { refresh() }
    }

    /**
     * Centres the field on [o] ("stand at this star"), or on the Sun again for null. Every star, the Sun, the
     * selection and the path are then drawn relative to [o], moving with it through time.
     */
    fun setViewpoint(o: Star?) {
        viewFrom = o
        guarded("viewpoint") {
            layoutTrail()
            refresh()
        }
    }

    fun setRotation(yaw: Double, pitch: Double) {
        this.yaw = yaw
        this.pitch = pitch
        placeRoot()
    }

    /** Two-hand pinch scale of the whole field, clamped to a sensible range. */
    fun setFieldScale(s: Float) {
        fieldScale = s.coerceIn(0.5f, 1.8f)
        placeRoot()
    }

    fun currentScale(): Float = fieldScale

    private fun placeRoot() {
        val q = StarMath.quaternion(yaw, pitch)
        place(root, FIELD_CENTER, scale = fieldScale, rotation = Quat(q[0].toFloat(), q[1].toFloat(), q[2].toFloat(), q[3].toFloat()))
    }

    private fun layoutRings() {
        val radii = StarMath.ringsLy(rangePc)
        rings.forEachIndexed { i, r ->
            val ly = radii.getOrNull(i)
            r.enabled = ly != null
            if (ly != null) place(r, Vector3(0f, 0f, 0f), scale = (ly / StarMath.LY_PER_PC * metresPerPc()).toFloat())
        }
    }

    /**
     * Moves every star (and the Sun) to where it is [years] from now, seen from the viewpoint, shows those in
     * range and hides the rest. In instanced mode a star moves between nothing and its colour batch.
     */
    private fun refresh() {
        val k = metresPerPc()
        val moving = abs(years) >= 1.0
        val o = viewFrom
        var count = 0
        for (i in stars.indices) {
            val s = stars[i]
            val p = Viewpoint.relativePosition(s, o, years)
            val d = StarMath.norm(p)
            val vis = d <= rangePc && (!moving || s.rvKnown || showUnknownMotion)
            val want = if (vis) bucket[i] else -1
            val have = slot[i]
            if (have >= 0 && have != want) starLayers[have]?.remove(starId(i))
            if (want >= 0) {
                starLayer(want).put(starId(i), vec(p, k), radius[i])
                count++
            }
            slot[i] = want
            shown[i] = vis
            appMag[i] = if (vis) RenderPlan.apparentMag(s.absMag, d) else Double.POSITIVE_INFINITY
        }
        // The Sun: at the centre, or out among the others when the user stands at another star.
        val sp = Viewpoint.sunPosition(o, years)
        val sunIn = StarMath.norm(sp) <= rangePc
        if (sunIn) place(sun, vec(sp, k))
        if (sunIn != sunShown) {
            sun.enabled = sunIn
            sunShown = sunIn
        }
        visibleCount = count
        pickDirty = true
        placePicks()
        showSelection()
    }

    private fun vec(p: DoubleArray, k: Double) = Vector3((p[0] * k).toFloat(), (p[1] * k).toFloat(), (p[2] * k).toFloat())

    // ---------------------------------------------------------------- selection and paths

    /** Resolves a tapped entity (a star dot in entity mode, a tap target in instanced mode) to its star. */
    fun starOf(e: Entity): Star? {
        val n = e.getName()
        if (n == SUN_NAME) return null
        if (!n.startsWith(STAR_PREFIX)) return null
        return n.substringAfter(':', "").toIntOrNull()?.let { stars.getOrNull(it) }
    }

    fun isSunEntity(e: Entity): Boolean = e.getName() == SUN_NAME

    fun select(s: Star?) {
        selected = s
        showSelection()
    }

    fun clearSelection() {
        selected = null
        halo.enabled = false
        label.enabled = false
        showTrail(null)
    }

    private fun showSelection() {
        val s = selected
        if (s == null) {
            halo.enabled = false
            label.enabled = false
            return
        }
        val k = metresPerPc()
        val p = Viewpoint.relativePosition(s, viewFrom, if (s.rvKnown || showUnknownMotion) years else 0.0)
        val pos = vec(p, k)
        val r = StarMath.dotRadiusMetres(s.absMag).toFloat()
        place(halo, pos, scale = r * 2.6f + 0.006f)
        halo.enabled = true
        if (labelAttached) {
            place(label, Vector3(pos.x, pos.y + 0.045f, pos.z))
            label.enabled = true
        }
    }

    /** Draws [s]'s straight-line path through the time machine's range and marks its closest point to the centre. */
    fun showTrail(s: Star?) {
        trailFor = s
        trailRoot.enabled = s != null
        guarded("path") { layoutTrail() }
    }

    private fun layoutTrail() {
        val s = trailFor ?: return
        val layer = trailLayer ?: return
        val k = metresPerPc()
        // Relative to the viewpoint, the path is still a straight line: start p0, velocity v.
        val p0 = Viewpoint.relativePosition(s, viewFrom, 0.0)
        val v = Viewpoint.relativeVelocity(s, viewFrom)
        val a = StarMath.closestApproach(p0, v)
        val times = StarMath.trailTimes(a.years, RenderPlan.TRAIL_DOTS)
        for (i in 0 until RenderPlan.TRAIL_DOTS) {
            val p = StarMath.positionAt(p0, v, times[i])
            if (StarMath.norm(p) <= rangePc * 1.15) layer.put("trail:$i", vec(p, k), TRAIL_DOT_R) else layer.remove("trail:$i")
        }
        val c = StarMath.positionAt(p0, v, a.years)
        closestDot.enabled = a.distPc <= rangePc
        place(closestDot, vec(c, k))
    }

    private fun place(e: Entity, position: Vector3, scale: Float = 1f, rotation: Quat? = null) {
        val s = Vector3(scale, scale, scale)
        val t = e.components[TransformComponent::class.java]
        if (t != null) {
            t.setPosition(position)
            t.setScaleVector(s)
            if (rotation != null) t.setQuaternion(rotation)
        } else {
            e.components.set(TransformComponent(position, rotation ?: NO_TURN, s))
        }
    }
}
