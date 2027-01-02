// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.MissingInterpolationHandler
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.TranslationOptions
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

private val RESOURCES =
    """
    {
      "greeting": "Hi {{name}}!",
      "raw": "Hi {{- name}}!",
      "author": "By {{user.name}}",
      "see": "${'$'}t(greeting, {\"name\": \"Ann\"}) Welcome to ${'$'}t(product).",
      "product": "Mail",
      "shout": "{{word, uppercase}}",
      "cheer": "{{word, repeat(times: 3)}}",
      "hello": "Hello"
    }
    """

class InterpolationGuideTest {
    private val i18n = english(RESOURCES)

    @Test
    fun `variables and nesting`() {
        assertEquals("Hi Ana!", i18n.t("greeting", "name" to "Ana"))
        assertEquals("By Ana", i18n.t("author", "user" to mapOf("name" to "Ana")))
        assertEquals("Hi &lt;Ana&gt;!", i18n.t("greeting", "name" to "<Ana>"))
        assertEquals("Hi <Ana>!", i18n.t("raw", "name" to "<Ana>"))
        assertEquals("Hi Ann! Welcome to Mail.", i18n.t("see"))
    }

    @Test
    fun `escaping switched off`() {
        val translations = ResourceJson.parse(RESOURCES)
        val plain =
            I18next {
                lng = "en"
                resources = mapOf("en" to mapOf("translation" to translations))
                interpolation { escapeValue = false }
            }
        assertEquals("Hi <Ana>!", plain.t("greeting", "name" to "<Ana>"))
    }

    @Test
    fun `missing variables`() {
        val handler = MissingInterpolationHandler { missing -> "[${missing.expression}]" }
        assertEquals("Hi {{name}}!", i18n.t("greeting"))
        assertEquals("Hi [name]!", i18n.t("greeting", TranslationOptions(missingInterpolationHandler = handler)))
    }

    @Test
    fun `formats and post-processors`() {
        i18n.addFormat("uppercase") { value, _ ->
            JsonPrimitive(value.jsonPrimitive.content.uppercase())
        }
        i18n.addFormat("repeat") { value, context ->
            val times = context.options["times"]?.jsonPrimitive?.int ?: 1
            JsonPrimitive(value.jsonPrimitive.content.repeat(times))
        }
        assertEquals("GO", i18n.t("shout", "word" to "go"))
        assertEquals("gogogo", i18n.t("cheer", "word" to "go"))

        i18n.addPostProcessor("uppercase") { value, _ -> value.uppercase() }
        i18n.addPostProcessor("tag") { value, context -> "$value (${context.language})" }
        assertEquals("HELLO (en)", i18n.t("hello", TranslationOptions(postProcess = listOf("uppercase", "tag"))))
    }
}
