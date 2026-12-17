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

    jvm { compilerOptions { jvmTarget = JvmTarget.JVM_11 } }
    android {
        namespace = "com.dauvalter.mapflare.location"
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

    sourceSets {
        commonMain.dependencies {
            api(project(":mapflare-core"))
            api(libs.compose.runtime)
            implementation(libs.compose.ui)
        }
        androidMain.dependencies { implementation(libs.lifecycle.runtime.compose) }
        commonTest.dependencies { implementation(libs.kotlin.test) }
    }
}
