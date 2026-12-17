package com.dauvalter.mapflare.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant

class GpxTest {
    private val file = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!-- made <by> hand -->
        <gpx version="1.1" creator="Test" xmlns="http://www.topografix.com/GPX/1/1" xmlns:hr="http://example.com/hr">
          <metadata><name>Sunday &amp; more</name><author><name>Somebody</name></author></metadata>
          <wpt lat='52.6' lon='13.5'><name><![CDATA[Café <1>]]></name></wpt>
          <rte><name>Plan</name><rtept lat="52.0" lon="13.0"/><rtept lat="52.1" lon="13.1" /></rte>
          <trk>
            <name>Morning run &#x1F3C3;</name>
            <trkseg>
              <trkpt lat="52.5" lon="13.4">
                <ele>34.5</ele><time>2026-05-01T06:30:00Z</time>
                <extensions><hr:name>no name</hr:name><hr:ele>1</hr:ele></extensions>
              </trkpt>
              <trkpt lat="52.51" lon="13.41"><ele>?</ele><time>yesterday</time></trkpt>
            </trkseg>
            <trkseg><trkpt lat="52.52" lon="13.42"></trkpt></trkseg>
          </trk>
        </gpx>
    """.trimIndent()

    @Test
    fun readsTracksRoutesAndWaypoints() {
        val gpx = Gpx.parse(file)
        assertEquals("Sunday & more", gpx.name)
        assertEquals(listOf(GpxPoint(LatLng(52.6, 13.5), name = "Café <1>")), gpx.waypoints)
        val track = gpx.tracks.single()
        assertEquals("Morning run 🏃", track.name)
        assertEquals(listOf(2, 1), track.segments.map { it.size })
        val first = GpxPoint(LatLng(52.5, 13.4), 34.5, Instant.parse("2026-05-01T06:30:00Z"))
        assertEquals(first, track.segments[0][0])
        assertEquals(GpxPoint(LatLng(52.51, 13.41)), track.segments[0][1])
        val route = gpx.routes.single()
        assertEquals("Plan", route.name)
        assertEquals(listOf(LatLng(52.0, 13.0), LatLng(52.1, 13.1)), route.points.map { it.position })
    }

    @Test
    fun givesLinesToDraw() {
        val gpx = Gpx.parse(file)
        assertEquals(
            listOf(
                listOf(LatLng(52.5, 13.4), LatLng(52.51, 13.41)),
                listOf(LatLng(52.0, 13.0), LatLng(52.1, 13.1)),
            ),
            gpx.lines,
        )
        assertEquals(LatLngBounds(LatLng(52.0, 13.0), LatLng(52.6, 13.5)), gpx.bounds)
    }

    @Test
    fun anEmptyFileHasNothing() {
        val gpx = Gpx.parse("﻿<gpx/>\n")
        assertEquals(Gpx(), gpx)
        assertNull(gpx.bounds)
    }

    @Test
    fun refusesOtherFiles() {
        val broken = listOf(
            "",
            "hello",
            "<html></html>",
            "<gpx>",
            "<gpx><trk></gpx>",
            "<gpx/><gpx/>",
            "<gpx><wpt lat='1'/></gpx>",
            "<gpx><wpt lat='1' lon='181'/></gpx>",
            "<gpx><wpt lat=1 lon=2/></gpx>",
            "<gpx><wpt lat='1",
            "<gpx><!-- ",
            "</gpx>",
        )
        for (text in broken) assertFailsWith<IllegalArgumentException>(text) { Gpx.parse(text) }
    }

    @Test
    fun readsLongTracks() {
        val points =
            (0 until 50_000).joinToString("") { "<trkpt lat=\"${it / 1000.0}\" lon=\"13\"><ele>1</ele></trkpt>" }
        val gpx = Gpx.parse("<gpx><trk><trkseg>$points</trkseg></trk></gpx>")
        assertEquals(50_000, gpx.lines.single().size)
    }
}
