import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Must match kotlin-consumer in gradle/libs.versions.toml; the check below enforces it.
    id("org.jetbrains.kotlin.jvm") version "2.2.21"
}

val kotlinConsumer: String =
    libs.versions.kotlin.consumer
        .get()
check(kotlinConsumer == "2.2.21") {
    "The consumer plugin version differs from kotlin-consumer"
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}

// Resolution fails if a module needs more than Java 11.
tasks.withType<JavaCompile>().configureEach {
    options.release = 11
}

dependencies {
    implementation("io.github.o-nnerb:i18next-formatters:0.1.0-SNAPSHOT")
    implementation("io.github.o-nnerb:i18next-http:0.1.0-SNAPSHOT")
    implementation("io.github.o-nnerb:i18next-icu:0.1.0-SNAPSHOT")
}
