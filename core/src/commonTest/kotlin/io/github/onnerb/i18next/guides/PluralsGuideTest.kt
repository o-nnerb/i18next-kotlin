// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.PluralCategory
import io.github.onnerb.i18next.PluralResolver
import kotlin.test.Test
import kotlin.test.assertEquals

private val RESOURCES =
    """
    {
      "item_zero": "No items",
      "item_one": "{{count}} item",
      "item_other": "{{count}} items",
      "place_ordinal_one": "{{count}}st",
      "place_ordinal_two": "{{count}}nd",
      "place_ordinal_few": "{{count}}rd",
      "place_ordinal_other": "{{count}}th"
    }
    """

class PluralsGuideTest {
    private val i18n = english(RESOURCES)

    @Test
    fun `counts`() {
        assertEquals("No items", i18n.t("item", "count" to 0))
        assertEquals("1 item", i18n.t("item", "count" to 1))
        assertEquals("1.5 items", i18n.t("item", "count" to 1.5))
        assertEquals("2nd", i18n.t("place", "count" to 2, "ordinal" to true))
        assertEquals("11th", i18n.t("place", "count" to 11, "ordinal" to true))
    }

    @Test
    fun `categories`() {
        val plurals = PluralResolver()
        assertEquals(PluralCategory.FEW, plurals.category(3.0, "ru"))
        assertEquals(PluralCategory.ZERO, plurals.category(0.0, "ar"))
        assertEquals("_ordinal_two", plurals.suffix(2.0, "en", ordinal = true))
    }
}
