import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    explicitApi()

    android {
        namespace = "com.dauvalter.mapflare.maplibre"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
        withHostTest {}
    }
    iosArm64()
    iosSimulatorArm64()
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        // Tests with Compose need it.
        binaries.executable()
    }

    swiftPMDependencies {
        iosMinimumDeploymentTarget.set("16.0")
        swiftPackage(
            url = url("https://github.com/maplibre/maplibre-gl-native-distribution.git"),
            version = from("7.1.0"),
            products = listOf(product("MapLibre")),
        )
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":mapflare-compose"))
            implementation(libs.compose.foundation)
            implementation(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(project(":mapflare-testing"))
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies { api(libs.maplibre.android) }
        wasmJsMain.dependencies {
            // Version 6 needs its worker as a file of its own, which every app would have to set up.
            npm("maplibre-gl", libs.versions.maplibre.js.get())
        }
    }
}

// MLNMapView needs an app around it, which this task does not give. Use scripts/test-ios.sh.
tasks.named("iosSimulatorArm64Test") { enabled = false }
