// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import kotlin.test.Test
import kotlin.test.assertEquals

private val RESOURCES =
    """
    { "total": "{{value, number}}", "people": "{{names, list}}" }
    """

/** The built-in formats of `docs/interpolation.md`. */
class FormattersGuideTest {
    @Test
    fun `built-in formats`() {
        val i18n =
            I18next {
                lng = "en"
                resources = mapOf("en" to mapOf("translation" to ResourceJson.parse(RESOURCES)))
            }

        i18n.addBuiltInFormats()
        assertEquals("1,234.5", i18n.t("total", "value" to 1234.5))
        assertEquals("Ana, Bia, and Caio", i18n.t("people", "names" to listOf("Ana", "Bia", "Caio")))
    }
}
