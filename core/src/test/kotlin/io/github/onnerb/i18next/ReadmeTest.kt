// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadmeTest {
    @Test
    fun `the usage example does what it says`() {
        val i18n =
            I18next {
                lng = "es-AR"
                fallbackLng = FallbackLanguages.of("pt")
                resources =
                    mapOf("pt" to mapOf("translation" to ResourceJson.parse("""{"item_other":"{{count}} itens"}""")))
            }

        assertEquals("3 itens", i18n.t("item", TranslationOptions(count = 3)))
    }
}
