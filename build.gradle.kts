import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}

allprojects {
    group = "io.github.o-nnerb"
    version = "0.1.0-SNAPSHOT"
}

// The library is built with the latest Kotlin and stays consumable from Kotlin 2.2.21, on Java 11 bytecode.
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
                // Rejects JDK APIs newer than Java 11. Also silences the deprecation warning of 2.2.
                freeCompilerArgs.addAll("-Xjdk-release=11", "-Xsuppress-version-warnings")
            }
        }
        tasks.withType<JavaCompile>().configureEach {
            options.release = 11
        }

        // A repository inside build/, only for consumer-check to resolve the library as a user would.
        apply(plugin = "maven-publish")
        configure<PublishingExtension> {
            publications.create<MavenPublication>("maven") {
                from(components["java"])
            }
            repositories.maven {
                name = "consumerCheck"
                url = uri(rootProject.layout.buildDirectory.dir("consumer-repo"))
            }
        }
    }
}
