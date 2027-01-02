import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    macosArm64()

    compilerOptions {
        optIn.add("io.github.onnerb.i18next.InternalI18nextApi")
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(project.dependencies.platform(libs.junit.bom))
            implementation(libs.junit.jupiter)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}

// As in core: native tests read the test data from the disk.
tasks.withType<KotlinNativeTest>().configureEach {
    val data =
        layout.projectDirectory
            .dir("src/testData")
            .asFile.absolutePath
    environment("FIXTURES", data)
    environment("SIMCTL_CHILD_FIXTURES", data)
    // The scenarios were recorded in UTC, and a style that names no zone shows the local time.
    environment("TZ", "UTC")
    environment("SIMCTL_CHILD_TZ", "UTC")
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
    environment("TZ", "UTC")
    systemProperty("user.timezone", "UTC")
    systemProperty(
        "fixtures",
        layout.projectDirectory
            .dir("src/testData")
            .asFile.absolutePath,
    )
}
