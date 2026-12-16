package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SceneReconcilerTest {
    private val engine = LoggingEngine()
    private val reconciler = SceneReconciler(engine)

    private fun marker(id: String, latitude: Double = 0.0) = MapObject.Marker(id, LatLng(latitude, 0.0))

    private fun line(id: String) = MapObject.Polyline(id, emptyList(), MapColor(0), 1.0)

    private fun applied(vararg objects: MapObject): List<String> {
        engine.log.clear()
        reconciler.apply(objects.toList())
        return engine.log.toList()
    }

    @Test
    fun touchesOnlyWhatChanged() {
        assertEquals(listOf("add a", "add b"), applied(marker("a"), marker("b")))
        assertEquals(emptyList(), applied(marker("a"), marker("b")))
        assertEquals(listOf("update b"), applied(marker("a"), marker("b", latitude = 1.0)))
        assertEquals(listOf("remove a", "add c"), applied(marker("b", latitude = 1.0), marker("c")))
    }

    @Test
    fun reorderingDoesNotRecreateObjects() {
        applied(marker("a"), marker("b"))
        assertEquals(emptyList(), applied(marker("b"), marker("a")))
    }

    @Test
    fun changedTypeReplacesTheObject() {
        applied(marker("a"))
        assertEquals(listOf("remove a", "add a"), applied(line("a")))
    }

    @Test
    fun everyBatchEndsWithOneFlush() {
        applied(marker("a"), marker("b"))
        applied(marker("c"))
        assertEquals(2, engine.flushes)
    }

    @Test
    fun duplicateIdsFail() {
        val error = assertFailsWith<IllegalStateException> { applied(marker("a"), marker("a", latitude = 1.0)) }
        assertEquals(true, error.message?.contains("\"a\""))
    }
}

private class LoggingEngine : MapEngine {
    val log = mutableListOf<String>()
    var flushes = 0

    override fun flush() {
        flushes++
    }

    override val cameraPosition = CameraPosition(LatLng(0.0, 0.0))

    override fun setListener(listener: MapEngineListener?) = Unit

    override fun applySettings(settings: MapSettings) = Unit

    override fun setPadding(padding: MapPadding) = Unit

    override fun moveCamera(update: CameraUpdate) = Unit

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) = Unit

    override fun addObject(obj: MapObject) {
        log += "add ${obj.id}"
    }

    override fun updateObject(old: MapObject, new: MapObject) {
        log += "update ${new.id}"
    }

    override fun removeObject(obj: MapObject) {
        log += "remove ${obj.id}"
    }

    override fun toScreen(position: LatLng): ScreenPoint? = null

    override fun toLatLng(point: ScreenPoint): LatLng? = null
}
