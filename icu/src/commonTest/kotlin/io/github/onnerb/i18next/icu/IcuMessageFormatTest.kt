// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import io.github.onnerb.i18next.Format
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.MessageContext
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.interpolationString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

internal fun json(value: Any?): JsonElement =
    when (value) {
        null -> JsonNull
        is JsonElement -> value
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is List<*> -> JsonArray(value.map(::json))
        else -> JsonPrimitive(value.toString())
    }

internal fun format(
    message: String,
    vararg values: Pair<String, Any?>,
    language: String = "en",
    icu: IcuMessageFormat = IcuMessageFormat(),
): String {
    val context = MessageContext("k", language = language, values = values.associate { it.first to json(it.second) })
    return icu.format(message, context)
}

private const val FILES = "{count, plural, =0 {No files} one {# file} other {# files}}"

class IcuMessageFormatTest {
    @Test
    fun insertsArgumentsAsTheyAre() {
        assertEquals("Hi <Ana>!", format("Hi {name}!", "name" to "<Ana>"))
        assertEquals(
            "1234.5|true|",
            format("{ n }|{yes}|{no}{nothing}", "n" to 1234.5, "yes" to true, "no" to false, "nothing" to null),
        )
    }

    @Test
    fun escapesWhenAsked() {
        val icu = IcuMessageFormat(escapeVariables = true)
        assertEquals("&lt;a href=&#39;x&#39;&gt;&amp;&quot;", format("{v}", "v" to "<a href='x'>&\"", icu = icu))
        assertEquals(
            "&lt;\u0301&quot;\u200D\u0600&lt;",
            format("{v}", "v" to "<\u0301\"\u200D\u0600<", icu = icu),
        )
    }

    @Test
    fun escapesStringsInLists() {
        val icu = IcuMessageFormat(escapeVariables = true)
        val value = "v" to listOf("<b>", listOf("\"&", 1), "'")
        val escaped = "&lt;b&gt;,&quot;&amp;,1,&#39;"
        assertEquals(escaped, format("{v}", value, icu = icu))
        assertEquals(escaped, format("{v, select, other {{v}}}", value, icu = icu))
        assertEquals("<b>,\"&,1,'", format("{v}", value))
    }

    @Test
    fun choosesPluralForms() {
        assertEquals("No files", format(FILES, "count" to 0))
        assertEquals("1 file", format(FILES, "count" to 1))
        assertEquals("1,500 files", format(FILES, "count" to 1500))
        assertEquals("2 files", format(FILES, "count" to "2"))
        val few = "{n, plural, one {# plik} few {# pliki} many {# plików} other {# pliku}}"
        assertEquals("3 pliki", format(few, "n" to 3, language = "pl"))
        assertEquals("5 plików", format(few, "n" to 5, language = "pl"))
    }

    @Test
    fun appliesOffsetsAndOrdinals() {
        val guests = "{n, plural, offset:1 =0 {nobody} =1 {only you} one {you and # other} other {you and # others}}"
        assertEquals("only you", format(guests, "n" to 1))
        assertEquals("you and 1 other", format(guests, "n" to 2))
        assertEquals("you and 4 others", format(guests, "n" to 5))
        val place = "{n, selectordinal, one {#st} two {#nd} few {#rd} other {#th}}"
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "21st"),
            listOf(1, 2, 3, 4, 21).map { format(place, "n" to it) },
        )
    }

    @Test
    fun selectsAndNests() {
        val message = "{g, select, female {{n, plural, one {her file} other {her # files}}} other {# {g}}}"
        assertEquals("her 2 files", format(message, "g" to "female", "n" to 2))
        assertEquals("# x", format(message, "g" to "x", "n" to 2))
        // `#` is only the number directly inside the plural.
        val nested = "{n, plural, other {{g, select, other {#}} = #}}"
        assertEquals("# = 3", format(nested, "n" to 3, "g" to "a"))
    }

    @Test
    fun readsApostrophesAsIntlMessageFormatDoes() {
        assertEquals("It's 1", format("It''s {a}", "a" to 1))
        assertEquals("It's 1", format("It's {a}", "a" to 1))
        assertEquals("{a} is 1", format("'{a}' is {a}", "a" to 1))
        assertEquals("{it's}", format("'{it''s}'"))
        assertEquals("# is 4", format("{n, plural, other {'#' is #}}", "n" to 4))
        assertEquals("'#' } <b>", format("'#' } <b>"))
    }

    @Test
    fun formatsNumbers() {
        val values = arrayOf<Pair<String, Any?>>("n" to 1234.5678, "r" to 0.25)
        assertEquals("1,234.568", format("{n, number}", *values))
        assertEquals("1,235", format("{n, number, integer}", *values))
        assertEquals("25%", format("{r, number, percent}", *values))
        assertEquals("25%", format("{r, number, ::percent}", *values))
        assertEquals("€1,234.57", format("{n, number, ::currency/EUR}", *values))
        assertEquals("1234.6", format("{n, number, ::.0 group-off}", *values))
        val euros = mapOf("style" to json("currency"), "currency" to json("EUR"))
        val styled = IcuMessageFormat(styles = IcuStyles(number = mapOf("eur" to euros)))
        assertEquals("€1,234.57", format("{n, number, eur}", *values, icu = styled))
    }

    @Test
    fun readsNumberSkeletons() {
        assertEquals("1,230", format("{n, number, ::@@#}", "n" to 1234.5))
        assertEquals("000007", format("{n, number, ::000000 group-off}", "n" to 7))
        assertEquals("007", format("{n, number, ::integer-width/*000}", "n" to 7))
        assertEquals("7.00", format("{n, number, ::.00*}", "n" to 7))
        // Unknown to `intl-messageformat` too, so ignored.
        assertEquals("7", format("{n, number, ::bogus}", "n" to 7))
    }

    @Test
    fun readsSignAndRoundingSkeletons() {
        assertEquals("5,000%", format("{n, number, ::%x100}", "n" to 0.5))
        assertEquals("($1.00)", format("{n, number, ::currency/USD sign-accounting}", "n" to -1))
        assertEquals("+$1.00", format("{n, number, ::currency/USD ()!}", "n" to 1))
        assertEquals("+5", format("{n, number, ::sign-always}", "n" to 5))
        assertEquals("0", format("{n, number, ::sign-except-zero}", "n" to -0.0001))
        assertEquals("5", format("{n, number, ::sign-never}", "n" to -5))
        assertEquals("2", format("{n, number, ::precision-integer rounding-mode-half-down}", "n" to 2.5))
        assertEquals("3", format("{n, number, ::precision-integer rounding-mode-half-up}", "n" to 2.5))
        assertEquals("-3", format("{n, number, ::precision-integer rounding-mode-floor}", "n" to -2.5))
        assertEquals("1.01", format("{n, number, ::.00 rounding-mode-up}", "n" to 1.001))
        assertEquals("1.01", format("{n, number, ::.00}", "n" to 1.005))
    }

    @Test
    fun addsToABuiltInStyle() {
        val icu = IcuMessageFormat(styles = IcuStyles(number = mapOf("integer" to mapOf("useGrouping" to json(false)))))
        assertEquals("1235", format("{n, number, integer}", "n" to 1234.5, icu = icu))
    }

    @Test
    fun formatsDatesAndTimes() {
        val instant = "d" to 1_700_000_000_000
        val utc = mapOf("timeZone" to json("UTC"))
        val icu =
            IcuMessageFormat(
                styles =
                    IcuStyles(
                        date = listOf("short", "medium", "long", "full").associateWith { utc },
                        time = listOf("short", "medium", "long").associateWith { utc },
                    ),
            )

        fun shown(message: String) = format(message, instant, icu = icu).replace('\u202F', ' ')
        assertEquals("11/14/23", shown("{d, date, short}"))
        assertEquals("Nov 14, 2023", shown("{d, date, medium}"))
        assertEquals("November 14, 2023", shown("{d, date, long}"))
        assertEquals("Tuesday, November 14, 2023", shown("{d, date, full}"))
        assertEquals("10:13 PM", shown("{d, time, short}"))
        assertEquals("10:13:20 PM", shown("{d, time}"))
        assertEquals("10:13:20 PM UTC", shown("{d, time, long}"))
    }

    @Test
    fun readsDatesWrittenAsText() {
        val message = "{d, date, ::yMd} {d, time, ::Hm}"
        // The tests run in UTC.
        assertEquals("11/14/2023 22:13", format(message, "d" to "2023-11-14T22:13:20Z"))
        assertEquals("11/14/2023 22:13", format(message, "d" to "2023-11-15T01:13:20.5+03:00"))
        assertEquals("11/14/2023 00:00", format(message, "d" to "2023-11-14"))
        assertEquals(message, format(message, "d" to "2023-02-30"))
        assertEquals(message, format(message, "d" to "yesterday"))
    }

    @Test
    fun handsTheIntlOptionsToTheFormattersGiven() {
        val spy =
            Format { value, context ->
                val options = context.options.entries.joinToString { "${it.key}=${it.value.interpolationString()}" }
                JsonPrimitive("${value.interpolationString()} ${context.language} $options")
            }
        val icu = IcuMessageFormat(formats = mapOf("number" to spy, "datetime" to spy))
        assertEquals("3 en notation=compact", format("{n, number, ::K}", "n" to 3, icu = icu))
        assertEquals(
            "0 en year=numeric, month=short",
            format("{d, date, ::yMMM}", "d" to null, icu = icu),
        )
        assertEquals("2 en ", format("{n, plural, other {#}}", "n" to 2, icu = icu))
        val failing = IcuMessageFormat(formats = mapOf("number" to Format { _, _ -> error("no") }))
        assertEquals("{n, number}", format("{n, number}", "n" to 1, icu = failing))
    }

    @Test
    fun keepsWhatThePlatformCantFormatAsWritten() {
        for (style in listOf("::K", "::scientific", "::engineering", "::measure-unit/duration-day")) {
            val message = "{n, number, $style}"
            assertEquals(message, format(message, "n" to 3))
        }
    }

    @Test
    fun keepsABrokenMessageAsWritten() {
        val messages =
            listOf(
                "{",
                "{}",
                "{a",
                "{a, plural}",
                "{a, plural, one {x}}",
                "{a, select, other {x}",
                "{a, unknown}",
                "{a, number, }",
                "{first-name}",
                "{a, number, ::E}",
                "{a, plural, other {x} other {y}}",
            )
        for (message in messages) assertEquals(message, format(message, "a" to 1, "first" to 1))
    }

    @Test
    fun reportsWhatWentWrong() {
        val icu = IcuMessageFormat { error, message, context -> "${context.key}: ${error.message} in $message" }
        assertEquals("k: no value for a in {a}", format("{a}", icu = icu))
        assertEquals("k: missing the other case in {a, plural, one {x}}", format("{a, plural, one {x}}", icu = icu))
    }

    @Test
    fun stopsAtAHostileDepth() {
        val message = "{a, select, other {".repeat(5000) + "}}".repeat(5000)
        assertEquals(message, format(message, "a" to "x"))
    }

    @Test
    fun worksThroughTranslate() {
        val i18n =
            I18next {
                lng = "pt"
                messageFormat = IcuMessageFormat()
                resources =
                    mapOf(
                        "pt" to
                            mapOf(
                                "translation" to
                                    ResourceJson.parse(
                                        """{"files": "{count, plural, one {# arquivo} other {# arquivos}} de {name}"}""",
                                    ),
                            ),
                    )
            }
        assertEquals("2.000 arquivos de Ana", i18n.t("files", "count" to 2000, "name" to "Ana"))
    }

    @Test
    fun formatsWithUnicodeExtensionsInTheLanguage() {
        assertEquals("1.234,5", format("{v, number}", "v" to 1234.5, language = "de-DE-u-nu-latn"))
    }

    @Test
    fun ignoresWhatSeparatesTheFieldsOfADateSkeleton() {
        val date = "v" to "2023-11-14T22:13:00"
        assertEquals("11/14/2023", format("{v, date, ::yyyy-MM-dd}", date))
        assertEquals("22:13", format("{v, date, ::HH:mm}", date))
    }

    @Test
    fun countsTheHoursOfATimeStyleAsAsked() {
        fun time(
            hour12: Boolean,
            language: String,
        ): String {
            val style = mapOf("timeStyle" to JsonPrimitive("short"), "hour12" to JsonPrimitive(hour12))
            val icu = IcuMessageFormat(IcuStyles(time = mapOf("s" to style)))
            return format("{v, time, s}", "v" to "2023-11-14T22:13:00", language = language, icu = icu)
        }
        assertEquals("22:13", time(false, "en"))
        assertEquals(
            "10:13 PM",
            time(true, "de")
                .replace('\u202F', ' ')
                .replace('\u00A0', ' ')
                .uppercase()
                .replace(".", "")
                .replace("NACHM", "PM"),
        )
    }

    @Test
    fun countsTwelveHoursWhereTheLocaleQuotesAnH() {
        val text = format("{v, time, ::hm}", "v" to "2023-11-14T22:13:00", language = "fr-CA")
        assertEquals(true, "10" in text && "22" !in text, text)
    }

    @Test
    fun writesACurrencyItDoesNotKnowAsItsCode() {
        val text = format("{v, number, ::currency/XYZ}", "v" to 3)
        assertEquals("XYZ 3.00", text.replace('\u00A0', ' '))
    }

    @Test
    fun keepsNumbersAndZerosAtTheEdges() {
        assertEquals("0.00%", format("{v, number, ::percent @@@}", "v" to 0))
        // These once ended the process on iOS and macOS.
        for (value in listOf(1e126, 1e127, 1e128, 1e130, 1e300)) {
            assertEquals(false, "NaN" in format("{v, number, percent}", "v" to value))
        }
        for (language in listOf("en-u-nu-xyz", "en_US@numbers=roman")) {
            assertEquals("1,234.5", format("{v, number}", "v" to 1234.5, language = language))
        }
    }

    @Test
    fun readsTimeZonesAsIntlDoes() {
        fun hour(zone: String): String {
            val style =
                mapOf(
                    "hour" to JsonPrimitive("2-digit"),
                    "minute" to JsonPrimitive("2-digit"),
                    "hourCycle" to JsonPrimitive("h23"),
                    "timeZone" to JsonPrimitive(zone),
                )
            val icu = IcuMessageFormat(IcuStyles(time = mapOf("s" to style)))
            return format("{v, time, s}", "v" to 1_700_000_000_000, icu = icu)
        }
        assertEquals("17:13", hour("EST"))
        assertEquals("17:13", hour("america/new_york"))
    }

    @Test
    fun roundsSmallValuesAndPadsSignificantOnes() {
        assertEquals("1", format("{v, number, ::precision-integer rounding-mode-ceiling}", "v" to 0.05))
        assertEquals("-1", format("{v, number, ::precision-integer rounding-mode-floor}", "v" to -0.05))
        assertEquals("-0", format("{v, number, ::precision-integer rounding-mode-ceiling}", "v" to -0.05))
        assertEquals("005.0", format("{v, number, ::integer-width/*000 @@}", "v" to 5))
        val code = format("{v, number, ::currency/USD unit-width-short sign-accounting}", "v" to -5)
        assertEquals("(USD 5.00)", code.replace('\u00A0', ' '))
    }

    @Test
    fun countsOldDatesInTheGregorianCalendar() {
        assertEquals("November 14, 1200", format("{v, date, long}", "v" to "1200-11-14"))
        val style = mapOf("dateStyle" to JsonPrimitive("long"), "timeZone" to JsonPrimitive("UTC"))
        val icu = IcuMessageFormat(IcuStyles(date = mapOf("s" to style)))
        assertEquals("January 1, 1200", format("{v, date, s}", "v" to -24_298_876_800_000, icu = icu))
    }
}
