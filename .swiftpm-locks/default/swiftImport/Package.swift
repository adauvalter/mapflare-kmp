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
    .package(path: "subpackages/_unimap_google")
  ],
  targets: [
    .target(
      name: "KotlinMultiplatformLinkedPackage",
      dependencies: [
        .product(name: "_sample", package: "_sample"),
        .product(name: "_unimap-google", package: "_unimap-google"),
        .product(name: "_unimap_google", package: "_unimap_google")
      ]
    )
  ]
)
