// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
