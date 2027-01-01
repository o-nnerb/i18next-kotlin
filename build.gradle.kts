import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.dokka) apply false
}

allprojects {
    group = "io.github.o-nnerb"
    // The release workflow passes the tag name.
    version = providers.gradleProperty("releaseVersion").getOrElse("0.1.0-SNAPSHOT")
}

// The library stays consumable from Kotlin 2.2.21, on Java 11 bytecode.
// It also has to run on Android 8 (API 26), so avoid JDK APIs that are missing there.
subprojects {
    val kotlinConsumer =
        rootProject.libs.versions.kotlin.consumer
            .get()

    plugins.withId("org.jetbrains.kotlin.jvm") {
        configure<KotlinJvmProjectExtension> {
            jvmToolchain(21)
            explicitApi()
            coreLibrariesVersion = kotlinConsumer
            compilerOptions {
                languageVersion = KotlinVersion.KOTLIN_2_2
                apiVersion = KotlinVersion.KOTLIN_2_2
                jvmTarget = JvmTarget.JVM_11
                // Rejects JDK APIs newer than Java 11.
                freeCompilerArgs.add("-Xjdk-release=11")
            }
        }
        publishLibrary()
    }

    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        configure<KotlinMultiplatformExtension> {
            jvmToolchain(21)
            explicitApi()
            coreLibrariesVersion = kotlinConsumer
            compilerOptions {
                languageVersion = KotlinVersion.KOTLIN_2_2
                apiVersion = KotlinVersion.KOTLIN_2_2
            }
            targets.withType<KotlinJvmTarget>().configureEach {
                compilerOptions {
                    jvmTarget = JvmTarget.JVM_11
                    freeCompilerArgs.add("-Xjdk-release=11")
                }
            }
        }
        publishLibrary()
    }
}

fun Project.publishLibrary() {
    tasks.withType<JavaCompile>().configureEach {
        options.release = 11
    }

    // Applied before the publishing plugin, which then puts the generated documentation in the javadoc jar.
    apply(plugin = "org.jetbrains.dokka")
    apply(plugin = "com.vanniktech.maven.publish")
    // A public declaration without KDoc, or a link that resolves to nothing, fails the build.
    configure<DokkaExtension> {
        dokkaPublications.configureEach { failOnWarning = true }
        dokkaSourceSets.configureEach { reportUndocumented = true }
    }
    configure<MavenPublishBaseExtension> {
        // Uploads only: the deployment is released by hand in the Central Portal.
        publishToMavenCentral()
        // Only the release workflow has the key; local builds and consumer-check publish unsigned.
        if (providers.gradleProperty("signingInMemoryKey").isPresent) {
            signAllPublications()
        }
        coordinates(artifactId = "i18next-${project.name}")
        pom {
            name = "i18next-${project.name}"
            description = "Kotlin Multiplatform port of i18next (${project.name} module)"
            url = "https://github.com/o-nnerb/i18next-kotlin"
            licenses {
                license {
                    name = "MIT License"
                    url = "https://opensource.org/licenses/MIT"
                }
            }
            developers {
                developer {
                    id = "o-nnerb"
                    name = "Brenno Giovanini de Moura"
                    url = "https://github.com/o-nnerb"
                }
            }
            scm {
                url = "https://github.com/o-nnerb/i18next-kotlin"
                connection = "scm:git:https://github.com/o-nnerb/i18next-kotlin.git"
                developerConnection = "scm:git:ssh://git@github.com/o-nnerb/i18next-kotlin.git"
            }
        }
    }

    // A repository inside build/, only for consumer-check to resolve the library as a user would.
    configure<PublishingExtension> {
        repositories.maven {
            name = "consumerCheck"
            url = uri(rootProject.layout.buildDirectory.dir("consumer-repo"))
        }
    }
}
