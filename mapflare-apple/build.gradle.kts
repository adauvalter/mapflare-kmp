plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    explicitApi()

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":mapflare-compose"))
            implementation(libs.coroutines.core)
        }
        iosTest.dependencies {
            implementation(project(":mapflare-testing"))
            implementation(libs.kotlin.test)
        }
    }
}

// MKMapView crashes in the bare process this task starts. Use scripts/test-ios.sh.
tasks.named("iosSimulatorArm64Test") { enabled = false }
