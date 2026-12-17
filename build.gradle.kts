import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.attributes.java.TargetJvmEnvironment
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.ktlint)
    alias(libs.plugins.mavenPublish) apply false
}

val ktlintVersion = libs.versions.ktlint.get()

allprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    // Without this Gradle cannot choose between the JVM and Android variants of ktlint's own libraries.
    configurations.matching { it.name.startsWith("ktlint") }.configureEach {
        attributes.attribute(
            TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
            objects.named(TargetJvmEnvironment.STANDARD_JVM),
        )
    }
    configure<KtlintExtension> {
        version.set(ktlintVersion)
        filter { exclude { it.file.path.contains("/build/") } }
    }
}

subprojects {
    group = providers.gradleProperty("GROUP").get()
    version = providers.gradleProperty("VERSION_NAME").get()
}

val libraries = mapOf(
    "mapflare-core" to "Map models, the engine contract, scene diffing and clustering without dependencies",
    "mapflare-compose" to "One Compose Multiplatform map API for several map SDKs",
    "mapflare-google" to "Google Maps provider for Mapflare on Android and iOS",
    "mapflare-apple" to "Apple Maps provider for Mapflare on iOS",
    "mapflare-maplibre" to "MapLibre provider for Mapflare on Android, iOS, the web and the desktop",
    "mapflare-location" to "The user's location for Mapflare on Android, iOS and the web",
    "mapflare-geojson" to "GeoJSON files on a Mapflare map",
    "mapflare-testing" to "A fake map for UI tests and checks for authors of Mapflare providers",
)

configure(subprojects.filter { it.name in libraries }) {
    apply(plugin = "com.vanniktech.maven.publish")
    configure<MavenPublishBaseExtension> {
        publishToMavenCentral()
        // Only the release workflow has the key.
        if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
        pom {
            name = project.name
            description = libraries.getValue(project.name)
            inceptionYear = "2026"
            url = "https://github.com/adauvalter/mapflare-kmp"
            licenses {
                license {
                    name = "Apache-2.0"
                    url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                    distribution = "repo"
                }
            }
            developers {
                developer {
                    id = "adauvalter"
                    name = "Anton Dauwalter"
                    url = "https://github.com/adauvalter"
                }
            }
            scm {
                url = "https://github.com/adauvalter/mapflare-kmp"
                connection = "scm:git:git://github.com/adauvalter/mapflare-kmp.git"
                developerConnection = "scm:git:ssh://git@github.com/adauvalter/mapflare-kmp.git"
            }
        }
    }
    // `./gradlew checkKotlinAbi` compares the public API with the files in api/, `updateKotlinAbi` accepts changes.
    pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        configure<KotlinMultiplatformExtension> {
            @OptIn(ExperimentalAbiValidation::class)
            abiValidation()
        }
    }
    // Otherwise the libraries carry the absolute paths of the machine that built them.
    tasks.withType<KotlinNativeCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xklib-relative-path-base=$rootDir")
    }
    // `./gradlew publishAllPublicationsToLocalTestRepository` fills build/repo, to try the library in another project.
    configure<PublishingExtension> {
        repositories {
            maven(rootProject.layout.buildDirectory.dir("repo")) { name = "localTest" }
        }
    }
}
