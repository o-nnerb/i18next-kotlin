// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `relativetime` and `list` come from the tables, so they read the same on every platform. */
class LocaleTablesTest {
    private fun items(vararg texts: String) = JsonArray(texts.map(::JsonPrimitive))

    @Test
    fun relativeTimes() {
        assertEquals("3 days ago", format("relativetime(day)", -3))
        assertEquals("in 1 day", format("relativetime(day)", 1))
        assertEquals("in 2.5 days", format("relativetime(day)", 2.5))
        assertEquals("in 1 week", format("relativetime(range: weeks)", 1))
        assertEquals("tomorrow", format("relativetime(range: day; numeric: auto)", 1))
        assertEquals("today", format("relativetime(range: day; numeric: auto)", 0))
        assertEquals("in 2 quarters", format("relativetime(quarter)", 2))
        assertEquals("1 wk. ago", format("relativetime(range: week; style: short)", -1))
        assertEquals("3d ago", format("relativetime(range: day; style: narrow)", -3))
        assertEquals("3 days ago", format("relativetime(range: day; style: short)", -3))
        assertEquals("há 2 dias", format("relativetime(day)", -2, "pt-BR"))
        assertEquals("anteontem", format("relativetime(range: day; numeric: auto)", -2, "pt-BR"))
        assertEquals("через 5 дней", format("relativetime(day)", 5, "ru"))
        assertEquals("через 2,5 дня", format("relativetime(day)", 2.5, "ru"))
        assertEquals("en 2 min", format("relativetime(range: minute; style: short)", 2, "es-MX"))
    }

    @Test
    fun conjunctionAndDisjunctionLists() {
        val abc = items("a", "b", "c")
        assertEquals("a, b, and c", format("list", abc))
        assertEquals("a, b, or c", format("list(type: disjunction)", abc))
        assertEquals("a, b, & c", format("list(style: short)", abc))
        assertEquals("a, b e c", format("list", abc, "pt-BR"))
        assertEquals("a ou b", format("list(type: disjunction)", items("a", "b"), "pt"))
        assertEquals("a, b und c", format("list", abc, "de"))
        assertEquals("a", format("list", items("a")))
        assertEquals("", format("list", items()))
        assertEquals("a and b", format("list", "ab"))
    }

    @Test
    fun unitLists() {
        assertEquals("5 km, 3 m, 2 cm", format("list(type: unit)", items("5 km", "3 m", "2 cm")))
        assertEquals("5 km 3 m 2 cm", format("list(type: unit; style: narrow)", items("5 km", "3 m", "2 cm")))
        assertEquals("a, b e c", format("list(type: unit)", items("a", "b", "c"), "pt-BR"))
    }

    @Test
    fun spanishAndHebrewChangeWithTheNextWord() {
        assertEquals("agua e higos", format("list", items("agua", "higos"), "es"))
        assertEquals("padres e hijos", format("list", items("padres", "hijos"), "es"))
        assertEquals("agua y hielo", format("list", items("agua", "hielo"), "es"))
        assertEquals("sol y viento", format("list", items("sol", "viento"), "es-AR"))
        assertEquals("uno u otro", format("list(type: disjunction)", items("uno", "otro"), "es"))
        assertEquals("7 u 8", format("list(type: disjunction)", items("7", "8"), "es"))
        assertEquals("\u05D0 \u05D5-b", format("list", items("\u05D0", "b"), "he"))
    }

    @Test
    fun bracesInItemsStayText() {
        assertEquals("{1} and b", format("list", items("{1}", "b")))
    }

    @Test
    fun localesWithoutDataKeepTheValue() {
        assertEquals("2", format("relativetime(day)", 2, "qaa"))
        assertEquals("a,b", format("list", items("a", "b"), "qaa"))
    }

    @Test
    fun everyTableParses() {
        for (language in listOf("ar", "en-IN", "es-US", "pt-AO", "zh-TW", "zh-HK", "sr-Latn", "he-IL", "ja", "iw")) {
            assertTrue(format("relativetime(day)", 3, language) != "3", language)
            assertTrue(format("list", items("a", "b"), language) != "a,b", language)
        }
    }

    @Test
    fun tagsAreLookedUpFromTheMostSpecific() {
        assertEquals(listOf("es-MX", "es-419", "es"), lookupTags("es_mx.UTF-8"))
        assertEquals(listOf("zh-Hant-TW", "zh-Hant", "zh"), lookupTags("zh-TW"))
        assertEquals(listOf("pt-AO", "pt-PT", "pt"), lookupTags("pt-AO"))
        assertEquals(listOf("en-US", "en"), lookupTags("en-US-u-nu-latn"))
    }
}
