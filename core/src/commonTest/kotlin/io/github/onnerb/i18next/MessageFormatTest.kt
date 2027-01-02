// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/** Shows what it was handed, so the tests can see it. */
private val echo =
    MessageFormat { message, context ->
        val values =
            context.values.entries
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}=${it.value.interpolationString()}" }
        "[${context.language ?: "-"}|${context.namespace ?: "-"}|${context.key}|$values] $message"
    }

private val translations =
    """
    {"greeting": "Hello {name} {{name}} ${'$'}t(other)", "item": "plain", "item_one": "suffixed",
     "friend": "neutral", "friend_male": "suffixed", "steps": ["one", "two"], "group": {"title": "Title"}}
    """

private fun i18n(configure: I18nextOptions.() -> Unit = {}): I18next =
    I18next {
        lng = "en"
        messageFormat = echo
        resources = mapOf("en" to mapOf("translation" to ResourceJson.parse(translations)))
        configure()
    }

class MessageFormatTest {
    @Test
    fun takesThePlaceOfInterpolationAndNesting() {
        val i18n = i18n()
        assertEquals(
            "[en|translation|greeting|name=Ana] Hello {name} {{name}} \$t(other)",
            i18n.t("greeting", "name" to "Ana"),
        )
        assertEquals("[en|translation|item|] plain", i18n.t("item", TranslationOptions(skipInterpolation = true)))
    }

    @Test
    fun looksKeysUpWithoutSuffixes() {
        val i18n = i18n()
        assertEquals("[en|translation|item|count=1] plain", i18n.t("item", "count" to 1))
        assertEquals("[en|translation|friend|context=male] neutral", i18n.t("friend", "context" to "male"))
    }

    @Test
    fun leavesObjectsAndArraysAlone() {
        val i18n = i18n { returnedObjectHandler = ReturnedObjectHandler { _, _, _ -> fail("asked about an object") } }
        assertEquals(JsonObject(mapOf("title" to JsonPrimitive("Title"))), i18n.translate("group"))
        assertEquals(
            JsonArray(listOf(JsonPrimitive("one"), JsonPrimitive("two"))),
            i18n.translate("steps", TranslationOptions(joinArrays = "+", returnObjects = true)),
        )
    }

    @Test
    fun alsoFormatsDefaultsAndMissingKeys() {
        val i18n =
            i18n {
                interpolation {
                    defaultVariables = mapOf("app" to JsonPrimitive("x"), "name" to JsonPrimitive("nobody"))
                }
            }
        assertEquals(
            "[en|translation|absent|app=x,name=Ana] fallback",
            i18n.t("absent", "defaultValue" to "fallback", "name" to "Ana"),
        )
        assertEquals("[en|translation|absent|app=x,name=nobody] absent", i18n.t("absent"))
    }

    @Test
    fun postProcessorsStillRun() {
        val i18n =
            i18n {
                postProcessors = mapOf("upper" to PostProcessor { text, _ -> text.uppercase() })
                postProcess = listOf("upper")
            }
        assertEquals("[EN|TRANSLATION|ITEM|] PLAIN", i18n.t("item"))
    }
}
