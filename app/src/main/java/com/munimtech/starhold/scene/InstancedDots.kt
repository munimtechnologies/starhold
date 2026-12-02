// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
package com.munimtech.starhold.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.MeshInstancesResource
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3

/**
 * A set of round dots that share one material, addressed by string id. Two ways to draw it: [InstancedDots]
 * (GPU instances, about one draw call for the whole set) and StarScene's entity fallback (one entity per dot,
 * as up to v0.3). Main thread only, like every entity call.
 */
internal interface DotLayer {
    /** Dots currently on show. */
    val size: Int

    /** Adds dot [id] at [position] (parent space, metres) with [radius] (metres), or moves/resizes it. */
    fun put(id: String, position: Vector3, radius: Float)

    fun remove(id: String)

    fun clear()

    fun destroy()
}

/**
 * One GPU-instanced batch of identical dots: a single entity whose ModelComponent carries a
 * MeshInstancesResource (PICO Spatial SDK 6.3.4), so the batch costs about one draw call however many dots it
 * holds. Each dot is an instance with its own transform: the shared mesh is a sphere of [unitRadius], scaled
 * per instance to the dot's radius.
 */
internal class InstancedDots(
    batchName: String,
    mesh: MeshResource,
    private val unitRadius: Float,
    material: PhysicallyBasedMaterial,
    parent: Entity,
) : DotLayer {
    val entity = Entity().apply { setName(batchName) }
    private val model = ModelComponent(mesh, material)
    private val instances: MeshInstancesResource = MeshInstancesResource.create(batchName)
    private val ids = HashSet<String>()

    init {
        model.meshInstances = instances
        entity.components.set(model)
        // Re-read and re-set, in case the engine copied the component when it was attached.
        entity.components[ModelComponent::class.java]?.let {
            if (it.meshInstances == null) {
                it.meshInstances = instances
                entity.components.set(it)
            }
        }
        // An empty batch stays hidden, so the bare base mesh is never drawn on its own.
        entity.enabled = false
        parent.addChild(entity)
    }

    override val size: Int get() = ids.size

    override fun put(id: String, position: Vector3, radius: Float) {
        val s = radius / unitRadius
        val t = Transform(position, NO_TURN, Vector3(s, s, s))
        if (ids.contains(id)) {
            instances.update(id, t)
        } else {
            instances.add(MeshInstancesResource.Instance(id, t))
            ids += id
        }
        // selfEnabled is the entity's own flag; `enabled` reads back the state in the hierarchy.
        if (!entity.selfEnabled) entity.enabled = true
    }

    override fun remove(id: String) {
        if (ids.remove(id)) instances.remove(id)
        if (ids.isEmpty()) entity.enabled = false
    }

    override fun clear() {
        if (ids.isNotEmpty()) instances.removeAll()
        ids.clear()
        entity.enabled = false
    }

    override fun destroy() {
        try {
            clear()
        } finally {
            entity.enabled = false
            entity.destroy()
            instances.close()
        }
    }

    private companion object {
        val NO_TURN = Quat(0f, 0f, 0f, 1f)
    }
}
