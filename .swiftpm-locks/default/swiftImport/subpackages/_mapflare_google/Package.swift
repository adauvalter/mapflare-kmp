// swift-tools-version: 5.9
import PackageDescription
let package = Package(
  name: "_mapflare_google",
  platforms: [
    .iOS("16.0")
  ],
  products: [
    .library(
      name: "_mapflare_google",
      type: .none,
      targets: ["_mapflare_google"]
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
      name: "_mapflare_google",
      dependencies: [
        .product(
          name: "GoogleMaps",
          package: "ios-maps-sdk"
        )
      ]
    )
  ]
)
