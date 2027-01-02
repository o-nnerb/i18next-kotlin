// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.FallbackLanguages
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import kotlin.test.Test
import kotlin.test.assertEquals

class GettingStartedGuideTest {
    @Test
    fun `getting started`() {
        val english =
            ResourceJson.parse(
                """
                {
                  "hello": "Hello",
                  "greeting": "Hi {{name}}!",
                  "item_one": "{{count}} item",
                  "item_other": "{{count}} items"
                }
                """,
            )
        val portuguese = ResourceJson.parse("""{ "hello": "Olá" }""")

        val i18n =
            I18next {
                lng = "pt-BR"
                fallbackLng = FallbackLanguages.of("en")
                resources =
                    mapOf(
                        "en" to mapOf("translation" to english),
                        "pt" to mapOf("translation" to portuguese),
                    )
            }

        assertEquals("Olá", i18n.t("hello"))
        assertEquals("Hi Ana!", i18n.t("greeting", "name" to "Ana"))
        assertEquals("3 items", i18n.t("item", "count" to 3))
    }
}
