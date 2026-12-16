// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "KotlinMultiplatformLinkedPackage",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "KotlinMultiplatformLinkedPackage",
      type: .none,
      targets: ["KotlinMultiplatformLinkedPackage"]
    )
  ],
  dependencies: [
    .package(path: "subpackages/_sample"),
    .package(path: "subpackages/_unimap-google"),
    .package(path: "subpackages/_unimap-maplibre"),
    .package(path: "subpackages/_unimap_google"),
    .package(path: "subpackages/_unimap_maplibre")
  ],
  targets: [
    .target(
      name: "KotlinMultiplatformLinkedPackage",
      dependencies: [
        .product(name: "_sample", package: "_sample"),
        .product(name: "_unimap-google", package: "_unimap-google"),
        .product(name: "_unimap-maplibre", package: "_unimap-maplibre"),
        .product(name: "_unimap_google", package: "_unimap_google"),
        .product(name: "_unimap_maplibre", package: "_unimap_maplibre")
      ]
    )
  ]
)
