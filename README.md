# Mapflare

[![CI](https://github.com/adauvalter/mapflare-kmp/actions/workflows/ci.yml/badge.svg)](https://github.com/adauvalter/mapflare-kmp/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

One map API for Compose Multiplatform, drawn by Google Maps, Apple Maps or MapLibre. Markers, lines, areas, clusters and the camera behave the same on each, so changing the map SDK is a change of one argument.

Version 0.1 is an early release: the API may still change between minor versions.

```kotlin
val camera = rememberCameraState(LatLng(52.52, 13.40), zoom = 12.0)

MapView(provider = GoogleMaps, camera = camera) {
    Marker(id = "stop", position = stop, onClick = { /* … */ })
    Polyline(id = "route", points = route, width = 4.dp)
}

scope.launch { camera.animateTo(bounds, padding = 24.dp) }
```

## Installation

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.dauvalter.mapflare:mapflare-maplibre:0.1.0") // Android, iOS
            implementation("com.dauvalter.mapflare:mapflare-google:0.1.0") // Android, iOS
        }
        iosMain.dependencies {
            implementation("com.dauvalter.mapflare:mapflare-apple:0.1.0")
        }
    }
}
```

Take only the providers you need. Mapflare is built with Kotlin 2.5 and Compose Multiplatform 1.13, and needs Android 7 (API 24) or iOS 16. MapLibre and Google Maps need [some setup on iOS](#maplibre-setup).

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

## Clustering

```kotlin
MapView(provider, camera) {
    Clustered(bikes, id = { it.id }, position = { it.position }) { bike ->
        Marker(id = bike.id, position = bike.position, icon = bikeIcon)
    }
}
```

Items that would overlap become one marker, the same on every SDK, and a tap on it zooms in until it falls apart. Pass `clusterContent` for another look or click. Only what is near the visible part of the map is composed. Lists of more than 300 items are grouped in the background. Items on both sides of the antimeridian do not merge.

## Modules

| Module | Purpose | Targets |
| :--- | :--- | :--- |
| `mapflare-core` | Models, `MapEngine` contract, scene diffing, hit testing. No dependencies. | Android, iOS, JVM |
| `mapflare-compose` | `MapView`, `CameraState`, `Marker`, `Polyline`, `Polygon` | Android, iOS, JVM |
| `mapflare-google` | `GoogleMaps` provider | Android, iOS 16+ |
| `mapflare-apple` | `AppleMaps` provider | iOS |
| `mapflare-maplibre` | `MapLibreMaps` provider for any vector map style | Android, iOS 16+ |
| `mapflare-testing` | `FakeMapProvider` for UI tests, `MapEngineContract` for provider authors | Android, iOS, JVM |

## MapLibre setup

MapLibre draws maps from the server that its style names. `MapLibreMaps()` uses the free [OpenFreeMap](https://openfreemap.org) styles and needs no key. Pass your own for another server, a satellite map or your own design, and follow that server's terms:

```kotlin
val maps = MapLibreMaps(MapLibreStyles(standard = "https://…/style.json", dark = "https://…/dark.json"))
```

On iOS link the SDK to your Xcode project as described for Google Maps. It is a dynamic framework, so the app's runpath must contain `@executable_path/Frameworks`, as it does in Xcode's templates.

## Google Maps setup

- **Android:** put the key into the `com.google.android.geo.API_KEY` metadata of the manifest.
- **iOS:** call `GoogleMaps.provideApiKey(key)` when the app starts. The SDK comes through Kotlin's SwiftPM import, which is Alpha and needs Kotlin 2.5. Link it to your Xcode project once, and again when Gradle asks:

```bash
XCODEPROJ_PATH="$PWD/iosApp/iosApp.xcodeproj" ./gradlew :shared:integrateLinkagePackage
```

## Rules the providers follow

- Object ids are the identity. A changed object with the same id is updated in place. Two objects with one id fail.
- Coordinates are WGS-84. Zoom is Web Mercator with a world `256 * 2^zoom` dp wide.
- `MapProvider.capabilities` lists what differs between SDKs. The native map is available from the engine passed to `onReady`.

## Adding a provider

Implement `MapEngine` (core) for the SDK and `MapProvider` (compose) to host its view. On iOS, `NativeMapHost` shows any `UIView` map. Run the checks of `MapEngineContract` from your tests.

## Not there yet

The user's location, marker rotation and dragging, GeoJSON layers, map padding, and desktop and web maps. Google Maps on Android has been tested less than the others.

## Developing

```bash
./gradlew :mapflare-core:jvmTest :mapflare-compose:jvmTest :mapflare-maplibre:testAndroidHostTest
scripts/test-ios.sh mapflare-apple    # needs a booted simulator
scripts/test-ios.sh mapflare-google
scripts/test-ios.sh mapflare-maplibre
```

Code style is checked by ktlint. `./gradlew ktlintFormat` fixes most of it, and this makes Git check every commit:

```bash
git config core.hooksPath .githooks
```

Android sample: put `MAPS_API_KEY=…` into `local.properties`, then run `:sample-android:installDebug`. iOS sample: put `MAPS_API_KEY = …` into `iosApp/Local.xcconfig`, then open `iosApp/iosApp.xcodeproj`.

Compose UI tests of apps must use `androidx.compose.ui.test.v2`. The older API runs coroutines in the middle of effects, so objects can be recreated.

`./gradlew checkKotlinAbi` fails when the public API changes. Run `./gradlew updateKotlinAbi` if you meant it.

## Releasing

1. Set `VERSION_NAME` in `gradle.properties` and describe the version in `CHANGELOG.md`.
2. Publish a GitHub release with the tag `v<version>`. The workflow checks everything and sends it to Maven Central.

## License

Apache 2.0. The map SDKs and map servers have their own terms.
