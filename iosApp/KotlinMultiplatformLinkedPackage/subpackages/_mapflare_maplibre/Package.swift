// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_mapflare_maplibre",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "_mapflare_maplibre",
      type: .none,
      targets: ["_mapflare_maplibre"]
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
      name: "_mapflare_maplibre",
      dependencies: [
        .product(
          name: "MapLibre",
          package: "maplibre-gl-native-distribution"
        )
      ]
    )
  ]
)
