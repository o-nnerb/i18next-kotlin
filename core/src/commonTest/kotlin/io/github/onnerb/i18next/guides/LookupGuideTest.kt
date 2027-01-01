// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.FallbackLanguages
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.TranslationOptions
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

private val TRANSLATION =
    """
    {
      "friend": "A friend",
      "friend_male": "A boyfriend",
      "steps": ["Open {{app}}", "Sign in"],
      "settings": { "title": "Settings", "language": "Language" }
    }
    """

private val COMMON =
    """
    { "ok": "OK" }
    """

class LookupGuideTest {
    private val i18n =
        I18next {
            lng = "en"
            resources =
                mapOf(
                    "en" to
                        mapOf(
                            "translation" to ResourceJson.parse(TRANSLATION),
                            "common" to ResourceJson.parse(COMMON),
                        ),
                )
        }

    @Test
    fun `fallbacks`() {
        I18next {
            fallbackLng = FallbackLanguages.of("en")
        }
        I18next {
            fallbackLng = FallbackLanguages.PerLanguage(mapOf("pt" to listOf("es", "en"), "default" to listOf("en")))
        }
    }

    @Test
    fun `missing keys and namespaces`() {
        assertEquals("missing", i18n.t("missing"))
        assertEquals("Not found", i18n.t("missing", "defaultValue" to "Not found"))
        assertEquals("Settings", i18n.t(listOf("error.404", "settings.title")))
        assertEquals(true, i18n.exists("settings.title"))

        assertEquals("Settings", i18n.t("settings.title"))
        assertEquals("OK", i18n.t("common:ok"))
        assertEquals("OK", i18n.t("ok", "ns" to "common"))

        assertEquals("A boyfriend", i18n.t("friend", "context" to "male"))
        assertEquals("A friend", i18n.t("friend", "context" to "female"))
    }

    @Test
    fun `arrays and objects`() {
        val steps = i18n.translate("steps", TranslationOptions(variables = mapOf("app" to JsonPrimitive("Mail"))))
        assertEquals(listOf("Open Mail", "Sign in"), steps.jsonArray.map { it.jsonPrimitive.content })

        val options =
            TranslationOptions(
                variables = mapOf("app" to JsonPrimitive("Mail")),
                joinArrays = " > ",
            )
        assertEquals("Open Mail > Sign in", i18n.t("steps", options))

        val details = i18n.details("friend", TranslationOptions(context = "male"))
        assertEquals("translation", details.usedNS)
        assertEquals("en", details.usedLng)
        assertEquals("friend_male", details.exactUsedKey)

        val settings = i18n.getFixedT(keyPrefix = "settings")
        assertEquals("Settings", settings("title"))
    }

    @Test
    fun `coming from i18next`() {
        assertEquals("Not found", i18n.t("missing", "defaultValue" to "Not found"))
        assertEquals("Not found", i18n.t("missing", TranslationOptions(defaultValue = "Not found")))
    }
}
