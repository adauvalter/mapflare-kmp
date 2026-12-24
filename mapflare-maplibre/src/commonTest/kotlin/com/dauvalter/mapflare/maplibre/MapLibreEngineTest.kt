package com.dauvalter.mapflare.maplibre

import com.dauvalter.mapflare.core.CameraLimits
import com.dauvalter.mapflare.core.CameraPosition
import com.dauvalter.mapflare.core.CameraUpdate
import com.dauvalter.mapflare.core.HeatData
import com.dauvalter.mapflare.core.LatLng
import com.dauvalter.mapflare.core.LineDash
import com.dauvalter.mapflare.core.MapColor
import com.dauvalter.mapflare.core.MapColorScheme
import com.dauvalter.mapflare.core.MapEngineListener
import com.dauvalter.mapflare.core.MapObject
import com.dauvalter.mapflare.core.MapPadding
import com.dauvalter.mapflare.core.MapSettings
import com.dauvalter.mapflare.core.MapSnapshot
import com.dauvalter.mapflare.core.MapType
import com.dauvalter.mapflare.core.MarkerAnchor
import com.dauvalter.mapflare.core.MarkerIcon
import com.dauvalter.mapflare.core.PointData
import com.dauvalter.mapflare.core.SceneReconciler
import com.dauvalter.mapflare.core.ScreenPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class MapLibreEngineTest {
    private val platform = FakePlatform()
    private val clock = TestTimeSource()
    private val styles = MapLibreStyles(standard = "light", dark = "dark", satellite = "space")
    private val engine = MapLibreEngine(platform, styles, clock) { image() }
    private val scene = SceneReconciler(engine)
    private val black = MapColor(0xFF000000.toInt())

    private fun image(anchor: MarkerAnchor = MarkerAnchor.Center) =
        MarkerIcon.Image(IntArray(20 * 10), width = 20, height = 10, density = 1f, anchor)

    private fun marker(id: String, at: Double = 0.0, icon: MarkerIcon = MarkerIcon.Pin(), zIndex: Float = 0f) =
        MapObject.Marker(id, LatLng(at, at), icon = icon, zIndex = zIndex)

    private fun line(id: String, zIndex: Float = 0f) =
        MapObject.Polyline(id, listOf(LatLng(0.0, 0.0), LatLng(0.0, 50.0)), black, 2.0, zIndex = zIndex)

    private fun area(id: String, zIndex: Float = 0f) = MapObject.Polygon(
        id = id,
        points = listOf(LatLng(0.0, 0.0), LatLng(0.0, 9.0), LatLng(9.0, 9.0)),
        fillColor = black,
        strokeColor = black,
        strokeWidth = 1.0,
        zIndex = zIndex,
    )

    private fun load(settings: MapSettings = MapSettings()) {
        engine.applySettings(settings)
        platform.finishLoading()
    }

    @Test
    fun sceneMadeBeforeTheStyleIsDrawnOnceItLoads() {
        engine.applySettings(MapSettings())
        scene.apply(listOf(line("a"), marker("m")))
        assertTrue(platform.layers.isEmpty())
        platform.finishLoading()
        assertEquals(listOf("Line", "Markers", "Markers", "Markers", "Markers"), platform.layerTypes())
        assertEquals(1, platform.images.size)
    }

    @Test
    fun hidesPlacesStopsAndLabels() {
        platform.base = listOf(
            BaseLayer("poi_r1", "poi", isSymbol = true),
            BaseLayer("poi_transit", "poi", isSymbol = true),
            BaseLayer("stops", "public_transport", isSymbol = false),
            BaseLayer("road_one_way_arrow", "transportation", isSymbol = true),
            BaseLayer("highway-name", "transportation_name", isSymbol = true),
            BaseLayer("label_city", "place", isSymbol = true),
        )
        load()
        assertEquals(emptySet(), platform.hidden)
        engine.applySettings(MapSettings(isPoiEnabled = false))
        assertEquals(setOf("poi_r1"), platform.hidden)
        engine.applySettings(MapSettings(isTransitEnabled = false))
        assertEquals(setOf("poi_transit", "stops"), platform.hidden)
        engine.applySettings(MapSettings(areLabelsEnabled = false))
        assertEquals(platform.base.map { it.id }.toSet() - "road_one_way_arrow", platform.hidden)

        // A new style shows everything again at first.
        load(MapSettings(colorScheme = MapColorScheme.Dark, isPoiEnabled = false))
        assertEquals(setOf("poi_r1"), platform.hidden)
    }

    @Test
    fun newStyleGetsTheWholeScene() {
        load()
        scene.apply(listOf(area("a"), marker("m")))
        val before = platform.layers.toList()
        val sources = platform.sources.toMap()

        engine.applySettings(MapSettings(colorScheme = MapColorScheme.Dark))
        assertEquals("dark", platform.styleUrl)
        platform.finishLoading()
        assertEquals(before, platform.layers)
        assertEquals(sources, platform.sources)
        assertEquals(1, platform.images.size)
    }

    @Test
    fun styleFollowsTypeAndScheme() {
        load()
        assertEquals("light", platform.styleUrl)
        engine.isSystemDark = true
        assertEquals("dark", platform.styleUrl)
        engine.applySettings(MapSettings(mapType = MapType.Satellite))
        assertEquals("space", platform.styleUrl)
        // Missing types fall back.
        engine.applySettings(MapSettings(mapType = MapType.Terrain, colorScheme = MapColorScheme.Light))
        assertEquals("light", platform.styleUrl)
    }

    @Test
    fun otherSettingsDoNotReloadTheStyle() {
        load()
        engine.applySettings(MapSettings(isScrollEnabled = false))
        assertEquals(1, platform.styleLoads)
    }

    @Test
    fun shapesAreOrderedByZIndexBelowTheMarkers() {
        load()
        scene.apply(listOf(line("top", zIndex = 2f), area("middle", zIndex = 1f), line("bottom")))
        assertEquals(
            listOf("Line", "Fill", "Line", "Line", "Markers", "Markers", "Markers", "Markers"),
            platform.layerTypes(),
        )
        val widths = platform.layers.filterIsInstance<StyleLayer.Line>().map { it.width }
        assertEquals(listOf(2.0, 1.0, 2.0), widths)
        scene.apply(emptyList())
        assertEquals(listOf("Markers", "Markers", "Markers", "Markers"), platform.layerTypes())
        assertEquals(setOf(MARKERS, MOVING_MARKERS), platform.sources.keys)
    }

    @Test
    fun restylingTouchesNeitherSourceNorOrder() {
        load()
        val line = line("a")
        scene.apply(listOf(line))
        platform.log.clear()
        scene.apply(listOf(line.copy(width = 5.0)))
        assertEquals(listOf("setLayer"), platform.log)
    }

    @Test
    fun linesCrossTheAntimeridianTheShortWay() {
        load()
        val points = listOf(LatLng(0.0, 178.0), LatLng(1.0, -178.0), LatLng(2.0, 177.0))
        scene.apply(listOf(line("a").copy(points = points)))
        val source = platform.sources.getValue(platform.layers.first().source)
        assertTrue(source.contains("[[178.0,0.0],[182.0,1.0],[177.0,2.0]]"), source)
    }

    @Test
    fun holesCountOnWithTheirOutline() {
        load()
        val points = listOf(170.0, -110.0, -30.0).map { LatLng(0.0, it) } + LatLng(50.0, -30.0) + LatLng(50.0, 170.0)
        val hole = listOf(LatLng(10.0, -100.0), LatLng(10.0, -90.0), LatLng(20.0, -90.0))
        scene.apply(listOf(area("a").copy(points = points, holes = listOf(hole))))
        val source = platform.sources.getValue(platform.layers.first().source)
        assertTrue(source.contains("[[170.0,0.0],[250.0,0.0],[330.0,0.0],[330.0,50.0],"), source)
        assertTrue(source.contains("[[260.0,10.0],[270.0,10.0],[270.0,20.0],[260.0,10.0]]"), source)
    }

    @Test
    fun tilesLieBelowLinesAndAreReplacedWithTheirUrl() {
        load()
        val tiles = MapObject.Tiles("tiles", "https://tiles.test/{z}/{x}/{y}.png", zIndex = 5f)
        scene.apply(listOf(line("a"), tiles))
        assertEquals(listOf("Raster", "Line"), platform.layerTypes().take(2))
        platform.log.clear()
        scene.apply(listOf(line("a"), tiles.copy(alpha = 0.5f)))
        assertEquals(listOf("setLayer"), platform.log)
        val other = "https://other.test/{z}/{x}/{y}.png"
        scene.apply(listOf(line("a"), tiles.copy(alpha = 0.5f, url = other)))
        assertEquals(listOf("Raster", "Line"), platform.layerTypes().take(2))
        assertTrue(other in platform.sources.values)
    }

    @Test
    fun heatMapsLieBetweenTilesAndLinesAndSendTheirPointsOnce() {
        load()
        val data = HeatData(listOf(LatLng(1.0, 2.0)), weights = listOf(3.0))
        val heat = MapObject.HeatMap("heat", data, listOf(MapColor(0), black))
        val tiles = MapObject.Tiles("tiles", "https://tiles.test/{z}/{x}/{y}.png", zIndex = 5f)
        scene.apply(listOf(line("a"), heat, tiles))
        assertEquals(listOf("Raster", "Heat", "Line"), platform.layerTypes().take(3))
        val layer = platform.layers[1] as StyleLayer.Heat
        assertTrue(
            platform.sources.getValue(layer.source).contains(
                """{"weight":3.0},"geometry":{"type":"Point","coordinates":[2.0,1.0]}""",
            ),
        )
        platform.log.clear()
        scene.apply(listOf(line("a"), heat.copy(alpha = 0.5f), tiles))
        assertEquals(listOf("setLayer"), platform.log)
        scene.apply(listOf(line("a"), heat.copy(data = HeatData(listOf(LatLng(5.0, 5.0)))), tiles))
        assertEquals(1, platform.log.count { it == "setSource" })
    }

    @Test
    fun pointsAreCirclesWithTheirColorsAndTheStrokeInside() {
        load()
        val data =
            PointData(listOf(LatLng(1.0, 2.0), LatLng(3.0, 4.0)), colors = listOf(black, MapColor(0x80FF0000.toInt())))
        val points = MapObject.Points("dots", data, color = black, radius = 5.0, strokeWidth = 1.5)
        scene.apply(listOf(points))
        val layer = platform.layers.filterIsInstance<StyleLayer.Circles>().single()
        assertEquals(3.5, layer.innerRadius)
        val source = platform.sources.getValue(layer.source)
        assertTrue(
            source.contains(
                """{"color":"rgba(255,0,0,0.5019607843137255)"},"geometry":{"type":"Point","coordinates":[4.0,3.0]}""",
            ),
        )
        assertTrue(layer.toJson().contains(""""circle-color":["to-color",["get","color"]]"""))
        platform.log.clear()
        scene.apply(listOf(points.copy(radius = 6.0)))
        assertEquals(listOf("setLayer"), platform.log)
        scene.apply(listOf(points.copy(data = PointData(listOf(LatLng(5.0, 5.0))))))
        assertEquals(1, platform.log.count { it == "setSource" })
    }

    @Test
    fun gradientsNeedASourceThatMeasuresTheLine() {
        load()
        val plain = line("a")
        scene.apply(listOf(plain, line("above", zIndex = 1f)))
        assertTrue(platform.gradientSources.isEmpty())
        val colored = plain.copy(colors = listOf(black, MapColor(0x80FF0000.toInt())))
        scene.apply(listOf(colored, line("above", zIndex = 1f)))
        val layer = platform.layers.first() as StyleLayer.Line
        assertEquals(setOf(layer.source), platform.gradientSources)
        assertEquals(
            """["interpolate",["linear"],["line-progress"],0.0,["rgba",0,0,0,1.0],1.0,["rgba",255,0,0,0.5019607843137255]]""",
            layer.gradientExpression,
        )

        // Other colors need no other source.
        platform.log.clear()
        scene.apply(listOf(colored.copy(colors = listOf(black, black)), line("above", zIndex = 1f)))
        assertEquals(listOf("setLayer"), platform.log)
    }

    @Test
    fun dashesAreCutAgainWhenTheZoomChanges() {
        load()
        scene.apply(listOf(line("solid"), line("dashed").copy(dash = LineDash(8.0, 6.0))))
        val before = platform.sources.toMap()
        platform.cameraPosition = CameraPosition(LatLng(0.0, 0.0), zoom = 13.0)
        platform.listener?.onCameraIdle()
        val changed = platform.sources.keys.filter { platform.sources[it] != before[it] }
        assertEquals(listOf(platform.layers[1].source), changed)
    }

    @Test
    fun manyMarkersAreSentOncePerBatch() {
        load()
        platform.log.clear()
        scene.apply(List(100) { marker("$it") })
        assertEquals(1, platform.log.count { it == "setSource" })
        assertEquals(1, platform.images.size)
    }

    @Test
    fun replacedPictureLeavesTheStyleOnceTheMapHasLetGoOfIt() {
        load()
        repeat(5) { scene.apply(listOf(marker("a", icon = image()))) }
        assertEquals(5, platform.images.size)
        clock += 2.seconds
        scene.apply(listOf(marker("a", at = 1.0, icon = image())))
        // The current one and the one it has just replaced.
        assertEquals(2, platform.images.size)
    }

    private fun shown(source: String) = Regex("\\[([0-9.]+),").findAll(platform.sources.getValue(source))
        .map { it.groupValues[1].toDouble() }.toList().filterIndexed { i, _ -> i % 2 == 0 }

    @Test
    fun movingMarkersAndThoseAboveThemAreShownAtOnce() {
        load()
        fun scene(step: Int) = listOf(
            marker("still", at = 40.0),
            marker("mover", at = step.toDouble(), zIndex = 1f),
            marker("above", at = 50.0, zIndex = 2f),
        )
        scene.apply(scene(0))
        assertEquals(listOf(40.0, 0.0, 50.0), shown(MARKERS))
        for (step in 1..3) scene.apply(scene(step))
        assertEquals(listOf(40.0), shown(MARKERS))
        assertEquals(listOf(3.0, 50.0), shown(MOVING_MARKERS))

        platform.log.clear()
        scene.apply(scene(4))
        // What stands still is not sent again.
        assertEquals(listOf("setSource"), platform.log)
        scene.apply(listOf(marker("still", at = 40.0)))
        assertEquals(emptyList(), shown(MOVING_MARKERS))
    }

    @Test
    fun turnedMarkersAreTappedWhereTheyAreSeen() {
        val clicks = mutableListOf<String>()
        engine.setListener(ClickListener(clicks))
        load()
        // 20 by 10, so upright after a quarter turn.
        val turned = marker("a", icon = image()).copy(rotation = 90f, clickable = true)
        scene.apply(listOf(turned))
        platform.listener?.onTap(ScreenPoint(0.0, 9.0))
        platform.listener?.onTap(ScreenPoint(9.0, 0.0))
        assertEquals(listOf("a", "map"), clicks)

        scene.apply(listOf(turned.copy(isFlat = true)))
        platform.cameraPosition = platform.cameraPosition.copy(bearing = 90.0)
        platform.listener?.onTap(ScreenPoint(9.0, 0.0))
        assertEquals(listOf("a", "map", "a"), clicks)
    }

    @Test
    fun pinsStandUpright() {
        load()
        scene.apply(listOf(marker("a").copy(rotation = 90f, isFlat = true)))
        assertTrue(platform.sources.getValue(MARKERS).contains(""""rotation":0.0,"flat":false"""))
    }

    @Test
    fun longPressPicksUpDraggableMarkersOnly() {
        val events = mutableListOf<String>()
        engine.setListener(ClickListener(events))
        load()
        scene.apply(listOf(marker("fixed", at = 50.0), marker("loose").copy(isDraggable = true)))
        val fingers = checkNotNull(platform.listener)
        assertFalse(fingers.onLongPress(ScreenPoint(50.0, 50.0)))
        assertTrue(events.isEmpty())

        assertTrue(fingers.onLongPress(ScreenPoint(3.0, 2.0)))
        // The marker keeps its distance to the finger.
        fingers.onDrag(ScreenPoint(13.0, 22.0))
        fingers.onDragEnd()
        fingers.onDrag(ScreenPoint(90.0, 80.0))
        assertEquals(listOf("pick loose", "drag 20.0, 10.0", "drop 20.0, 10.0"), events)
    }

    @Test
    fun crowdsMoveInTheBackground() {
        load()
        for (step in 0..5) scene.apply(List(100) { marker("$it", at = step.toDouble()) })
        assertEquals(emptyList(), shown(MOVING_MARKERS))
        assertEquals(100, shown(MARKERS).size)
    }

    @Test
    fun markerOffsetPutsTheAnchorOnThePosition() {
        load()
        scene.apply(listOf(marker("a", icon = image(MarkerAnchor.BottomCenter))))
        assertTrue(platform.sources.getValue(MARKERS).contains(""""offset":[0.0,-5.0]"""))
    }

    @Test
    fun tapsGoToTheTopmostMarkerThenShapesThenTheMap() {
        val events = mutableListOf<String>()
        engine.setListener(ClickListener(events))
        load()
        scene.apply(
            listOf(
                marker("under", zIndex = 1f).copy(clickable = true),
                marker("over", zIndex = 2f).copy(clickable = true),
                line("line").copy(clickable = true),
            ),
        )
        platform.listener?.onTap(ScreenPoint(5.0, 4.0))
        platform.listener?.onTap(ScreenPoint(30.0, 4.0))
        platform.listener?.onTap(ScreenPoint(30.0, 40.0))
        assertEquals(listOf("over", "line", "map"), events)
    }

    @Test
    fun calloutFollowsItsMarkerAndClosesWithATapElsewhere() {
        load()
        val titled = marker("a").copy(title = "Title")
        scene.apply(listOf(titled))
        platform.listener?.onTap(ScreenPoint(0.0, 0.0))
        assertEquals("Title", engine.callout?.marker?.title)
        scene.apply(listOf(titled.copy(title = "New")))
        assertEquals("New", engine.callout?.marker?.title)
        platform.listener?.onTap(ScreenPoint(90.0, 90.0))
        assertNull(engine.callout)

        platform.listener?.onTap(ScreenPoint(0.0, 0.0))
        scene.apply(emptyList())
        assertNull(engine.callout)
    }
}

private class ClickListener(private val events: MutableList<String>) : MapEngineListener {
    override fun onCameraMoveStarted(byGesture: Boolean) = Unit

    override fun onCameraMove(position: CameraPosition) = Unit

    override fun onCameraIdle(position: CameraPosition) = Unit

    override fun onMapClick(position: LatLng) {
        events += "map"
    }

    override fun onMapLongClick(position: LatLng) = Unit

    override fun onObjectClick(id: String) {
        events += id
    }

    override fun onMarkerDragStart(id: String) {
        events += "pick $id"
    }

    override fun onMarkerDrag(id: String, position: LatLng) {
        events += "drag ${position.latitude}, ${position.longitude}"
    }

    override fun onMarkerDragEnd(id: String, position: LatLng) {
        events += "drop ${position.latitude}, ${position.longitude}"
    }
}

/** One degree is one dp. Fails on calls that the real SDKs would reject. */
private class FakePlatform : MapLibrePlatform {
    override var listener: MapLibrePlatform.Listener? = null
    val log = mutableListOf<String>()
    val sources = LinkedHashMap<String, String>()
    val layers = mutableListOf<StyleLayer>()
    val gradientSources = HashSet<String>()
    val images = HashMap<String, MarkerIcon.Image>()
    var styleUrl: String? = null
    var styleLoads = 0
    private var isLoaded = false

    fun layerTypes() = layers.map { it::class.simpleName }

    fun finishLoading() {
        isLoaded = true
        listener?.onStyleLoaded()
    }

    override var cameraPosition = CameraPosition(LatLng(0.0, 0.0), zoom = 3.0)

    override fun applyGestures(settings: MapSettings) = Unit

    override fun setLimits(limits: CameraLimits) = Unit

    override fun setPadding(padding: MapPadding) = Unit

    override fun moveCamera(update: CameraUpdate) = Unit

    override suspend fun animateCamera(update: CameraUpdate, durationMillis: Int) = Unit

    override suspend fun snapshot(): MapSnapshot? = null

    override fun toScreen(position: LatLng) = ScreenPoint(position.longitude, position.latitude)

    override fun toLatLng(point: ScreenPoint) = LatLng(point.y, point.x)

    override fun loadStyle(url: String) {
        styleUrl = url
        styleLoads++
        isLoaded = false
        sources.clear()
        layers.clear()
        images.clear()
    }

    var base: List<BaseLayer> = emptyList()
    val hidden = mutableSetOf<String>()

    override fun baseLayers(): List<BaseLayer> {
        check(isLoaded && layers.isEmpty())
        hidden.clear()
        return base
    }

    override fun setVisible(layerId: String, isVisible: Boolean) {
        call("setVisible")
        check(if (isVisible) hidden.remove(layerId) else hidden.add(layerId)) { "$layerId is like that already" }
    }

    private fun call(name: String) {
        check(isLoaded) { "$name before the style has loaded" }
        log += name
    }

    override fun addSource(id: String, geoJson: String, isImmediate: Boolean, hasGradient: Boolean) {
        if (hasGradient) gradientSources += id
        call("addSource")
        check(sources.put(id, geoJson) == null) { "source $id exists" }
    }

    override fun addTileSource(id: String, tiles: MapObject.Tiles) =
        addSource(id, tiles.url, isImmediate = false, hasGradient = false)

    override fun setSource(id: String, geoJson: String) {
        call("setSource")
        check(sources.put(id, geoJson) != null) { "no source $id" }
    }

    override fun removeSource(id: String) {
        call("removeSource")
        check(layers.none { it.source == id }) { "source $id is in use" }
        checkNotNull(sources.remove(id)) { "no source $id" }
    }

    override fun addLayer(layer: StyleLayer, below: String?) {
        call("addLayer")
        check(layer.source in sources) { "no source ${layer.source}" }
        check(layers.none { it.id == layer.id }) { "layer ${layer.id} exists" }
        val index = if (below == null) layers.size else layers.indexOfFirst { it.id == below }
        check(index >= 0) { "no layer $below" }
        layers.add(index, layer)
    }

    override fun setLayer(layer: StyleLayer) {
        call("setLayer")
        layers[layers.indexOfFirst { it.id == layer.id }] = layer
    }

    override fun removeLayer(id: String) {
        call("removeLayer")
        check(layers.removeAll { it.id == id }) { "no layer $id" }
    }

    override fun addImage(id: String, image: MarkerIcon.Image) {
        call("addImage")
        check(images.put(id, image) == null) { "image $id exists" }
    }

    override fun removeImage(id: String) {
        call("removeImage")
        checkNotNull(images.remove(id)) { "no image $id" }
    }
}
