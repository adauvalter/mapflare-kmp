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
    .package(path: "subpackages/_mapflare-google"),
    .package(path: "subpackages/_mapflare-maplibre"),
    .package(path: "subpackages/_mapflare_google"),
    .package(path: "subpackages/_mapflare_maplibre"),
    .package(path: "subpackages/_sample")
  ],
  targets: [
    .target(
      name: "KotlinMultiplatformLinkedPackage",
      dependencies: [
        .product(name: "_mapflare-google", package: "_mapflare-google"),
        .product(name: "_mapflare-maplibre", package: "_mapflare-maplibre"),
        .product(name: "_mapflare_google", package: "_mapflare_google"),
        .product(name: "_mapflare_maplibre", package: "_mapflare_maplibre"),
        .product(name: "_sample", package: "_sample")
      ]
    )
  ]
)
