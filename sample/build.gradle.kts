import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.dauvalter.mapflare.sample"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
        withHostTest {}
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Sample"
            isStatic = true
        }
    }

    // `./gradlew :sample:wasmJsBrowserDevelopmentRun` shows it at http://localhost:8080.
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":mapflare-compose"))
            implementation(project(":mapflare-location"))
            implementation(project(":mapflare-geojson"))
            implementation(project(":mapflare-maplibre"))
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
        androidMain.dependencies {
            implementation(project(":mapflare-google"))
            implementation(libs.androidx.activity.compose)
        }
        iosMain.dependencies {
            implementation(project(":mapflare-apple"))
            implementation(project(":mapflare-google"))
        }
    }
}
