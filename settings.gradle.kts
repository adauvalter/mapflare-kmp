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
include(":unimap-testing")
include(":unimap-apple")
include(":unimap-google")
