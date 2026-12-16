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

rootProject.name = "kmp-unimap"

include(":unimap-core")
include(":unimap-compose")
include(":unimap-google")
include(":unimap-apple")
include(":unimap-maplibre")
include(":unimap-testing")
include(":sample")
include(":sample-android")
