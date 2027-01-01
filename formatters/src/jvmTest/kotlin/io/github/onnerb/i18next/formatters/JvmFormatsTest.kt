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
}
