// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_unimap-maplibre",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "_unimap-maplibre",
      type: .none,
      targets: ["_unimap-maplibre"]
    )
  ],
  dependencies: [
    .package(
      url: "https://github.com/maplibre/maplibre-gl-native-distribution.git",
      from: "7.1.0"
    )
  ],
  targets: [
    .target(
      name: "_unimap-maplibre",
      dependencies: [
        .product(
          name: "MapLibre",
          package: "maplibre-gl-native-distribution"
        )
      ]
    )
  ]
)
