// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppleFormatsTest {
    @Test
    fun units() {
        assertEquals("88.5 km/h", format("number(style: unit; unit: kilometer-per-hour)", 88.5))
        assertEquals("2 liters", format("number(style: unit; unit: liter; unitDisplay: long)", 2))
        assertEquals("1 liter", format("number(style: unit; unit: liter; unitDisplay: long)", 1))
        assertEquals("3", format("number(style: unit; unit: parsec)", 3))
        assertEquals("3", format("number(style: unit)", 3))
    }

    @Test
    fun currencyNamesAndAccounting() {
        assertEquals("2.00 US dollars", format("number(style: currency; currency: USD; currencyDisplay: name)", 2))
        assertEquals("($2.00)", format("number(style: currency; currency: USD; currencySign: accounting)", -2))
        assertEquals(
            "+$2.00",
            format("number(style: currency; currency: USD; currencySign: accounting; signDisplay: always)", 2),
        )
    }

    @Test
    fun relativeTimes() {
        assertEquals("3 days ago", format("relativetime(day)", -3))
        assertEquals("in 1 week", format("relativetime(range: weeks)", 1))
        assertEquals("tomorrow", format("relativetime(range: day; numeric: auto)", 1))
        assertEquals("há 2 dias", format("relativetime(day)", -2, "pt-BR"))
        assertEquals("2.5", format("relativetime(day)", 2.5))
        assertEquals("2", format("relativetime(quarter)", 2))
        for (value in listOf("1e300", "-1e19", "1e15")) assertTrue(format("relativetime(year)", value).isNotEmpty())
    }

    @Test
    fun lists() {
        val items = JsonArray(listOf("a", "b", "c").map(::JsonPrimitive))
        assertEquals("a, b, and c", format("list", items))
        assertEquals("a, b e c", format("list", items, "pt-BR"))
        assertEquals("a,b,c", format("list(type: disjunction)", items))
    }
}
