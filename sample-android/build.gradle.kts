import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

/** From .env, see CONTRIBUTING.md, or from the environment. */
val mapsApiKey: String = providers
    .fileContents(rootProject.layout.projectDirectory.file(".env"))
    .asText
    .map { text -> Properties().apply { load(text.reader()) }.getProperty("MAPS_API_KEY").orEmpty() }
    .orElse(providers.environmentVariable("MAPS_API_KEY"))
    .orNull
    .orEmpty()
    .ifBlank { "MISSING" }

android {
    namespace = "com.dauvalter.mapflare.sample.android"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }
    defaultConfig {
        applicationId = "com.dauvalter.mapflare.sample"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.compileSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        manifestPlaceholders["mapsApiKey"] = mapsApiKey
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":sample"))
    implementation(libs.androidx.activity.compose)
}
