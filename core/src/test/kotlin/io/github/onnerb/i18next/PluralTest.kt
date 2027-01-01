// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluralTest {
    private val resolver = PluralResolver()

    /** The samples CLDR publishes next to each rule. */
    @Test
    fun `matches the CLDR samples`() {
        val samples =
            checkNotNull(javaClass.getResource("/cldr-plural-samples.tsv"))
                .readText()
                .lineSequence()
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { it.split('\t') }
                .toList()
        val failures =
            samples.filter { (type, locale, expected, value) ->
                val operands = checkNotNull(PluralOperands.ofDecimal(value)) { value }
                resolver.category(operands, locale, type == "ordinal").key != expected
            }

        assertTrue(samples.size > 2_000)
        assertEquals(emptyList(), failures.take(10), "${failures.size} mismatches")
    }

    @Test
    fun `reads a number with three decimals at most`() {
        val nearlyOne = PluralOperands.of(0.9999)
        assertEquals(1.0, nearlyOne.n)
        assertEquals(0, nearlyOne.v)

        val halfUp = PluralOperands.of(1.0005)
        assertEquals(3, halfUp.v)
        assertEquals(1, halfUp.f)

        val negative = PluralOperands.of(-1.25)
        assertEquals(1, negative.i)
        assertEquals(25, negative.f)
        assertEquals(15_000_000_000_000_000, PluralOperands.of(1.5e16).i)
        assertEquals(0.0, PluralOperands.of(0.00001).n)
        resolver.category(Double.NaN, "ar")
        resolver.category(Double.MAX_VALUE, "ar")
    }

    @Test
    fun `keeps the trailing zeros of a decimal string`() {
        val operands = checkNotNull(PluralOperands.ofDecimal("1.50"))
        assertEquals(2, operands.v)
        assertEquals(50, operands.f)
        assertEquals(5, operands.t)
        assertEquals(1, operands.w)
        assertNull(PluralOperands.ofDecimal("abc"))
        assertNull(PluralOperands.ofDecimal("1e3"))
    }

    @Test
    fun `falls back by language`() {
        assertEquals(PluralCategory.ONE, resolver.category(1.0, "xx"))
        assertEquals(PluralCategory.OTHER, resolver.category(1.0, "xx", ordinal = true))
        assertEquals(PluralCategory.ONE, resolver.category(0.0, "pt-BR"))
        assertEquals(PluralCategory.OTHER, resolver.category(0.0, "pt-PT"))
        assertEquals("_ordinal_two", resolver.suffix(2.0, "en", ordinal = true))
        assertEquals("-many", PluralResolver("-").suffix(5.0, "ru"))
        assertEquals(listOf("_one", "_other"), resolver.suffixes("dev"))
    }
}
