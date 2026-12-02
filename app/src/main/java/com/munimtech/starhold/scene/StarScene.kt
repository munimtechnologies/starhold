// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.scene

import android.util.Log
import com.munimtech.starhold.astro.StarMath
import com.munimtech.starhold.astro.Viewpoint
import com.munimtech.starhold.data.Star
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LookAtComponent
import com.pico.spatial.core.ecs.LookAtForwardDirection
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PolygonFillMode
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The 3D content of the volume: the viewpoint at the centre (the Sun, or another star the user stands at), one
 * glowing dot per nearby star (coloured by temperature, sized by luminosity), light-year rings, a ring of dots
 * marking the Milky Way's plane, a short line of dots pointing to the galactic centre, a selection halo with a
 * floating label, the selected star's straight-line path through time with its closest point to the centre,
 * and a pedestal the user grabs to turn the field. Every method must run on the main thread.
 */
class StarScene {
    companion object {
        private const val TAG = "StarScene"

        /** Radius (metres) of the field at the current range. */
        const val FIELD_RADIUS = 0.27f
        val FIELD_CENTER = Vector3(0f, 0.05f, 0f)
        private const val STAR_PREFIX = "s:"
        private const val SUN_NAME = "sun"
        private const val COLOUR_BUCKETS = 20
        private const val PLANE_DOTS = 96
        private const val CENTRE_DOTS = 7
        private const val TRAIL_DOTS = 56

        fun isStar(e: Entity): Boolean {
            val n = e.getName()
            return n.startsWith(STAR_PREFIX) || n == SUN_NAME
        }
    }

    /** Turning, scalable root: everything in the field hangs under it. */
    val root = Entity().apply { setName("field-root") }
    private val starRoot = Entity().apply { setName("star-root") }
    private val trailRoot = Entity().apply { setName("trail-root") }

    private val meshCache = HashMap<Int, MeshResource>()
    private val shapeCache = HashMap<Int, ShapeResource>()
    private val physics = PhysicsMaterialResource()
    private val colourMaterials = HashMap<Int, PhysicallyBasedMaterial>()

    private val sun: ModelEntity
    private val rings = ArrayList<ModelEntity>()
    private val planeDots = ArrayList<ModelEntity>()
    private val centreDots = ArrayList<ModelEntity>()
    private val trailDots = ArrayList<ModelEntity>()
    private val closestDot: ModelEntity
    private val halo: ModelEntity
    val pedestal: ModelEntity

    private val label = Entity().apply { setName("label") }
    private var labelAttached = false

    private var stars: List<Star> = emptyList()
    private val markers = ArrayList<ModelEntity>()
    private var shown = BooleanArray(0)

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

    /** Bumped whenever the visible set may have changed. */
    var visibleCount = 0
        private set

    init {
        place(root, FIELD_CENTER)
        root.addChild(starRoot)
        root.addChild(trailRoot)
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

        // The galactic plane: a horizontal ring of faint dots at the edge of the field.
        val planeMesh = MeshResource.createSphere(0.0016f)
        val planeMat = fade(Color4(0.75f, 0.80f, 1.0f, 1f), 0.45f)
        repeat(PLANE_DOTS) { i ->
            val a = 2 * PI * i / PLANE_DOTS
            val d = ModelEntity(planeMesh, planeMat)
            d.setName("plane:$i")
            place(d, Vector3((FIELD_RADIUS * 1.04f * sin(a)).toFloat(), 0f, (FIELD_RADIUS * 1.04f * cos(a)).toFloat()))
            root.addChild(d)
            planeDots += d
        }

        // A short dotted pointer outside the field towards the centre of the Milky Way (scene -Z).
        val centreMat = glow(1.0f, 0.78f, 0.55f)
        repeat(CENTRE_DOTS) { i ->
            val d = ModelEntity(MeshResource.createSphere(0.0022f + 0.0006f * i), centreMat)
            d.setName("centre:$i")
            place(d, Vector3(0f, 0f, -(FIELD_RADIUS * (1.10f + 0.035f * i))))
            root.addChild(d)
            centreDots += d
        }

        val trailMesh = MeshResource.createSphere(0.0017f)
        val trailMat = fade(Color4(1f, 1f, 1f, 1f), 0.7f)
        repeat(TRAIL_DOTS) { i ->
            val d = ModelEntity(trailMesh, trailMat)
            d.setName("trail:$i")
            trailRoot.addChild(d)
            trailDots += d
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
    }

    // ---------------------------------------------------------------- building

    fun setStars(list: List<Star>) {
        markers.forEach { it.destroy() }
        markers.clear()
        stars = list.filter { !it.isSun }
        stars.forEachIndexed { i, s -> markers += makeMarker(s, STAR_PREFIX + i) }
        shown = BooleanArray(stars.size) { true }
        refresh()
    }

    private fun makeMarker(s: Star, name: String): ModelEntity {
        val radius = StarMath.dotRadiusMetres(s.absMag).toFloat()
        val key = (radius * 20000f).roundToInt().coerceAtLeast(1)
        val mesh = meshCache.getOrPut(key) { MeshResource.createSphere(key / 20000f) }
        // Colliders are larger than the dots so dim red dwarfs are easy to point at.
        val shape = shapeCache.getOrPut(key) { ShapeResource.createSphere(key / 20000f * 1.6f + 0.004f) }
        val e = ModelEntity(mesh, materialFor(StarMath.colourBucket(StarMath.temperatureFromBv(s.bv), COLOUR_BUCKETS)))
        e.setName(name)
        e.components.set(CollisionComponent(collisionShape = listOf(shape), physicsMaterial = physics))
        e.components.set(InteractableComponent())
        // System hover highlight: the star the user looks at (eye tracking) or points at lights up.
        e.components.set(HoverEffectComponent())
        starRoot.addChild(e)
        return e
    }

    private fun materialFor(bucket: Int): PhysicallyBasedMaterial =
        colourMaterials.getOrPut(bucket) {
            val c = StarMath.rgbFromTemperature(StarMath.bucketTemperature(bucket, COLOUR_BUCKETS))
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
        layoutTrail()
        refresh()
    }

    fun setYears(t: Double) {
        years = t.coerceIn(-StarMath.MAX_YEARS, StarMath.MAX_YEARS)
        refresh()
    }

    fun setShowUnknownMotion(on: Boolean) {
        showUnknownMotion = on
        refresh()
    }

    /**
     * Centres the field on [o] ("stand at this star"), or on the Sun again for null. Every star, the Sun, the
     * selection and the path are then drawn relative to [o], moving with it through time.
     */
    fun setViewpoint(o: Star?) {
        viewFrom = o
        layoutTrail()
        refresh()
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

    /** Moves every star (and the Sun) to where it is [years] from now, seen from the viewpoint, and shows those in range. */
    private fun refresh() {
        val k = metresPerPc()
        val moving = kotlin.math.abs(years) >= 1.0
        val o = viewFrom
        var count = 0
        for (i in stars.indices) {
            val s = stars[i]
            val p = Viewpoint.relativePosition(s, o, years)
            val inRange = StarMath.norm(p) <= rangePc
            val vis = inRange && (!moving || s.rvKnown || showUnknownMotion)
            if (vis) {
                place(markers[i], vec(p, k))
                count++
            }
            if (vis != shown[i]) {
                markers[i].enabled = vis
                shown[i] = vis
            }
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
        showSelection()
    }

    private fun vec(p: DoubleArray, k: Double) = Vector3((p[0] * k).toFloat(), (p[1] * k).toFloat(), (p[2] * k).toFloat())

    // ---------------------------------------------------------------- selection and paths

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
        layoutTrail()
    }

    private fun layoutTrail() {
        val s = trailFor ?: return
        val k = metresPerPc()
        // Relative to the viewpoint, the path is still a straight line: start p0, velocity v.
        val p0 = Viewpoint.relativePosition(s, viewFrom, 0.0)
        val v = Viewpoint.relativeVelocity(s, viewFrom)
        val a = StarMath.closestApproach(p0, v)
        val times = StarMath.trailTimes(a.years, TRAIL_DOTS)
        for (i in trailDots.indices) {
            val p = StarMath.positionAt(p0, v, times[i])
            val inside = StarMath.norm(p) <= rangePc * 1.15
            trailDots[i].enabled = inside
            if (inside) place(trailDots[i], vec(p, k))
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
            e.components.set(TransformComponent(position, rotation ?: Quat(0f, 0f, 0f, 1f), s))
        }
    }
}
