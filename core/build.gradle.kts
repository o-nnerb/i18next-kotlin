import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// The tables are source code: Kotlin/Native has no classpath to read them from.
val generateTables =
    tasks.register("generateTables") {
        val tables =
            mapOf(
                "CLDR_PLURALS" to layout.projectDirectory.file("data/cldr-plurals.tsv").asFile,
                "BCP47_ALIASES" to layout.projectDirectory.file("data/bcp47-aliases.tsv").asFile,
            )
        val directory = layout.buildDirectory.dir("generated/tables")
        inputs.files(tables.values)
        outputs.dir(directory)
        doLast {
            val constants =
                tables.entries.joinToString("\n") { (name, file) ->
                    val text =
                        file
                            .readText()
                            .replace("\\", "\\\\")
                            .replace("\"", "\\\"")
                            .replace("$", "\\$")
                            .replace("\t", "\\t")
                            .replace("\n", "\\n")
                    "internal const val $name: String = \"$text\"\n"
                }
            val target = directory.get().file("io/github/onnerb/i18next/Tables.kt").asFile
            target.parentFile.mkdirs()
            target.writeText("// Generated from core/data.\npackage io.github.onnerb.i18next\n\n$constants")
        }
    }

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    macosArm64()

    // The modules of this library share a few declarations.
    compilerOptions {
        optIn.add("io.github.onnerb.i18next.InternalI18nextApi")
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateTables)
            dependencies {
                api(libs.coroutines.core)
                api(libs.serialization.json)
            }
        }
        commonTest {
            // The scenario runner is also compiled by android-check, which runs it on a device.
            kotlin.srcDir("src/conformance/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.coroutines.test)
            }
        }
        jvmTest {
            resources.srcDir("src/testData")
            dependencies {
                implementation(project.dependencies.platform(libs.junit.bom))
                implementation(libs.junit.jupiter)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
    }
}

// Native tests have no classpath: they read the test data from the disk. The simulator only takes the variables
// that carry its prefix, and hands them over without it.
tasks.withType<KotlinNativeTest>().configureEach {
    val data =
        layout.projectDirectory
            .dir("src/testData")
            .asFile.absolutePath
    environment("FIXTURES", data)
    environment("SIMCTL_CHILD_FIXTURES", data)
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
    // GuidesInSyncTest reads the guides and their tests.
    inputs.dir(rootProject.file("docs"))
    inputs.file(rootProject.file("README.md"))
    inputs.dir(rootProject.file("formatters/src"))
    inputs.dir(rootProject.file("http/src"))
}
