// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Timeout
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/** Translation files, keys and variables may come from outside: none of them may take the process down. */
@Timeout(value = 30, unit = TimeUnit.SECONDS)
class HostileInputTest {
    private fun instance(
        translation: JsonElement,
        objects: Boolean = false,
    ): I18next =
        I18next {
            lng = "en"
            resources = mapOf("en" to mapOf("translation" to translation))
            if (objects) {
                fallbackNS = listOf("translation")
                returnObjects = true
            }
        }

    private fun text(value: String) = JsonObject(mapOf("k" to JsonPrimitive(value)))

    @Test
    fun `nesting that fans out ends`() {
        fun many(key: String) = JsonPrimitive("\$t($key)".repeat(20) + "x")
        val i18n = instance(JsonObject(mapOf("a" to many("b"), "b" to many("c"), "c" to many("a"))))
        // One `x` for each of the thousand expansions, and one for the key itself.
        assertEquals(1001, i18n.t("a").length)
        assertEquals(1001, i18n.t("a", TranslationOptions(context = "m")).length)
    }

    // i18next overflows its stack on these: a leaf named `a:obj` is looked up as `obj`, its own object.
    @Test
    fun `a leaf that leads back to its object keeps its text`() {
        val source =
            """{"obj":{"a:obj":"x"},"list":[{"a:list":"y"}],"p":{"z:q":"p to q"},"q":{"z:p":"q to p"}}"""
        val i18n = instance(ResourceJson.parse(source), objects = true)

        assertEquals(ResourceJson.parse("""{"a:obj":"x"}"""), i18n.translate("obj"))
        assertEquals(ResourceJson.parse("""[{"a:list":"y"}]"""), i18n.translate("list"))
        assertEquals(ResourceJson.parse("""{"z:q":{"z:p":"q to p"}}"""), i18n.translate("p"))
    }

    @Test
    fun `objects that lead to each other end`() {
        val names = 0 until 2_000
        val chain = names.associate { "o$it" to JsonObject(mapOf("z:o${it + 1}" to JsonPrimitive("leaf"))) }
        instance(JsonObject(chain), objects = true).translate("o0")

        val all =
            (0 until 12).associate { name ->
                val others = (0 until 12).filter { it != name }.associate { "z:o$it" to JsonPrimitive("leaf") }
                "o$name" to JsonObject(others)
            }
        instance(JsonObject(all), objects = true).translate("o0")
    }

    @Test
    fun `a deeply nested object is translated to the bottom`() {
        var tree: JsonElement = JsonPrimitive("{{v}}")
        var expected: JsonElement = JsonPrimitive("1")
        repeat(400) {
            tree = JsonObject(mapOf("k" to tree))
            expected = JsonObject(mapOf("k" to expected))
        }
        val i18n = instance(JsonObject(mapOf("tree" to tree)), objects = true)
        val options = TranslationOptions(variables = mapOf("v" to JsonPrimitive(1)))

        assertEquals(expected, i18n.translate("tree", options))
    }

    @Test
    fun `a leaf that nests its own object ends`() {
        val source = """{"obj":{"a":"${'$'}t(obj)","b":"${'$'}t(obj, {\"returnObjects\": true})"}}"""
        instance(ResourceJson.parse(source), objects = true).translate("obj")
    }

    // Quadratic in the number of prefixes, these would take minutes.
    @Test
    fun `placeholders that never close on their line are read once`() {
        for ((open, end) in listOf("{{\n" to "", "{{" to "\n}}")) {
            val text = open.repeat(100_000) + end
            assertEquals(text, instance(text(text)).t("k"))
        }
    }

    @Test
    fun `a placeholder after a broken one is still found`() {
        val i18n = instance(text("{{a\n}} {{a}}\r\n{{ {{\u2028{{a}}"))
        val options = TranslationOptions(variables = mapOf("a" to JsonPrimitive("1")))

        assertEquals("{{a\n}} 1\r\n{{ {{\u20281", i18n.t("k", options))
    }

    @Test
    fun `a long key and unclosed nestings are handled`() {
        val i18n = instance(text("\$t(".repeat(3_000)))
        val key = "a.".repeat(20_000) + "b"

        assertEquals(key, i18n.t(key))
        assertEquals("\$t(".repeat(3_000), i18n.t("k"))
    }
}
