package com.dauvalter.mapflare.google

import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GoogleMapStylesTest {
    private val off = """"stylers":[{"visibility":"off"}]"""
    private val light = MapSettings(colorScheme = MapColorScheme.Light)

    @Test
    fun leavesTheMapAloneWithoutNeed() {
        assertNull(GoogleMapStyles().jsonFor(MapSettings(), isSystemDark = true))
        assertNull(GoogleMapStyles(light = " [ ] ").jsonFor(light, isSystemDark = false))
    }

    @Test
    fun addsWhatIsHiddenToTheOwnDesign() {
        val styles = GoogleMapStyles(light = """ [{"a":1},{"b":[2]}] """)
        assertEquals(
            """[{"a":1},{"b":[2]},{"featureType":"poi","elementType":"labels",$off}]""",
            styles.jsonFor(light.copy(isPoiEnabled = false), isSystemDark = false),
        )
        assertEquals(
            """[{"featureType":"transit","elementType":"labels",$off}]""",
            GoogleMapStyles().jsonFor(light.copy(isTransitEnabled = false), isSystemDark = false),
        )
    }

    @Test
    fun choosesTheDesignByTheColorScheme() {
        val styles = GoogleMapStyles(light = """[{"light":1}]""", dark = """[{"dark":1}]""")
        assertEquals("""[{"dark":1}]""", styles.jsonFor(MapSettings(), isSystemDark = true))
        assertEquals("""[{"light":1}]""", styles.jsonFor(light, isSystemDark = true))
        assertNull(styles.jsonFor(light.copy(mapType = MapType.Satellite), isSystemDark = true))
        assertEquals("[{}]", GoogleMapStyles("[{}]").jsonFor(MapSettings(), isSystemDark = true))
    }
}
