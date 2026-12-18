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

    // MapLibre's library for the desktop needs Java 25.
    jvm { compilerOptions { jvmTarget = JvmTarget.JVM_25 } }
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
        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)
            runtimeOnly(mapLibreForThisComputer())
        }
        jvmMain.dependencies { api(libs.maplibre.native.ffi) }
        wasmJsMain.dependencies {
            // Version 6 needs its worker as a file of its own, which every app would have to set up.
            npm("maplibre-gl", libs.versions.maplibre.js.get())
        }
        wasmJsTest.dependencies {
            // For tests in WebKit, see karma.config.d.
            npmDev("karma-webkit-launcher", libs.versions.karma.webkit.launcher.get())
            npmDev("playwright", libs.versions.playwright.get())
        }
    }
}

// MLNMapView needs an app around it, which this task does not give. Use scripts/test-ios.sh.
tasks.named("iosSimulatorArm64Test") { enabled = false }

// The browser is chosen in karma.config.d, so a test in one browser does not stand for the others.
tasks.named("wasmJsBrowserTest") {
    inputs.property("browser", providers.environmentVariable("MAPFLARE_BROWSER").orElse("chrome"))
}

tasks.named<Test>("jvmTest") {
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs("--enable-native-access=ALL-UNNAMED")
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
