import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    explicitApi()
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    android {
        namespace = "com.dauvalter.unimap.google"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    iosArm64()
    iosSimulatorArm64()

    swiftPMDependencies {
        iosMinimumDeploymentTarget.set("16.0")
        swiftPackage(
            url = url("https://github.com/googlemaps/ios-maps-sdk.git"),
            // 11.x needs iOS 17.
            version = from("10.15.0"),
            products = listOf(product("GoogleMaps")),
        )
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":unimap-compose"))
            implementation(libs.coroutines.core)
        }
        iosTest.dependencies {
            implementation(project(":unimap-testing"))
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            api(libs.play.services.maps)
            implementation(libs.lifecycle.runtime.compose)
        }
    }
}

// GMSMapView needs an app around it, which this task does not give. Use scripts/test-ios.sh.
tasks.named("iosSimulatorArm64Test") { enabled = false }
