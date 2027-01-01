// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.TranslationOptions
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What reads the same with the JDK's locale data and Apple's. */
class BuiltInFormatsTest {
    @Test
    fun numbersFollowTheLanguageAndOptions() {
        assertEquals("1,234,567.891", format("number", 1234567.891))
        assertEquals("1.234.567,891", format("number", 1234567.891, "de-DE"))
        assertEquals("5.00", format("number(minimumFractionDigits: 2)", 5))
        assertEquals("1234", format("number(useGrouping: false)", 1234))
        assertEquals("000,042", format("number(minimumIntegerDigits: 6)", 42))
        assertEquals("26%", format("number(style: percent)", 0.256))
        assertEquals("25.6%", format("number(style: percent; maximumFractionDigits: 1)", 0.256))
        assertEquals("1.2", format("number(maximumFractionDigits: 1)", "1.24"))
        assertEquals("NaN", format("number", "abc"))
        assertEquals("0", format("number", ""))
    }

    @Test
    fun roundingFollowsIntl() {
        assertEquals("3", format("number(maximumFractionDigits: 0)", 2.5))
        assertEquals("-3", format("number(maximumFractionDigits: 0)", -2.5))
        assertEquals("1.01", format("number(maximumFractionDigits: 2)", 1.005))
        assertEquals("2", format("number(maximumFractionDigits: 0; roundingMode: halfEven)", 2.5))
        assertEquals("-2", format("number(maximumFractionDigits: 0; roundingMode: halfCeil)", -2.5))
        assertEquals("3", format("number(maximumFractionDigits: 0; roundingMode: halfCeil)", 2.5))
        assertEquals("2", format("number(maximumFractionDigits: 0; roundingMode: halfFloor)", 2.5))
        assertEquals("3", format("number(maximumFractionDigits: 0; roundingMode: ceil)", 2.1))
        assertEquals("2", format("number(maximumFractionDigits: 0; roundingMode: trunc)", 2.9))
        assertEquals("1,230,000", format("number(maximumSignificantDigits: 3)", 1234567))
        assertEquals("0.00012", format("number(maximumSignificantDigits: 2)", 0.000123))
        assertEquals("1.500", format("number(minimumSignificantDigits: 4)", 1.5))
        assertEquals("26%", format("number(style: percent; maximumSignificantDigits: 2)", 0.256))
        assertEquals("-0", format("number(maximumFractionDigits: 0)", -0.4))
        assertEquals("-0", format("number", -0.0))
    }

    @Test
    fun signDisplayFollowsIntl() {
        assertEquals("+5", format("number(signDisplay: always)", 5))
        assertEquals("-5", format("number(signDisplay: always)", -5))
        assertEquals("+0", format("number(signDisplay: always)", 0))
        assertEquals("5", format("number(signDisplay: never)", -5))
        assertEquals("0", format("number(signDisplay: exceptZero)", 0))
        assertEquals("+1", format("number(signDisplay: exceptZero)", 1))
        assertEquals("0", format("number(signDisplay: negative; maximumFractionDigits: 0)", -0.2))
        assertEquals("-1", format("number(signDisplay: negative)", -1))
        assertEquals("+$1.00", format("number(style: currency; currency: USD; signDisplay: always)", 1))
    }

    @Test
    fun scientificAndEngineeringNotations() {
        assertEquals("1.235E6", format("number(notation: scientific)", 1234567))
        assertEquals("123.456E3", format("number(notation: engineering)", 123456))
        assertEquals("1E6", format("number(notation: scientific; maximumSignificantDigits: 2)", 999999))
        assertEquals("-1.5E-3", format("number(notation: scientific)", -0.0015))
        assertEquals("0E0", format("number(notation: scientific)", 0))
    }

    @Test
    fun currencies() {
        assertEquals("€1,234.50", format("currency(EUR)", 1234.5))
        assertEquals("$1,234.50", format("currency(usd)", 1234.5))
        assertEquals("1.234,50 €", format("currency(EUR)", 1234.5, "de-DE"))
        assertEquals("R$ 1.234,50", format("currency(BRL)", 1234.5, "pt-BR"))
        assertEquals("¥1,235", format("currency(JPY)", 1234.5))
        assertEquals("USD 5.00", format("number(style: currency; currency: USD; currencyDisplay: code)", 5))
        assertEquals("$5", format("currency(USD)", 5, options = mapOf("maximumFractionDigits" to JsonPrimitive(0))))
        assertEquals("5", format("currency", 5))
        assertEquals("5", format("currency(EURO)", 5))
    }

    @Test
    fun currencyTakesItsCodeFromTheCallOrFormatParams() {
        val usd = mapOf("currency" to JsonPrimitive("USD"))
        assertEquals("$2.00", format("currency", 2, options = usd))
        val parameters = JsonObject(mapOf("currency" to JsonPrimitive("EUR"), "locale" to JsonPrimitive("de-DE")))
        val call = mapOf("formatParams" to JsonObject(mapOf("v" to parameters)))
        assertEquals("1.234,50 €", format("currency", 1234.5, options = call))
    }

    @Test
    fun datesWithStyles() {
        val moment = 1_700_000_000_000
        assertEquals("November 14, 2023", format("datetime(dateStyle: long; timeZone: UTC)", moment))
        assertEquals("November 14, 2023", format("datetime(dateStyle: long; timeZone: UTC)", "2023-11-14T22:13:20Z"))
        assertEquals("November 15, 2023", format("datetime(dateStyle: long; timeZone: +05:30)", moment))
        assertEquals("14 de novembro de 2023", format("datetime(dateStyle: long; timeZone: UTC)", moment, "pt-BR"))
        assertEquals("10:13 PM", format("datetime(timeStyle: short; timeZone: UTC)", moment))
        assertEquals("22:13", format("datetime(timeStyle: short; hourCycle: h23; timeZone: UTC)", moment))
        assertEquals("22:13", format("datetime(timeStyle: short; hour12: false; timeZone: UTC)", moment))
        assertEquals("10:13 PM", format("datetime(timeStyle: short; hour12: true; timeZone: UTC)", moment, "de-DE"))
    }

    @Test
    fun datesWithoutOptionsShowTheNumericDate() {
        assertEquals("11/14/2023", format("datetime(timeZone: UTC)", 1_700_000_000_000))
        assertEquals("1/1/1970", format("datetime(timeZone: UTC)", " "))
    }

    @Test
    fun aDateWithoutAZoneIsReadInTheZoneItIsShownIn() {
        for (zone in listOf("Asia/Tokyo", "America/Los_Angeles", "Pacific/Kiritimati", "UTC", "-03:00")) {
            assertEquals("11/14/2023", format("datetime(timeZone: $zone)", "2023-11-14"), zone)
            assertEquals("11:30 PM", format("datetime(timeStyle: short; timeZone: $zone)", "2023-11-14T23:30"), zone)
        }
    }

    @Test
    fun datesWithFields() {
        val moment = 1_700_000_000_000
        assertEquals(
            "November 14, 2023",
            format("datetime(year: numeric; month: long; day: numeric; timeZone: UTC)", moment),
        )
        assertEquals("10:13 PM", format("datetime(hour: numeric; minute: numeric; timeZone: UTC)", moment))
        assertEquals("22:13", format("datetime(hour: 2-digit; minute: 2-digit; hourCycle: h23; timeZone: UTC)", moment))
        val both =
            "datetime(year: numeric; month: numeric; day: numeric; hour: numeric; minute: numeric; timeZone: UTC)"
        assertEquals("11/14/2023, 10:13 PM", format(both, moment))
        assertEquals(
            "11/14/2023",
            format("datetime(year: numeric; month: 2-digit; day: 2-digit; timeZone: UTC)", moment),
        )
        val zoned = format("datetime(hour: numeric; minute: numeric; timeZoneName: short; timeZone: UTC)", moment)
        assertTrue(zoned.endsWith("PM UTC"), zoned)
        assertTrue(format("datetime(hour: 2-digit; minute: 2-digit; timeZone: UTC)", 32_730_000).startsWith("09:05"))
    }

    @Test
    fun valuesAFormatterRefusesAreLeftAsTheyAre() {
        assertEquals("7", format("number(style: weird)", 7))
        assertEquals("7", format("number(notation: compact)", 7))
        assertEquals("1", format("number(minimumFractionDigits: 101)", 1))
        assertEquals("1", format("number(minimumIntegerDigits: 22)", 1))
        assertEquals("1", format("number(maximumSignificantDigits: 0)", 1))
        assertEquals("soon", format("datetime", "soon"))
        assertEquals("2023-02-30", format("datetime", "2023-02-30"))
        assertEquals("1", format("datetime(timeZone: Nowhere/City)", 1))
        assertEquals("1", format("datetime(dateStyle: long; year: numeric)", 1))
        assertEquals("2", format("relativetime(century)", 2))
        assertEquals("1,2", format("list", JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(2)))))
        assertEquals("", format("number", JsonNull))
    }

    @Test
    fun addBuiltInFormatsRegistersThemOnAnInstance() {
        val i18n = I18next { lng = "en-US" }
        val call = TranslationOptions(variables = mapOf("v" to JsonPrimitive(1000)), defaultValue = "{{v, number}}")
        assertEquals("1000", i18n.t("missing", call))
        i18n.addBuiltInFormats()
        assertEquals("1,000", i18n.t("missing", call))
    }
}
