<div align="center">

# Mapflare

**One map API for Compose Multiplatform. Any map SDK underneath.**

[![CI](https://github.com/adauvalter/mapflare-kmp/actions/workflows/ci.yml/badge.svg)](https://github.com/adauvalter/mapflare-kmp/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Platforms](https://img.shields.io/badge/Android%20%7C%20iOS-0D111B)](#what-works-where)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

[![A race replayed on three maps at once: Google Maps and Apple Maps on iOS, MapLibre on Android](docs/media/race-replay.gif)](docs/media/race-replay.mp4)

One screen, written once. The same race on Google Maps, Apple Maps and MapLibre, on iOS and Android.
[Watch the whole race](docs/media/race-replay.mp4) · [See the code](sample/src/commonMain/kotlin/com/dauvalter/mapflare/sample/race/RaceReplay.kt)

</div>

## Why

Google Maps, Apple Maps and MapLibre each have their own API, their own idea of zoom and their own quirks. Mapflare hides them behind one declarative API that feels like the rest of Compose. Changing the map is a change of one argument:

```kotlin
MapView(provider = MapLibreMaps(), camera = camera) { … }
MapView(provider = AppleMaps, camera = camera) { … }
MapView(provider = GoogleMaps, camera = camera) { … }
```

- 🏃 **Made to move.** Markers keep their identity, so they glide instead of blinking, and lines grow as you go.
- 🎨 **Any composable is a marker.** The avatars above are ordinary Compose code.
- 🎥 **A camera you can direct.** Follow, tilt, turn, fly, or fit a route with `suspend` functions.
- 🫧 **Clustering built in.** Thousands of points, grouped the same way on every map.
- 🧪 **Testable.** A fake map for UI tests, and shared checks that every provider must pass.
- 🚪 **No walls.** The native map is one property away when you need something special.

<table>
  <tr>
    <td width="25%"><img src="docs/media/race-google-ios.png" alt="The chase on a dark Google map"></td>
    <td width="25%"><img src="docs/media/race-apple-maps.png" alt="The chase on Apple Maps with buildings in 3D"></td>
    <td width="25%"><img src="docs/media/race-google-android.png" alt="The sprint to the finish on Google Maps"></td>
    <td width="25%"><img src="docs/media/race-finish-android.png" alt="The line-up behind the finish on MapLibre"></td>
  </tr>
  <tr align="center">
    <td>Google Maps, iOS</td>
    <td>Apple Maps, iOS</td>
    <td>Google Maps, Android</td>
    <td>MapLibre, Android</td>
  </tr>
</table>

### Build a route

<img align="right" width="270" src="docs/media/route-builder.gif" alt="Tapping a route together, sliding along its hills and changing the map">

The sample also plans routes. Tap the map and the way there follows the streets. Slide along the hills and a dot shows where they are. Change the map and the route stays.

It takes a tap handler, a line for every leg and a marker for every stop: [see the code](sample/src/commonMain/kotlin/com/dauvalter/mapflare/sample/builder/RouteBuilder.kt).

<br clear="right">

## Quick start

A runner on a route, in full:

```kotlin
val camera = rememberCameraState(route.first(), zoom = 15.0)
val avatar = rememberMarkerIcon { Avatar(runner) }

MapView(provider = MapLibreMaps(), camera = camera) {
    Polyline(id = "route", points = route, color = Color.Gray, width = 6.dp)
    Polyline(id = "done", points = route.take(progress), color = Color.Green, width = 6.dp)
    if (avatar != null) {
        Marker(id = runner.id, position = runner.position, icon = avatar, onClick = { select(runner) })
    }
}

// Change the state, the map follows. Move the camera when you like:
LaunchedEffect(selected) {
    camera.animateTo(CameraPosition(selected.position, zoom = 16.5, bearing = 280.0, tilt = 50.0))
}
```

## Installation

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.dauvalter.mapflare:mapflare-maplibre:0.5.0") // Android, iOS, web, desktop
            implementation("com.dauvalter.mapflare:mapflare-google:0.5.0") // Android, iOS
            implementation("com.dauvalter.mapflare:mapflare-location:0.5.0") // only for the user's location
            implementation("com.dauvalter.mapflare:mapflare-geojson:0.5.0") // only for GeoJSON files
        }
        iosMain.dependencies {
            implementation("com.dauvalter.mapflare:mapflare-apple:0.5.0")
        }
    }
}
```

Take only the providers you need. Mapflare is built with Kotlin 2.5 and Compose Multiplatform 1.13, and needs Android 7 (API 24) or iOS 16. MapLibre and Google Maps need [some setup on iOS](#maplibre-setup).

## What works where

| | MapLibre | Apple Maps | Google Maps |
| :--- | :---: | :---: | :---: |
| Android | ✅ | – | ✅ |
| iOS 16+ | ✅ | ✅ | ✅ |
| Web (Wasm), from 0.4.0 | ✅ | – | – |
| Desktop, from 0.4.0 | ✅ | – | – |
| Needs a key | no | no | yes |
| Markers, lines, areas, clusters | ✅ | ✅ | ✅ |
| The user's location, following | ✅ | ✅ | ✅ |
| Own map design | ✅ | – | ✅ |
| Without places and stops | ✅ | ✅ | ✅ |
| Without any names | ✅ | – | ✅ |
| Satellite | with your style | ✅ | ✅ |
| Traffic | – | ✅ | ✅ |
| Dark map | ✅ | ✅ | ✅ ¹ |

¹ On Android it needs up-to-date Google Play services. Older ones show the light map.

## Marker icons

```kotlin
// From a painter. Markers that use one icon share one native picture.
val bus = rememberMarkerIcon(painterResource(Res.drawable.bus), DpSize(32.dp, 32.dp), anchor = MarkerAnchor.Center)

// From any content, kept up to date. Null until the first picture is ready.
val price = rememberMarkerIcon { PriceTag("12 €") }

MapView(provider, camera) {
    buses.forEach { Marker(id = it.id, position = it.position, icon = bus) }
    if (price != null) Marker(id = "hotel", position = hotel, icon = price)
}
```

Create shared icons outside the loop. Every call with content takes its own picture.

Turn a picture with `rotation`. With `isFlat` it lies on the map, turns and tilts with it, and `rotation` is the direction from north:

```kotlin
Marker("car", car.position, carIcon, rotation = car.heading, isFlat = true)
```

## A quieter map

![The same place with everything, without places and stops, and without names](docs/media/map-look.png)

```kotlin
MapView(provider, camera, settings = MapSettings(isPoiEnabled = false, isTransitEnabled = false))
```

Shops, restaurants and stops compete with your own markers. Turn them off, or with `areLabelsEnabled = false` all names as well. Apple Maps always shows the names of streets and cities.

For your own colors give MapLibre another [style](#maplibre-setup) and Google Maps its [JSON](https://developers.google.com/maps/documentation/android-sdk/style-reference):

```kotlin
val maps = GoogleMaps.styled(GoogleMapStyles(light = lightJson, dark = darkJson))
```

## Camera limits

```kotlin
MapView(
    provider = provider,
    camera = camera,
    settings = MapSettings(cameraLimits = CameraLimits(minZoom = 10.0, maxZoom = 17.0, bounds = berlin)),
)
```

Neither fingers nor code get the camera out of the limits. `bounds` hold the middle of the map, so what lies just outside can still be seen at the edges.

## Zones and GeoJSON

<img align="right" width="220" src="docs/media/zone.png" alt="Everything outside the zone of a scooter service is dark">

```kotlin
val zone = GeoJson.parse(file)

MapView(provider, camera, onMapClick = { mayPark = zone.areas.any { area -> it in area } }) {
    // Covers the whole world except for the zone.
    Mask("zone", zone.areas, outlineColor = Color.Green)
    // Or shows what is in the file, in its colors.
    GeoJsonLayer(zone, onClick = { feature -> select(feature.string("name")) })
}
```

`Mask` is made for sharing and delivery services. Holes of a zone, such as parks, are covered too. The areas may touch but should not overlap.

`GeoJson` is in its own module, `mapflare-geojson`. It reads points, lines and areas with their properties, and the colors that geojson.io writes. Areas from anywhere else work as well, just pass an `Area`.

<br clear="right">

## Drawing and joining zones

<img align="right" width="220" src="docs/media/dots.png" alt="2000 scooters as dots, one of them tapped, and a zone drawn by hand that joins the old one">

```kotlin
var zones by remember { mutableStateOf(listOf(serviceArea)) }

MapView(provider, camera) {
    Mask("zone", zones)
    if (isDrawing) ZoneDrawing(onDrawn = { zones = (zones + it).union() })
}
```

`ZoneDrawing` lets the user circle an area with a finger, the mouse or a pen. While it is shown, touches draw instead of moving the map, so show it only after a button. The line closes when the finger lifts, and is smoothed. A figure eight gives two areas, and a scribble gives none.

`union` joins areas that overlap or touch, `intersect` keeps what they share, and `minus` cuts one out of another. The results may have holes or fall into several areas. They work on the map's own flat picture of the earth, so borders look the same before and after, also across the antimeridian. Tens of zones with hundreds of corners take a few milliseconds.

<br clear="right">

## Thousands of dots

```kotlin
MapView(provider, camera) {
    Points("scooters", scooters, position = { it.position }, color = { if (it.battery < 25) Orange else Green }) {
        selected = it
    }
}
```

For all scooters of a city, all stops or all sightings, where markers would be too many and clusters would hide too much. Tens of thousands stay smooth. MapLibre draws them as circles, for Google and Apple Maps Mapflare draws tiles as sharp as the screen, whose dots grow and shrink a little while zooming. A tap near a dot gives its item, other taps go to the map.

Dots have no pictures and no callouts: show a `Marker` or a `Callout` for the one that is selected.

## Heat maps

<img align="right" width="300" src="docs/media/heat-map.png" alt="Where most trips of a scooter service begin">

```kotlin
MapView(provider, camera) {
    HeatMap("demand", points = trips.map { it.start })
}
```

Shows where many points are close together: runs, rides, orders. The place with the most points is the hottest one at every zoom, so there is nothing to tune. `weights` make some points count more, and `radius` and `colors` change the look. Tens of thousands of points are fine.

It looks nearly the same on every SDK: MapLibre draws it itself, for the others Mapflare does it in the same way.

<br clear="right">

## Your own tiles

<img align="right" width="220" src="docs/media/tiles.jpg" alt="Europe at night, from tiles by NASA">

```kotlin
MapView(provider, camera) {
    TileLayer("rain", url = "https://example.com/rain/{z}/{x}/{y}.png", maxZoom = 12, alpha = 0.6f)
}
```

For weather, relief or old maps, from any server with Web Mercator tiles. They lie over the map but below your lines, areas and markers. Closer up than `maxZoom`, the last tiles are enlarged, on every SDK. Show the credits that the server asks for.

The picture shows the lights of Europe. We acknowledge the use of imagery provided by services from NASA's [Global Imagery Browse Services (GIBS)](https://nasa-gibs.github.io/gibs-api-docs/), part of NASA's Earth Science Data and Information System (ESDIS).

<br clear="right">

### Tiles that change over time

<img align="right" width="220" src="docs/media/clouds.gif" alt="The clouds over Europe and Africa, day after day">

```kotlin
val animation = rememberFrameAnimation(frames.size)

MapView(provider, camera) {
    TileFrames("radar", frames, animation.frame, maxZoom = 7, alpha = 0.7f)
}
```

For rain radar, clouds or traffic over time: one url per frame. `rememberFrameAnimation` steps through them and waits a little on the newest. Set `frame` yourself for a slider, and `isPlaying` to pause. The next frames are on the map already, invisible, so nothing blinks when they come.

The sample shows a picture a day by the NOAA-20 satellite, also from NASA's GIBS.

<br clear="right">

## Routes and smooth movement

<img align="right" width="220" src="docs/media/courier.gif" alt="A car drives along its route while the way left gets shorter">

```kotlin
val route = remember { Route(decodePolyline(answer.geometry)) }
// Comes every few seconds. The car glides in between, around the corners of its route.
val car = rememberMovement(courier.position, route = route)

MapView(provider, camera) {
    Polyline("left", route.part(from = car.routeDistance ?: 0.0))
    Marker("car", car.position, carIcon, rotation = car.heading?.toFloat() ?: 0f, isFlat = true)
}
```

`rememberMovement` works for anything that moves, also without a route. With one, it evens out the noise of GPS, and `routeDistance` tells how far it is. The car is shown a little more than one position late, so that it neither stops nor jerks when the next one takes longer.

`Route` answers the usual questions in metres:

```kotlin
val here = route.nearest(location.position)
val left = route.length - here.distance
val isLost = here.deviation > 50
val firstKilometre = route.part(to = 1000.0)
```

`decodePolyline` reads the compact lines of Google, OSRM and Valhalla, and `Gpx.parse` the files of watches and bike computers.

<br clear="right">

## Cards over a place

<img align="right" width="260" src="docs/media/callout.png" alt="A card with height and slope over a route">

```kotlin
MapView(provider, camera) {
    Marker("cafe", cafe.position, onClick = { isOpen = true })
    if (isOpen) {
        Callout(cafe.position, offset = DpOffset(0.dp, (-40).dp)) {
            CafeCard(cafe, onClose = { isOpen = false })
        }
    }
}
```

A `Callout` holds any live Compose content: buttons, lists, animations. It moves with the map, keeps its size and is cut off at the edge of the map. For many places at once use markers, they are much faster.

<br clear="right">

## A picture of the map

```kotlin
val picture: ImageBitmap? = camera.snapshot()
```

Shows what the map shows at that moment, with markers and lines, for a list of routes or to share. Callouts are not on it. Put the credits of the map data next to the picture, most licenses want that.

## Lines that change color

<img align="right" width="220" src="docs/media/route-slope.png" alt="A route that is red uphill and blue downhill">

```kotlin
MapView(provider, camera) {
    Polyline(
        id = "run",
        points = run.map { it.position },
        colors = run.map { paceColor(it.pace) },
    )
}
```

Give every point a color, by pace, height or heart rate. Between the points the colors blend. Google Maps on Android needs up-to-date Google Play services for it, older ones draw the line in its first color.

<br clear="right">

## Moving markers by hand

```kotlin
var stop by remember { mutableStateOf(start) }

MapView(provider, camera) {
    Marker("stop", stop, onDragEnd = { stop = it })
}
```

A long press picks the marker up. `onDrag` tells every position on the way, `onDragEnd` the last one. If you do not keep it, the marker goes back.

## Clustering

<img align="right" width="240" src="docs/media/clusters.png" alt="5000 points in clusters">

```kotlin
MapView(provider, camera) {
    Clustered(bikes, id = { it.id }, position = { it.position }) { bike ->
        Marker(id = bike.id, position = bike.position, icon = bikeIcon)
    }
}
```

Items that would overlap become one marker, the same on every SDK, and a tap on it zooms in until it falls apart. Pass `clusterContent` for another look or click. Only what is near the visible part of the map is composed. Lists of more than 300 items are grouped in the background. Items on both sides of the antimeridian do not merge.

## The user's location

<img align="right" width="220" src="docs/media/user-location.gif" alt="The map follows the user and turns with them">

```kotlin
val location by rememberUserLocation()
var follow by remember { mutableStateOf(UserLocationFollow.Position) }

MapView(provider, camera) {
    location?.let {
        UserLocationMarker(it, follow = follow, onFollowEnd = { follow = UserLocationFollow.Off })
    }
}
```

The dot, its circle of accuracy and the beam look the same on every SDK. The camera can follow the user or also turn with them, until a finger moves the map.

`rememberUserLocation()` is in its own module, `mapflare-location`, so that apps without it need no permission. It needs no Google Play services. Your app asks for the permission: `ACCESS_COARSE_LOCATION` or `ACCESS_FINE_LOCATION` on Android, `NSLocationWhenInUseUsageDescription` on iOS. Locations from anywhere else work as well, just pass a `UserLocation`.

<br clear="right">

## Sheets and bars over the map

<img align="right" width="200" src="docs/media/map-padding.png" alt="A route fitted above a tall panel">

```kotlin
MapView(
    provider = provider,
    camera = camera,
    contentPadding = PaddingValues(bottom = sheetHeight),
)
```

The map fills its whole size, but the camera looks at the middle of what is not covered. Bounds are fitted into that part, and the logo and the compass of the SDK move there too. When the sheet opens, the camera target stays in view.

<br clear="right">

## MapLibre setup

MapLibre draws maps from the server that its style names. `MapLibreMaps()` uses the free [OpenFreeMap](https://openfreemap.org) styles and needs no key. Pass your own for another server, a satellite map or your own design, and follow that server's terms:

```kotlin
val maps = MapLibreMaps(MapLibreStyles(standard = "https://…/style.json", dark = "https://…/dark.json"))
```

On iOS link the SDK to your Xcode project as described for Google Maps. It is a dynamic framework, so the app's runpath must contain `@executable_path/Frameworks`, as it does in Xcode's templates.

## Maps in the browser

From version 0.4.0 the same code runs in Compose for Web with the `wasmJs` target and MapLibre. There is nothing to add to the page:

```kotlin
fun main() = ComposeViewport {
    MapView(MapLibreMaps(), rememberCameraState(LatLng(52.52, 13.40)), Modifier.fillMaxSize())
}
```

MapLibre GL JS draws the map below the canvas of Compose, and Mapflare cuts a hole for it. So your panels and buttons may lie over the map, but a map inside a layer with its own transparency or shape stays empty. Try the sample with `./gradlew :sample:wasmJsBrowserDevelopmentRun`. It is tested in Chrome, Firefox and WebKit, the engine of Safari.

## Maps on the desktop

From version 0.4.0 maps run in Compose for Desktop with the `jvm` target and MapLibre. It needs Java 25, and the native library of every system your app runs on:

```kotlin
jvmMain.dependencies {
    val maplibre = "org.maplibre.nativeffi:maplibre-native-ffi-runtime"
    runtimeOnly("$maplibre-metal-jvm:0.202611.0:natives-macos-arm64") // also natives-macos-x64
    runtimeOnly("$maplibre-opengl-jvm:0.202611.0:natives-windows-x64") // also natives-windows-arm64
    runtimeOnly("$maplibre-opengl-jvm:0.202611.0:natives-linux-x64") // also natives-linux-arm64
}

compose.desktop.application {
    jvmArgs += "--enable-native-access=ALL-UNNAMED"
}
```

Drag to move the map and turn the wheel to zoom. Drag with the right button or with Ctrl to turn and tilt it. The map is a picture inside Compose, so everything can lie over it and it can have any shape. Try the sample with `./gradlew :sample:run`.

It is tested on macOS, on Linux for x64 and ARM, and on Windows for x64. Windows on ARM needs the next release of the desktop library of MapLibre, which is young and may still change.

## Google Maps setup

- **Android:** put the key into the `com.google.android.geo.API_KEY` metadata of the manifest.
- **iOS:** call `GoogleMaps.provideApiKey(key)` when the app starts. The SDK comes through Kotlin's SwiftPM import, which is Alpha and needs Kotlin 2.5. Link it to your Xcode project once, and again when Gradle asks:

```bash
XCODEPROJ_PATH="$PWD/iosApp/iosApp.xcodeproj" ./gradlew :shared:integrateLinkagePackage
```

## Modules

| Module | Purpose | Targets |
| :--- | :--- | :--- |
| `mapflare-core` | Models, `Route`, GPX files, `MapEngine` contract, scene diffing, hit testing. No dependencies. | Android, iOS, Web, JVM |
| `mapflare-compose` | `MapView`, `CameraState`, `Marker`, `Polyline`, `Polygon` | Android, iOS, Web, JVM |
| `mapflare-google` | `GoogleMaps` provider | Android, iOS 16+ |
| `mapflare-apple` | `AppleMaps` provider | iOS |
| `mapflare-maplibre` | `MapLibreMaps` provider for any vector map style | Android, iOS 16+, Web, Desktop |
| `mapflare-location` | `rememberUserLocation()` from the sensors of the device | Android, iOS, Web |
| `mapflare-geojson` | `GeoJson` files and `GeoJsonLayer` | Android, iOS, Web, JVM |
| `mapflare-testing` | `FakeMapProvider` for UI tests, `MapEngineContract` for provider authors | Android, iOS, Web, JVM |

## Not there yet

Google and Apple Maps in the browser and on the desktop.

## Contributing

Ideas, bugs and new providers are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build and test Mapflare and how a provider works.

## Credits

The race, the racers, the courier and their times are invented. Their ways are made with data from [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors. The maps in the pictures come from [OpenFreeMap](https://openfreemap.org), © [OpenMapTiles](https://openmaptiles.org), data from OpenStreetMap, from Apple Maps and from Google Maps. The route builder asks the [FOSSGIS routing service](https://routing.openstreetmap.de), which uses OpenStreetMap data, for streets and [Open-Meteo](https://open-meteo.com) for heights.

## License

Apache 2.0. The map SDKs and map servers have their own terms.
