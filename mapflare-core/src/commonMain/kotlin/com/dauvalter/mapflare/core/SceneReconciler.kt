package com.dauvalter.mapflare.core

import kotlin.reflect.KClass

/** Brings the native objects of [engine] in line with a wanted list, touching only what changed. */
public class SceneReconciler(private val engine: MapEngine) {
    private var current: Map<String, MapObject> = emptyMap()

    public fun apply(wanted: Collection<MapObject>) {
        val next = LinkedHashMap<String, MapObject>(wanted.size)
        for (obj in wanted) {
            val duplicate = next.put(obj.id, obj)
            check(duplicate == null) { "Two map objects share the id \"${obj.id}\". Ids must be unique within a map." }
        }

        for ((id, old) in current) {
            val new = next[id]
            if (new == null || !old.hasTypeOf(new)) engine.removeObject(old)
        }
        for ((id, new) in next) {
            val old = current[id]
            when {
                old == null || !old.hasTypeOf(new) -> engine.addObject(new)
                old != new -> engine.updateObject(old, new)
            }
        }
        current = next
        engine.flush()
    }

    private fun MapObject.hasTypeOf(other: MapObject): Boolean = type == other.type

    private val MapObject.type: KClass<out MapObject> get() = this::class
}
