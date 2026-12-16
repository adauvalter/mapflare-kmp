# Changelog

## 0.2.0 (not released yet)

- `UserLocationMarker` shows the user with accuracy and heading on every SDK, and the camera can follow them.
- `rememberUserLocation()` in the new module `mapflare-location` reads the location on Android and iOS.
- `LatLng.distanceTo` and `LatLng.circle` for distances and circles in metres.
- `contentPadding` of `MapView` keeps the camera target, fitted bounds, the logo and the compass clear of sheets and bars.
- Markers with a picture have a `rotation`, and `isFlat` lays them on the map like a car on a road.
- Markers with `onDrag` or `onDragEnd` can be picked up with a long press and moved.
- `MapSettings.cameraLimits` keeps the camera between two zooms and its target within bounds.
- Lines with `colors` change their color on the way, for example with the pace or the height.
- `Callout` puts any live content over a place on the map, such as a card with a button.
- `CameraState.snapshot` takes a picture of the map.
- Providers implement `MapEngine.setPadding`, and `MapEngineContract` checks it.
- Fixed: on MapLibre, markers that move with the camera no longer tremble, and markers no longer vanish for a frame when an icon changes.

## 0.1.0

First release.

- `MapView` for Compose Multiplatform with Google Maps (Android, iOS), Apple Maps (iOS) and MapLibre (Android, iOS).
- Markers, polylines with dashes, polygons with holes, clicks and callouts.
- Marker icons from painters and from any composable.
- Clustering that looks the same on every SDK.
- A camera that can be read, moved and animated, including fitting bounds across the antimeridian.
- Lines that grow in every frame and avatars that change on the move, shown by a race replay in the sample.
- Map types, traffic and dark maps where the SDK has them, with `capabilities` to ask first.
- `FakeMapProvider` for UI tests and `MapEngineContract` for authors of providers.
