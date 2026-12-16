import org.gradle.api.attributes.java.TargetJvmEnvironment
import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.ktlint)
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

// `./gradlew publishAllPublicationsToLocalTestRepository` fills build/repo, to try the library in another project.
configure(subprojects.filter { it.name.startsWith("unimap-") }) {
    apply(plugin = "maven-publish")
    configure<PublishingExtension> {
        repositories {
            maven(rootProject.layout.buildDirectory.dir("repo")) { name = "localTest" }
        }
    }
}
