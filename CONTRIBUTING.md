# Contributing

## Building and testing

```bash
./gradlew :mapflare-core:jvmTest :mapflare-compose:jvmTest :mapflare-maplibre:testAndroidHostTest
scripts/test-ios.sh mapflare-apple    # needs a booted simulator
scripts/test-ios.sh mapflare-google
scripts/test-ios.sh mapflare-maplibre
```

Code style is checked by ktlint. `./gradlew ktlintFormat` fixes most of it, and this makes Git check every commit:

```bash
git config core.hooksPath .githooks
```

Android sample: put `MAPS_API_KEY=…` into `local.properties`, then run `:sample-android:installDebug`. iOS sample: put `MAPS_API_KEY = …` into `iosApp/Local.xcconfig`, then open `iosApp/iosApp.xcodeproj`.

Compose UI tests of apps must use `androidx.compose.ui.test.v2`. The older API runs coroutines in the middle of effects, so objects can be recreated.

`./gradlew checkKotlinAbi` fails when the public API changes. Run `./gradlew updateKotlinAbi` if you meant it.

## Rules the providers follow

- Object ids are the identity. A changed object with the same id is updated in place. Two objects with one id fail.
- Coordinates are WGS-84. Zoom is Web Mercator with a world `256 * 2^zoom` dp wide.
- `MapProvider.capabilities` lists what differs between SDKs. The native map is available from the engine passed to `onReady`.

## Adding a provider

Implement `MapEngine` (core) for the SDK and `MapProvider` (compose) to host its view. On iOS, `NativeMapHost` shows any `UIView` map. Run the checks of `MapEngineContract` from your tests.

## Releasing

1. Set `VERSION_NAME` in `gradle.properties` and describe the version in `CHANGELOG.md`.
2. Publish a GitHub release with the tag `v<version>`. The workflow checks everything and sends it to Maven Central.
