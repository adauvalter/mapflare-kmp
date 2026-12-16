plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
}

subprojects {
    group = providers.gradleProperty("GROUP").get()
    version = providers.gradleProperty("VERSION_NAME").get()
}

// `./gradlew publishAllPublicationsToLocalTestRepository` fills build/repo, to try the library in another project.
configure(subprojects.filter { it.name.startsWith("unimap-") }) {
    apply(plugin = "maven-publish")
    configure<PublishingExtension> {
        repositories {
            maven(rootProject.layout.buildDirectory.dir("repo")) { name = "localTest" }
        }
    }
}
