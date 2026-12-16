// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_mapflare-maplibre",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "_mapflare-maplibre",
      type: .none,
      targets: ["_mapflare-maplibre"]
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
      name: "_mapflare-maplibre",
      dependencies: [
        .product(
          name: "MapLibre",
          package: "maplibre-gl-native-distribution"
        )
      ]
    )
  ]
)
