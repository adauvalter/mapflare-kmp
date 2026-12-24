# Changelog

## 0.5.0 (not released yet)

- `union`, `intersect` and `minus` join, cut and compare areas, also across the antimeridian.
- `ZoneDrawing` lets the user draw a zone with a finger, the mouse or a pen.
- `Points` shows tens of thousands of dots without clustering them, and finds the one that is tapped.
- `TileFrames` and `rememberFrameAnimation` show tiles that change over time, such as rain radar.

For authors of providers: `MapObject.Points` is a new kind of object, with `PointData.tile` for SDKs that cannot draw circles, and `MapObject.Points.loader` on iOS. `FakeMapEngine` turns screen points into places and can `tap` the map.

## 0.4.0

- Mapflare runs in the browser with Compose for Web (Kotlin/Wasm) and MapLibre. Panels, buttons and callouts lie over the map as everywhere else.
- Mapflare runs on the desktop, on macOS, Windows and Linux, with MapLibre and Java 25.
- `MapSettings` can hide the places, the stops and all names of the map: `isPoiEnabled`, `isTransitEnabled`, `areLabelsEnabled`.
- `GoogleMaps.styled` shows Google Maps in your own design, for a light and a dark map.
- `rememberUserLocation()` works in the browser too. On the desktop it compiles, but there is never a location.

For authors of providers: `NativeMapHost` and `MapGestures` show a map that is an HTML element.

## 0.3.0

- `Mask` covers the whole world except for some areas, for example to show where a service works.
- `Area` is a territory with holes that knows which places lie in it.
- The new module `mapflare-geojson` reads GeoJSON files, and `GeoJsonLayer` shows them in the colors of the file or your own.
- `HeatMap` shows where many points are close together. Its colors adapt to the zoom, and it takes tens of thousands of points.
- `TileLayer` shows your own tiles over the map: weather, relief, old maps. Closer up than the server goes, its last tiles are enlarged.
- `rememberMovement` glides markers between positions that come every few seconds, along a route if there is one.
- `Route` measures a way: the place after some metres, what is left, and the nearest place to a location.
- `decodePolyline` and `encodePolyline` for the compact lines of routing servers, and `Gpx.parse` for GPX files.
- `LatLng.bearingTo` for the direction to another place.
- Fixed: on MapLibre, lines and areas cross the antimeridian instead of going around the world.

For authors of providers: `MapObject.Tiles` and `MapObject.HeatMap` are new kinds of objects, and `isAbove` orders them below all others. `MapObject.Tiles.request`, `HeatData.tile` and `TileLoader` help where an SDK does not enlarge tiles or draw heat maps itself.

## 0.2.0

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
- Fixed: on MapLibre, markers that move with the camera no longer tremble, and markers no longer vanish for a frame when an icon changes.

For apps that update: compile again, because markers, lines and settings have new parameters. In `Marker` with an icon, `rotation` and `isFlat` now come before `zIndex`, which matters only for arguments without names.

For authors of providers:

- `MapEngine.setPadding` is new and required. `MapEngine.snapshot` and the `onMarkerDrag…` calls of `MapEngineListener` are new and optional.
- `MapSettings.cameraLimits` must hold the camera. `MapEngineContract` checks limits and padding.
- `MarkerDrag`, `colorStops`, `takeMapSnapshot` and `toMapSnapshot` help where an SDK lacks something.
- `MapTapRecognizer` lost `ignore`, and its `onLongPress` tells whether it picks something up.
- `FakeMapEngine` projects points, keeps limits, drags markers and returns a picture of your choice.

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
