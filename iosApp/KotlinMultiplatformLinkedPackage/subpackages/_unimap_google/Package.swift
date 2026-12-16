// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_unimap_google",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "_unimap_google",
      type: .none,
      targets: ["_unimap_google"]
    )
  ],
  dependencies: [
    .package(
      url: "https://github.com/googlemaps/ios-maps-sdk.git",
      from: "10.15.0"
    )
  ],
  targets: [
    .target(
      name: "_unimap_google",
      dependencies: [
        .product(
          name: "GoogleMaps",
          package: "ios-maps-sdk"
        )
      ]
    )
  ]
)
