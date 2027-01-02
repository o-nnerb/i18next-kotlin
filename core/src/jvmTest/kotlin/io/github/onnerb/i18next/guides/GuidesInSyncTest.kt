// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import java.io.File
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Keeps `docs/` and the guide tests the same: each `kotlin` and `json` block of a guide has to be in a test, line by
 * line. A line that ends in `// result` stands for `assertEquals(result, line)`.
 */
class GuidesInSyncTest {
    // Tests run in the directory of the module.
    private val root = File("..").canonicalFile
    private val guides = File(root, "docs").listFiles { file -> file.extension == "md" }.orEmpty().sorted()

    private val tests: List<List<String>> =
        listOf(
            "core/src/commonTest/kotlin/io/github/onnerb/i18next/guides",
            "formatters/src/commonTest/kotlin/io/github/onnerb/i18next/formatters",
            "http/src/commonTest/kotlin/io/github/onnerb/i18next/http",
            "http/src/jvmTest/kotlin/io/github/onnerb/i18next/http",
        ).flatMap { File(root, it).listFiles().orEmpty().toList() }
            .filter { "Guide" in it.name }
            // A raw string can't hold a `$` that reads as a template.
            .map { significant(it.readText().replace("\${'$'}", "$").lines()) }

    private val result = Regex("""^(.+?) // (".*"|true|false|listOf\(.*\)|[A-Z]\w+\.[A-Z]+)$""")

    private fun significant(lines: List<String>): List<String> =
        lines.map(String::trim).filterNot { it.isEmpty() || it.startsWith("//") }

    private fun asTested(line: String): String =
        result.matchEntire(line)?.destructured?.let { (code, value) -> "assertEquals($value, $code)" }
            ?: line.substringBefore(" // ")

    private fun isTested(block: List<String>): Boolean {
        // Imports are at the top of a test file, among others.
        if (block.all { it.startsWith("import ") }) return block.all { line -> tests.any { line in it } }
        return tests.any { Collections.indexOfSubList(it, block) >= 0 }
    }

    @Test
    fun `every example of the guides is tested`() {
        val blocks = Regex("""(?ms)^```(kotlin|json)\n(.*?)^```""")
        val untested =
            guides.flatMap { guide ->
                blocks
                    .findAll(guide.readText())
                    .map { significant(it.groupValues[2].lines()).map(::asTested) }
                    // Build scripts: consumer-check covers the coordinates.
                    .filterNot { it.first() == "dependencies {" }
                    .filterNot(::isTested)
                    .map { "${guide.name}: ${it.joinToString("\n")}" }
                    .toList()
            }

        assertEquals(emptyList(), untested)
    }

    @Test
    fun `every link leads somewhere`() {
        val links = Regex("""\]\((?!https?:)([^)#]*)(#[^)]*)?\)""")
        val broken =
            (guides + File(root, "README.md")).flatMap { page ->
                links
                    .findAll(page.readText())
                    .filterNot { match ->
                        val (path, anchor) = match.destructured
                        val target = if (path.isEmpty()) page else File(page.parentFile, path)
                        target.isFile && (anchor.isEmpty() || anchor.drop(1) in anchors(target))
                    }.map { "${page.name}: ${it.value}" }
                    .toList()
            }

        assertEquals(emptyList(), broken)
    }

    // As GitHub names the headings.
    private fun anchors(page: File): List<String> =
        page
            .readLines()
            .filter { it.startsWith("#") }
            .map { heading ->
                heading
                    .trimStart('#')
                    .trim()
                    .lowercase()
                    .filter { it.isLetterOrDigit() || it == ' ' || it == '-' }
                    .replace(' ', '-')
            }
}
