// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import kotlin.test.Test
import kotlin.test.assertEquals

class JvmFormatsTest {
    @Test
    fun whatTheJdkCannotDoKeepsTheValue() {
        assertEquals("3", format("number(style: unit; unit: kilometer)", 3))
        assertEquals("3", format("number(style: currency; currency: USD; currencyDisplay: name)", 3))
        assertEquals("3", format("number(style: currency; currency: USD; currencySign: accounting)", 3))
    }

    @Test
    fun unknownCurrencyCodesAreWrittenAsTheyAre() {
        assertEquals("XYZ 3.00", format("currency(XYZ)", 3))
    }

    @Test
    fun roundsSmallValuesUpAndDown() {
        fun rounded(
            mode: String,
            value: Double,
        ) = format("number(maximumFractionDigits: 0; roundingMode: $mode)", value)
        assertEquals("1", rounded("ceil", 0.05))
        assertEquals("1", rounded("expand", 0.001))
        assertEquals("-1", rounded("floor", -0.05))
        assertEquals("-0", rounded("ceil", -0.05))
    }

    @Test
    fun keepsCurrencyCodesAndSignsApart() {
        assertEquals("CZK 1,234.50", format("currency(CZK)", 1234.5))
        assertEquals("NaN%", format("number(style: percent)", "NaN"))
    }

    @Test
    fun readsZonesInAnyCase() {
        assertEquals("5:13 PM", format("datetime(timeStyle: short; timeZone: america/new_york)", 1_700_000_000_000))
    }
}
