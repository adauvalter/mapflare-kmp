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

    // `./gradlew :sample:run` opens it in a window. MapLibre needs Java 25 there.
    jvm { compilerOptions { jvmTarget = JvmTarget.JVM_25 } }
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
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.coroutines.swing)
            runtimeOnly(mapLibreForThisComputer())
        }
        iosMain.dependencies {
            implementation(project(":mapflare-apple"))
            implementation(project(":mapflare-google"))
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.dauvalter.mapflare.sample.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        // Everything but the desktop builds without Java 25.
        runCatching { javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }.get() }
            .onSuccess { javaHome = it.metadata.installationPath.asFile.path }
    }
}

tasks.named<Test>("jvmTest") {
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
}

/** Apps choose the native library for the systems they run on, see the README. */
fun mapLibreForThisComputer(): Provider<String> = libs.versions.maplibre.native.ffi.map { version ->
    val system = System.getProperty("os.name").lowercase()
    val (backend, name) = when {
        "mac" in system -> "metal" to "macos"
        "win" in system -> "opengl" to "windows"
        else -> "opengl" to "linux"
    }
    val processor = if (System.getProperty("os.arch") == "aarch64") "arm64" else "x64"
    "org.maplibre.nativeffi:maplibre-native-ffi-runtime-$backend-jvm:$version:natives-$name-$processor"
}
