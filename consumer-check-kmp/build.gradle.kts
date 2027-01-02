// Linking is the point: Kotlin/Native only reads a library built by its own version or an older one, and some of
// that shows only when a binary is made.
plugins {
    // Must match kotlin-consumer in gradle/libs.versions.toml; the check below enforces it.
    id("org.jetbrains.kotlin.multiplatform") version "2.2.21"
}

check(
    libs.versions.kotlin.consumer
        .get() == "2.2.21",
) {
    "The consumer plugin version differs from kotlin-consumer"
}

kotlin {
    jvmToolchain(21)
    jvm()
    iosArm64()
    iosSimulatorArm64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation("io.github.o-nnerb:i18next-formatters:0.1.0-SNAPSHOT")
            implementation("io.github.o-nnerb:i18next-http:0.1.0-SNAPSHOT")
            implementation("io.github.o-nnerb:i18next-icu:0.1.0-SNAPSHOT")
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
