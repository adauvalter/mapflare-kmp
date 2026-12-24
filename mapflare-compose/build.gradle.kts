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
        namespace = "com.dauvalter.mapflare.compose"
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
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(project(":mapflare-core"))
            api(libs.compose.runtime)
            api(libs.compose.ui)
            api(libs.compose.foundation.layout)
            // For drawing zones. The providers need it anyway.
            implementation(libs.compose.foundation)
            implementation(libs.coroutines.core)
        }
        androidMain.dependencies { implementation(libs.lifecycle.runtime.compose) }
        jvmTest.dependencies {
            implementation(project(":mapflare-testing"))
            implementation(libs.kotlin.test)
            implementation(libs.compose.ui.test)
            implementation(libs.compose.foundation)
            implementation(libs.coroutines.swing)
            implementation(compose.desktop.currentOs)
        }
    }
}
