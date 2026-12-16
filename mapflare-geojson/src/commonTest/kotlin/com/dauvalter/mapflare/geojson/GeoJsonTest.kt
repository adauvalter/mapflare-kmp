package com.dauvalter.mapflare.geojson

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dauvalter.mapflare.core.Area
import com.dauvalter.mapflare.core.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeoJsonTest {
    private fun feature(geometry: String, more: String = "") =
        GeoJson.parse("""{"type":"Feature","geometry":$geometry$more}""").features.single()

    @Test
    fun readsEveryKindOfGeometry() {
        assertEquals(listOf(LatLng(52.0, 13.0)), feature("""{"type":"Point","coordinates":[13,52,34.5]}""").points)
        assertEquals(2, feature("""{"type":"MultiPoint","coordinates":[[1,2],[3,4]]}""").points.size)
        val line = listOf(LatLng(2.0, 1.0), LatLng(4.0, 3.0))
        assertEquals(listOf(line), feature("""{"type":"LineString","coordinates":[[1,2],[3,4]]}""").lines)
        assertEquals(listOf(line), feature("""{"type":"MultiLineString","coordinates":[[[1,2],[3,4]]]}""").lines)
        val mixed = feature(
            """{"type":"GeometryCollection","geometries":[{"type":"Point","coordinates":[1,2]},
                {"type":"LineString","coordinates":[[1,2],[3,4]]}]}""",
        )
        assertEquals(1 to 1, mixed.points.size to mixed.lines.size)
    }

    @Test
    fun ringsAreOpenedAndHolesKept() {
        val ring = "[[0,0],[9,0],[9,9],[0,0]]"
        val hole = "[[5,1],[6,1],[6,2],[5,1]]"
        val expected = Area(
            listOf(LatLng(0.0, 0.0), LatLng(0.0, 9.0), LatLng(9.0, 9.0)),
            listOf(listOf(LatLng(1.0, 5.0), LatLng(1.0, 6.0), LatLng(2.0, 6.0))),
        )
        assertEquals(listOf(expected), feature("""{"type":"Polygon","coordinates":[$ring,$hole]}""").areas)
        val two = GeoJson.parse("""{"type":"MultiPolygon","coordinates":[[$ring,$hole],[$ring]]}""")
        assertEquals(listOf(expected, expected.copy(holes = emptyList())), two.areas)
        assertEquals(LatLng(9.0, 9.0), two.bounds?.northeast)
    }

    @Test
    fun readsPropertiesAndIds() {
        val feature = feature(
            "null",
            ""","id":7,"properties":{"name":"Zone A","limit":25,"open":true,"tags":["a",null],"none":null}""",
        )
        assertEquals("7", feature.id)
        assertEquals("Zone A", feature.string("name"))
        assertEquals(25.0, feature.number("limit"))
        assertEquals(true, feature.properties["open"])
        assertEquals(listOf("a", null), feature.properties["tags"])
        assertTrue("none" in feature.properties)
        assertNull(feature.string("limit"))
    }

    @Test
    fun stylesComeFromTheFile() {
        val point = """{"type":"Point","coordinates":[1,2]}"""
        val styled = feature(
            point,
            ""","properties":{"stroke":"#f00","stroke-width":5,"fill":"00ff00","fill-opacity":0.5,"marker-color":"#0000ff"}""",
        )
        val style = GeoJsonStyle.of(styled)
        assertEquals(Color.Red, style.strokeColor)
        assertEquals(5.dp, style.strokeWidth)
        assertEquals(Color.Green.copy(alpha = 0.5f), style.fillColor)
        assertEquals(Color.Blue, style.markerColor)
        assertEquals(
            GeoJsonStyle().strokeColor,
            GeoJsonStyle.of(feature(point, ""","properties":{"stroke":"red"}""")).strokeColor,
        )
    }

    @Test
    fun longitudesPastTheAntimeridianAreWrapped() {
        assertEquals(LatLng(-17.0, -179.0), feature("""{"type":"Point","coordinates":[181,-17]}""").points.single())
    }

    @Test
    fun saysWhatIsWrong() {
        for (text in listOf(
            "{",
            "[]",
            "{}",
            """{"type":"Circle"}""",
            """{"type":"Point"}""",
            """{"type":"Point","coordinates":["a",1]}""",
            """{"type":"Point","coordinates":[1,95]}""",
            """{"type":"FeatureCollection","features":[{"type":"Point","coordinates":[1,2]}]}""",
        )) {
            assertFailsWith<IllegalArgumentException>(text) { GeoJson.parse(text) }
        }
    }
}
