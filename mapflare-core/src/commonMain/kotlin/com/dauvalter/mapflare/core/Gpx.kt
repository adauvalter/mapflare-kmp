package com.dauvalter.mapflare.core

import kotlin.time.Instant

/**
 * The contents of a GPX file, in which watches, bike computers and route planners save where somebody went or
 * wants to go.
 *
 * ```
 * val run = Gpx.parse(file)
 * run.lines.forEachIndexed { i, line -> Polyline("run-$i", line) }
 * ```
 *
 * @property tracks What was recorded. Many planners save their routes as tracks too.
 * @property routes What was planned, often only the places to turn.
 * @property waypoints Single places.
 */
public data class Gpx(
    val name: String? = null,
    val tracks: List<GpxTrack> = emptyList(),
    val routes: List<GpxRoute> = emptyList(),
    val waypoints: List<GpxPoint> = emptyList(),
) {
    /** Every part of every track and then every route, to draw them. Parts with fewer than two points are left out. */
    public val lines: List<List<LatLng>>
        get() = (tracks.flatMap { it.segments } + routes.map { it.points }).filter { it.size > 1 }
            .map { line -> line.map { it.position } }

    /** Around everything in the file, to point the camera at it. Null if there is nothing. */
    public val bounds: LatLngBounds?
        get() = (tracks.flatMap { it.segments.flatten() } + routes.flatMap { it.points } + waypoints)
            .takeIf { it.isNotEmpty() }?.let { points -> LatLngBounds.of(points.map { it.position }) }

    public companion object {
        /**
         * Reads a file of GPX 1.0 or 1.1. Extensions, such as the heart rate, are left out. Files of more than a few
         * hundred kilobytes are better read on a background thread.
         *
         * @throws IllegalArgumentException if [text] is not GPX.
         */
        public fun parse(text: String): Gpx {
            val reader = GpxReader()
            readXml(text, reader::start, reader::end)
            return reader.result()
        }
    }
}

/** @property segments Its parts. Between them the recording was paused or the signal was lost. */
public data class GpxTrack(val name: String? = null, val segments: List<List<GpxPoint>> = emptyList())

public data class GpxRoute(val name: String? = null, val points: List<GpxPoint> = emptyList())

/** @property elevation In metres above the sea. */
public data class GpxPoint(
    val position: LatLng,
    val elevation: Double? = null,
    val time: Instant? = null,
    val name: String? = null,
)

private class GpxReader {
    private val path = mutableListOf<String>()
    private var name: String? = null
    private val tracks = mutableListOf<GpxTrack>()
    private val routes = mutableListOf<GpxRoute>()
    private val waypoints = mutableListOf<GpxPoint>()

    private var lineName: String? = null
    private val segments = mutableListOf<List<GpxPoint>>()
    private val points = mutableListOf<GpxPoint>()
    private var point: GpxPoint? = null

    fun start(element: String, attributes: Map<String, String>) {
        require(path.isNotEmpty() || element == "gpx") { "this is not GPX but <$element>" }
        path += element
        when (path.joinToString("/")) {
            "gpx/trk", "gpx/rte" -> lineName = null
            "gpx/trk/trkseg/trkpt", "gpx/rte/rtept", "gpx/wpt" -> point = GpxPoint(attributes.position())
        }
    }

    fun end(text: String) {
        val value = text.trim().takeIf { it.isNotEmpty() }
        when (path.joinToString("/")) {
            "gpx/metadata/name", "gpx/name" -> name = value

            "gpx/trk/name", "gpx/rte/name" -> lineName = value

            "gpx/trk/trkseg/trkpt", "gpx/rte/rtept" -> point?.let { points += it }

            "gpx/wpt" -> point?.let { waypoints += it }

            "gpx/trk/trkseg" -> segments += points.take()

            "gpx/trk" -> tracks += GpxTrack(lineName, segments.take())

            "gpx/rte" -> routes += GpxRoute(lineName, points.take())

            "gpx/trk/trkseg/trkpt/ele", "gpx/rte/rtept/ele", "gpx/wpt/ele" ->
                point = point?.copy(elevation = value?.toDoubleOrNull()?.takeIf { it.isFinite() })

            "gpx/trk/trkseg/trkpt/time", "gpx/rte/rtept/time", "gpx/wpt/time" ->
                point = point?.copy(time = value?.let(Instant::parseOrNull))

            "gpx/trk/trkseg/trkpt/name", "gpx/rte/rtept/name", "gpx/wpt/name" -> point = point?.copy(name = value)
        }
        path.removeAt(path.lastIndex)
    }

    fun result() = Gpx(name, tracks, routes, waypoints)

    private fun <T> MutableList<T>.take(): List<T> = toList().also { clear() }

    private fun Map<String, String>.position(): LatLng {
        val latitude = get("lat")?.trim()?.toDoubleOrNull()
        val longitude = get("lon")?.trim()?.toDoubleOrNull()
        require(latitude != null && longitude != null) { "a GPX point has no place" }
        return LatLng(latitude, longitude)
    }
}
