// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_mapflare-google",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "_mapflare-google",
      type: .none,
      targets: ["_mapflare-google"]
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
      name: "_mapflare-google",
      dependencies: [
        .product(
          name: "GoogleMaps",
          package: "ios-maps-sdk"
        )
      ]
    )
  ]
)
