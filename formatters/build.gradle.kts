plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// The tables are source code, as those of core: Kotlin/Native has no classpath to read them from. One literal for each
// locale table keeps every constant far below the 64 KiB the JVM allows.
val generateLocaleTables =
    tasks.register("generateLocaleTables") {
        val tables =
            mapOf(
                "listTable" to layout.projectDirectory.file("data/cldr-lists.tsv").asFile,
                "relativeTimeTable" to layout.projectDirectory.file("data/cldr-relative-times.tsv").asFile,
            )
        val directory = layout.buildDirectory.dir("generated/tables")
        inputs.files(tables.values)
        outputs.dir(directory)
        doLast {
            fun literal(text: String): String =
                text
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("$", "\\$")
                    .replace("\n", "\\n")

            val functions =
                tables.entries.joinToString("\n") { (name, file) ->
                    val rows = file.readLines().filterNot { it.startsWith("#") }.joinToString("\n")
                    // Locales with the same table share it.
                    val branches =
                        rows
                            .removePrefix("@ ")
                            .split("\n@ ")
                            .groupBy({ it.substringAfter('\n').trimEnd() }, { it.substringBefore('\n') })
                            .entries
                            .joinToString("") { (table, tags) ->
                                val labels = tags.joinToString { "\"${literal(it)}\"" }
                                "        $labels -> \"${literal(table)}\"\n"
                            }
                    "internal fun $name(tag: String): String? =\n" +
                        "    when (tag) {\n$branches        else -> null\n    }\n"
                }
            val target = directory.get().file("io/github/onnerb/i18next/formatters/Tables.kt").asFile
            target.parentFile.mkdirs()
            target.writeText(
                "// Generated from formatters/data.\npackage io.github.onnerb.i18next.formatters\n\n$functions",
            )
        }
    }

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    macosArm64()

    sourceSets {
        commonMain {
            kotlin.srcDir(generateLocaleTables)
            dependencies {
                api(project(":core"))
            }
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

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
