pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "mapflare-kmp"

include(":mapflare-core")
include(":mapflare-compose")
include(":mapflare-google")
include(":mapflare-apple")
include(":mapflare-maplibre")
include(":mapflare-location")
include(":mapflare-geojson")
include(":mapflare-testing")
include(":sample")
include(":sample-android")
