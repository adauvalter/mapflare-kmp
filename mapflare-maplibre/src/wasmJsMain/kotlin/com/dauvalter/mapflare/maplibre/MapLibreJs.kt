@file:OptIn(ExperimentalWasmJsInterop::class)

package com.dauvalter.mapflare.maplibre

import org.khronos.webgl.Int32Array
import org.w3c.dom.HTMLElement
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsModule
import kotlin.js.js

/** The module of MapLibre GL JS. */
@JsModule("maplibre-gl")
private external object MapLibreGl : JsAny

/** A map of MapLibre GL JS, see https://maplibre.org/maplibre-gl-js/docs/API/classes/Map. Pass it to `js("…")` for what is missing here. */
public external interface JsMap : JsAny {
    public fun getZoom(): Double

    public fun getBearing(): Double

    public fun getPitch(): Double

    public fun stop()

    public fun remove()

    public fun triggerRepaint()

    public fun setMinZoom(zoom: Double?)

    public fun setMaxZoom(zoom: Double?)

    public fun removeSource(id: String)

    public fun removeLayer(id: String)
}

internal external interface JsPoint : JsAny {
    val x: Double
    val y: Double
}

internal external interface JsLngLat : JsAny {
    val lng: Double
    val lat: Double
}

internal fun createMap(
    element: HTMLElement,
    longitude: Double,
    latitude: Double,
    zoom: Double,
    bearing: Double,
    pitch: Double,
): JsMap = createMap(MapLibreGl, element, longitude, latitude, zoom, bearing, pitch)

/** Without fading, because a marker would show its old and its new picture for a moment. */
private fun createMap(
    gl: JsAny,
    element: HTMLElement,
    longitude: Double,
    latitude: Double,
    zoom: Double,
    bearing: Double,
    pitch: Double,
): JsMap = js(
    """{
        const map = new (gl.Map || gl.default.Map)({
            container: element, center: [longitude, latitude], zoom: zoom, bearing: bearing, pitch: pitch,
            fadeDuration: 0, maxPitch: 60, attributionControl: { compact: true }, keyboard: false, boxZoom: false,
        });
        map.mapflareCompass = new (gl.NavigationControl || gl.default.NavigationControl)({
            showZoom: false, visualizePitch: true,
        });
        return map;
    }""",
)

internal fun JsMap.onMoveStart(action: (Boolean) -> Unit): Unit = onMoveStart(this, action)

private fun onMoveStart(map: JsMap, action: (Boolean) -> Unit): Unit =
    js("{ map.on('movestart', (event) => action(!!event.originalEvent)); }")

internal fun JsMap.on(type: String, action: () -> Unit): Unit = on(this, type, action)

private fun on(map: JsMap, type: String, action: () -> Unit): Unit = js("{ map.on(type, () => action()); }")

internal fun JsMap.once(type: String, action: () -> Unit): Unit = once(this, type, action)

private fun once(map: JsMap, type: String, action: () -> Unit): Unit = js("{ map.once(type, () => action()); }")

internal fun centerOf(map: JsMap): JsLngLat = js("map.getCenter()")

internal fun project(map: JsMap, longitude: Double, latitude: Double): JsPoint =
    js("map.project([longitude, latitude])")

internal fun unproject(map: JsMap, x: Double, y: Double): JsLngLat = js("map.unproject([x, y])")

internal fun jumpTo(map: JsMap, lng: Double, lat: Double, zoom: Double, bearing: Double, pitch: Double): Unit =
    js("{ map.jumpTo({ center: [lng, lat], zoom: zoom, bearing: bearing, pitch: pitch }); }")

/** Essential, because the app asked for it. Otherwise it is a jump for users who want less motion. */
internal fun easeTo(
    map: JsMap,
    lng: Double,
    lat: Double,
    zoom: Double,
    bearing: Double,
    pitch: Double,
    millis: Int,
): Unit = js(
    """{
        map.easeTo({
            center: [lng, lat], zoom: zoom, bearing: bearing, pitch: pitch, duration: millis, essential: true,
        });
    }""",
)

internal external interface JsFitted : JsAny {
    val center: JsLngLat
    val zoom: Double
}

internal fun fit(map: JsMap, west: Double, south: Double, east: Double, north: Double, padding: Double): JsFitted? = js(
    """map.cameraForBounds(
            [[west, south], [east, north]], { padding: padding, bearing: 0, pitch: 0, maxZoom: map.getMaxZoom() }
        ) || null""",
)

internal fun setPadding(map: JsMap, left: Double, top: Double, right: Double, bottom: Double): Unit = js(
    """{
        map.setPadding({ left: left, top: top, right: right, bottom: bottom });
        const controls = map.getContainer().querySelector(".maplibregl-control-container").style;
        controls.left = left + "px";
        controls.top = top + "px";
        controls.right = right + "px";
        controls.bottom = bottom + "px";
    }""",
)

/** MapLibre has limits for what can be seen only, not for the middle of the map. */
internal fun setCenterBounds(map: JsMap, west: Double, south: Double, east: Double, north: Double): Unit = js(
    """{
        map.setTransformConstrain((center, zoom) => {
            const lat = Math.min(Math.max(center.lat, south), north);
            const middle = (west + east) / 2;
            const lng = center.lng - 360 * Math.round((center.lng - middle) / 360);
            return {
                center: new center.constructor(Math.min(Math.max(lng, west), east), lat),
                zoom: Math.min(Math.max(zoom, map.getMinZoom()), map.getMaxZoom()),
            };
        });
    }""",
)

internal fun clearCenterBounds(map: JsMap): Unit = js("{ map.setTransformConstrain(null); }")

internal fun setGestures(map: JsMap, scroll: Boolean, zoom: Boolean, rotate: Boolean, tilt: Boolean): Unit = js(
    """{
        const set = (handler, isEnabled) => isEnabled ? handler.enable() : handler.disable();
        set(map.dragPan, scroll);
        set(map.scrollZoom, zoom);
        set(map.doubleClickZoom, zoom);
        // Pinching can turn the map only while it can zoom it.
        set(map.touchZoomRotate, zoom);
        if (rotate) map.touchZoomRotate.enableRotation(); else map.touchZoomRotate.disableRotation();
        map.dragRotate.disable();
        map.dragRotate._pitchWithRotate = tilt;
        if (rotate) map.dragRotate.enable();
        set(map.touchPitch, tilt);
    }""",
)

internal fun setCompass(map: JsMap, isShown: Boolean): Unit = js(
    """{
        const compass = map.mapflareCompass;
        if (isShown === map.hasControl(compass)) return;
        if (isShown) map.addControl(compass, "top-right"); else map.removeControl(compass);
    }""",
)

internal fun setStyle(map: JsMap, url: String, onLoaded: () -> Unit): Unit = js(
    """{
        const load = (map.mapflareLoad || 0) + 1;
        map.mapflareLoad = load;
        map.setStyle(url, { diff: false });
        const done = () => { if (map.mapflareLoad === load) onLoaded(); };
        map.once("style.load", done);
    }""",
)

/** The symbols and circles that are shown, one per line: id, source layer and type with tabs between them. */
internal fun readBaseLayers(map: JsMap): String = js(
    """map.getStyle().layers
        .filter((it) => ["symbol", "circle"].includes(it.type) && !(it.layout && it.layout.visibility === "none"))
        .map((it) => [it.id, it["source-layer"] || "", it.type].join("\t")).join("\n")""",
)

internal fun setVisible(map: JsMap, id: String, isVisible: Boolean): Unit =
    js("{ map.setLayoutProperty(id, 'visibility', isVisible ? 'visible' : 'none'); }")

/** [json] is a source as the style specification describes it. */
internal fun addSource(map: JsMap, id: String, json: String): Unit = js("{ map.addSource(id, JSON.parse(json)); }")

internal fun setData(map: JsMap, id: String, geoJson: String): Unit =
    js("{ map.getSource(id).setData(JSON.parse(geoJson)); }")

internal fun addLayer(map: JsMap, json: String, below: String?): Unit =
    js("{ map.addLayer(JSON.parse(json), below || undefined); }")

/** Sets everything that the layer [json] says about its look. */
internal fun setLayer(map: JsMap, id: String, json: String): Unit = js(
    """{
        const layer = JSON.parse(json);
        for (const name in layer.paint) map.setPaintProperty(id, name, layer.paint[name]);
        for (const name in layer.layout) map.setLayoutProperty(id, name, layer.layout[name]);
    }""",
)

/** [pixels] hold red, green, blue and alpha from the lowest byte up. */
internal fun addImage(map: JsMap, id: String, width: Int, height: Int, density: Double, pixels: Int32Array): Unit = js(
    """{
        const data = new Uint8Array(pixels.buffer);
        map.addImage(id, { width: width, height: height, data: data }, { pixelRatio: density });
        if (!map.mapflareImages) map.mapflareImages = new Map();
        map.mapflareImages.set(id, { id: id, width: width, height: height, density: density, data: data });
    }""",
)

internal fun removeImage(map: JsMap, id: String): Unit =
    js("{ map.removeImage(id); if (map.mapflareImages) map.mapflareImages.delete(id); }")

internal external interface JsPicture : JsAny {
    val width: Int
    val height: Int
    val density: Double
    val pixels: Int32Array
}

/** Only right after drawing, because the browser throws the picture away then. */
internal fun takePicture(map: JsMap, onTaken: (JsPicture) -> Unit): Unit = js(
    """{
        map.once("render", () => {
            const source = map.getCanvas();
            const copy = document.createElement("canvas");
            copy.width = source.width;
            copy.height = source.height;
            const context = copy.getContext("2d");
            context.drawImage(source, 0, 0);
            const data = context.getImageData(0, 0, copy.width, copy.height).data;
            onTaken({
                width: copy.width, height: copy.height, density: copy.width / source.clientWidth,
                pixels: new Int32Array(data.buffer),
            });
        });
        map.triggerRepaint();
    }""",
)
