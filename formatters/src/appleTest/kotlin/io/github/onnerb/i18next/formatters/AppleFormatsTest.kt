// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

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
    fun currencyNamesAreThoseOfTheAskedCurrency() {
        val name = "number(style: currency; currencyDisplay: name)"

        fun named(
            code: String,
            value: Number,
            language: String = "en-US",
        ) = format(name, value, language, mapOf("currency" to JsonPrimitive(code)))

        assertEquals("2.00 euros", named("EUR", 2))
        assertEquals("2.00 Brazilian reals", named("BRL", 2))
        assertEquals("2.00 British pounds", named("GBP", 2))
        assertEquals("1 Japanese yen", named("JPY", 1))
        assertEquals("2,00 US-Dollar", named("USD", 2, "de-DE"))
        assertEquals("1,00 euro", named("EUR", 1, "fr-FR"))
        assertEquals("1.234,50 Britische Pfund", named("GBP", 1234.5, "de-DE"))
        assertEquals("2.00 XYZ", named("XYZ", 2))
    }

    @Test
    fun currencyNamesFollowTheNumberOptions() {
        fun euros(
            options: String,
            value: Number,
        ) = format("number(style: currency; currency: EUR; currencyDisplay: name; $options)", value)

        assertEquals("1,235 euros", euros("maximumFractionDigits: 0", 1234.5))
        assertEquals("1234.50 euros", euros("useGrouping: false", 1234.5))
        assertEquals("1.01 euros", euros("roundingMode: ceil", 1.001))
        assertEquals("1,200 euros", euros("maximumSignificantDigits: 2", 1234))
        assertEquals("-2.00 euros", euros("signDisplay: auto", -2))
        assertEquals("2.00 euros", euros("signDisplay: never", -2))
        assertEquals("+2.00 euros", euros("signDisplay: always", 2))
        assertEquals("0.00 euros", euros("signDisplay: exceptZero", 0.001))
    }

    @Test
    fun unicodeExtensionsOfTheLanguage() {
        assertEquals("1.234,5", format("number", 1234.5, "de-DE-u-nu-latn"))
        assertEquals("1,234.5", format("number", 1234.5, "en-US-u-nu-latn"))
        assertEquals("-๑,๒๓๔.๕", format("number", -1234.5, "th-TH-u-nu-thai"))
        assertEquals("$2.00", format("currency(USD)", 2, "en-US-u-nu-latn"))
        assertEquals(
            "1.234,50 Britische Pfund",
            format("number(style: currency; currency: GBP; currencyDisplay: name)", 1234.5, "de-DE-u-nu-latn"),
        )
        assertEquals(
            "January 1, 2027",
            format("datetime(dateStyle: long; timeZone: UTC)", "2027-01-01T00:00:00Z", "en-US-u-nu-latn"),
        )
        assertEquals(
            "00:00",
            format(
                "datetime(hour: 2-digit; minute: 2-digit; timeZone: UTC)",
                "2027-01-01T00:00:00Z",
                "en-US-u-nu-latn-hc-h23",
            ),
        )
    }

    @Test
    fun currencyNamesTakeThePluralOfTheNumberAsWritten() {
        fun named(
            code: String,
            value: Number,
            language: String = "en-US",
            options: String = "",
        ) = format("currency(currency: $code; currencyDisplay: name$options)", value, language)

        assertEquals("1 euro", named("EUR", 1, options = "; maximumFractionDigits: 0"))
        assertEquals("1.00 Pakistani rupees", named("PKR", 1))
        assertEquals("-1 euro", named("EUR", -1.5, options = "; maximumFractionDigits: 0; roundingMode: ceil"))
        // Names with digits of their own.
        assertEquals("2.00 Venezuelan bolívars (2008–2018)", named("VEF", 2))
        // The name comes before the number in Swahili.
        assertEquals("yuro 2.00", named("EUR", 2, "sw"))
    }

    @Test
    fun roundsTheShortestDigitsOfTheNumber() {
        assertEquals("€83.34", format("currency(currency: EUR)", 83.335))
        assertEquals("902.94", format("number(maximumFractionDigits: 2)", 902.935))
        assertEquals("8.34", format("number(maximumFractionDigits: 2; roundingMode: halfEven)", 8.345))
        assertEquals("8.345", format("number(maximumSignificantDigits: 17)", 8.345))
    }

    // Each of these once ended the process.
    @Test
    fun survivesWhatFoundationCannotFormat() {
        assertEquals("+1,234.5", format("number(signDisplay: always)", 1234.5, "en-u-nu-xyz"))
        assertEquals("+1.234,5", format("number(signDisplay: always)", 1234.5, "de-DE-u-nu-latn"))
        assertEquals("$1.00", format("currency(USD)", 1, "en_US@numbers=roman"))
        for (value in listOf(1e126, 1e127, 1e128, 1e300)) {
            assertTrue(format("number(style: percent)", value).endsWith("%"))
        }
    }

    @Test
    fun readsZonesInAnyCaseAndKeepsSignsOfNaN() {
        assertEquals("5:13 PM", format("datetime(timeStyle: short; timeZone: america/new_york)", 1_700_000_000_000))
        assertEquals("NaN%", format("number(style: percent)", "NaN"))
        assertEquals("9,007,199,254,740,991", format("number", 9_007_199_254_740_991))
        assertEquals("1.0E300", format("number(style: unit; unit: meter)", "1.0E300"))
        assertEquals("November 14, 1200", format("datetime(dateStyle: long; timeZone: UTC)", "1200-11-14T00:00:00Z"))
        assertEquals("November 14, 1200", format("datetime(dateStyle: long)", "1200-11-14"))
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
