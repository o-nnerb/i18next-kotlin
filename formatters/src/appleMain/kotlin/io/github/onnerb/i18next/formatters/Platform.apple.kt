// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterFullStyle
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCurrencyCode
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyAccountingStyle
import platform.Foundation.NSNumberFormatterCurrencyISOCodeStyle
import platform.Foundation.NSNumberFormatterCurrencyPluralStyle
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterPercentStyle
import platform.Foundation.NSNumberFormatterRoundCeiling
import platform.Foundation.NSNumberFormatterRoundDown
import platform.Foundation.NSNumberFormatterRoundFloor
import platform.Foundation.NSNumberFormatterRoundHalfDown
import platform.Foundation.NSNumberFormatterRoundHalfEven
import platform.Foundation.NSNumberFormatterRoundHalfUp
import platform.Foundation.NSNumberFormatterRoundUp
import platform.Foundation.NSNumberFormatterScientificStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.componentsFromLocaleIdentifier
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.defaultTimeZone
import platform.Foundation.localeIdentifier
import platform.Foundation.localeIdentifierFromComponents
import platform.Foundation.numberWithDouble
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.Foundation.timeZoneWithAbbreviation
import platform.Foundation.timeZoneWithName
import kotlin.math.abs

private fun localeOf(language: String?): NSLocale =
    when {
        language.isNullOrEmpty() -> NSLocale.currentLocale

        // Foundation can't format with some `-u-` extensions, such as `-u-nu-latn`, unless they are written its way,
        // as `@numbers=latn`.
        language.contains("-u-", ignoreCase = true) -> NSLocale(localeIdentifier = keywordForm(language))

        else -> NSLocale(localeIdentifier = language)
    }

private fun keywordForm(language: String): String =
    NSLocale.localeIdentifierFromComponents(NSLocale.componentsFromLocaleIdentifier(language))

internal actual fun platformNumber(
    value: Double,
    language: String?,
    request: NumberRequest,
): String {
    // Foundation's currency-name style ignores every other option, so the number is written as a decimal one and
    // only the name comes from that style.
    val named = request.style == NumberStyle.CURRENCY && request.currencyDisplay == CurrencyDisplay.NAME
    val formatter = NSNumberFormatter()
    formatter.locale = localeOf(language)
    formatter.numberStyle =
        when (request.style) {
            NumberStyle.PERCENT -> {
                NSNumberFormatterPercentStyle
            }

            NumberStyle.CURRENCY -> {
                when {
                    request.currencyDisplay == CurrencyDisplay.CODE -> NSNumberFormatterCurrencyISOCodeStyle
                    named -> NSNumberFormatterDecimalStyle
                    request.accounting -> NSNumberFormatterCurrencyAccountingStyle
                    else -> NSNumberFormatterCurrencyStyle
                }
            }

            else -> {
                NSNumberFormatterDecimalStyle
            }
        }
    request.currency?.let { formatter.currencyCode = it }
    formatter.usesGroupingSeparator = request.grouping
    formatter.roundingMode =
        when (request.rounding) {
            Rounding.CEILING -> NSNumberFormatterRoundCeiling
            Rounding.FLOOR -> NSNumberFormatterRoundFloor
            Rounding.EXPAND -> NSNumberFormatterRoundUp
            Rounding.TRUNCATE -> NSNumberFormatterRoundDown
            Rounding.HALF_EXPAND -> NSNumberFormatterRoundHalfUp
            Rounding.HALF_TRUNC -> NSNumberFormatterRoundHalfDown
            Rounding.HALF_EVEN -> NSNumberFormatterRoundHalfEven
        }
    val significant = request.significantDigits
    if (significant == null) {
        formatter.minimumIntegerDigits = request.minimumIntegerDigits.toULong()
        formatter.maximumFractionDigits = request.maximumFractionDigits.toULong()
        formatter.minimumFractionDigits = request.minimumFractionDigits.toULong()
    } else {
        formatter.usesSignificantDigits = true
        formatter.maximumSignificantDigits = significant.last.toULong()
        formatter.minimumSignificantDigits = significant.first.toULong()
    }
    if (request.sign != SignDisplay.AUTO) applySign(formatter, value, request.sign)

    val text = formatter.stringFromNumber(NSNumber.numberWithDouble(value)) ?: fail("can't format $value")
    return when {
        named -> withCurrencyName(text, value, formatter, request.currency.orEmpty())
        request.style == NumberStyle.UNIT -> measured(value, formatter, request)
        else -> text
    }
}

/**
 * [number], as [formatter] wrote [value], followed or preceded by the name of the currency [code], in the plural form
 * and the place Foundation gives it.
 */
private fun withCurrencyName(
    number: String,
    value: Double,
    formatter: NSNumberFormatter,
    code: String,
): String {
    val names = NSNumberFormatter()
    // Foundation names the currency of the locale, not `currencyCode`, so the code has to be part of the locale.
    val components = NSLocale.componentsFromLocaleIdentifier(formatter.locale.localeIdentifier)
    val identifier = NSLocale.localeIdentifierFromComponents(components + (NSLocaleCurrencyCode to code))
    names.locale = NSLocale(localeIdentifier = identifier)
    names.numberStyle = NSNumberFormatterCurrencyPluralStyle
    names.currencyCode = code

    // The plural form is the one of the number as written, once rounded.
    val written = formatter.numberFromString(number)?.doubleValue ?: value
    val amount = if (written.isFinite()) abs(written) else 0.0
    val sample = names.stringFromNumber(NSNumber.numberWithDouble(amount)) ?: fail("can't name $code")
    val first = sample.indexOfFirst { it.isDigit() }
    if (first < 0) fail("can't name $code")
    return sample.replaceRange(first, sample.indexOfLast { it.isDigit() } + 1, number)
}

private fun applySign(
    formatter: NSNumberFormatter,
    value: Double,
    sign: SignDisplay,
) {
    val affixes =
        Affixes(
            formatter.positivePrefix,
            formatter.positiveSuffix,
            formatter.negativePrefix,
            formatter.negativeSuffix,
        )
    formatter.negativePrefix = affixes.positivePrefix
    formatter.negativeSuffix = affixes.positiveSuffix
    // What the number and zero read as without a sign tells whether it rounded to zero.
    val zero =
        formatter.stringFromNumber(NSNumber.numberWithDouble(abs(value))) ==
            formatter.stringFromNumber(NSNumber.numberWithDouble(0.0))
    val chosen = affixes.forSign(sign, zero, formatter.minusSign, formatter.plusSign)
    formatter.positivePrefix = chosen.positivePrefix
    formatter.positiveSuffix = chosen.positiveSuffix
    formatter.negativePrefix = chosen.negativePrefix
    formatter.negativeSuffix = chosen.negativeSuffix
}

internal actual fun exponentSymbol(language: String?): String {
    val formatter = NSNumberFormatter()
    formatter.locale = localeOf(language)
    formatter.numberStyle = NSNumberFormatterScientificStyle
    return formatter.exponentSymbol
}

internal actual fun platformDateTime(
    input: DateInput,
    language: String?,
    request: DateRequest,
): String {
    val locale = localeOf(language)
    val formatter = NSDateFormatter()
    formatter.locale = locale
    val zone = request.timeZone?.let(::timeZone) ?: NSTimeZone.defaultTimeZone
    formatter.timeZone = zone
    val date =
        when (input) {
            is DateInput.Instant -> NSDate.dateWithTimeIntervalSince1970(input.epochMilliseconds / 1000.0)
            is DateInput.Local -> local(input, zone)
        }

    fun bestPattern(skeleton: String): String? =
        NSDateFormatter.dateFormatFromTemplate(skeleton, options = 0u, locale = locale)

    val hour12 = request.hour12
    if (request.dateStyle == null && request.timeStyle == null) {
        var pattern = bestPattern(request.skeleton) ?: fail("no pattern for ${request.skeleton}")
        if (request.twoDigitHour) pattern = paddingHour(pattern)
        request.hourSymbol?.let { pattern = replacingHour(pattern, it) }
        formatter.dateFormat = pattern
    } else {
        formatter.dateStyle = style(request.dateStyle)
        formatter.timeStyle = style(request.timeStyle)
        if (request.timeStyle != null && hour12 != null) {
            val timeOnly = NSDateFormatter()
            timeOnly.locale = locale
            timeOnly.dateStyle = NSDateFormatterNoStyle
            timeOnly.timeStyle = style(request.timeStyle)
            formatter.dateFormat =
                withHourCycle(formatter.dateFormat, timeOnly.dateFormat, hour12, request.hourSymbol, ::bestPattern)
        }
    }
    return formatter.stringFromDate(date)
}

private fun style(name: String?) =
    when (name) {
        "full" -> NSDateFormatterFullStyle
        "long" -> NSDateFormatterLongStyle
        "medium" -> NSDateFormatterMediumStyle
        "short" -> NSDateFormatterShortStyle
        else -> NSDateFormatterNoStyle
    }

private fun timeZone(name: String): NSTimeZone {
    val zone =
        if (name.startsWith('+') || name.startsWith('-')) {
            val seconds = name.substring(1, 3).toInt() * 3600 + name.substring(4).toInt() * 60
            NSTimeZone.timeZoneForSecondsFromGMT((if (name.startsWith('-')) -seconds else seconds).toLong())
        } else {
            // Foundation's "UTC" is the Greenwich zone, which names itself "GMT".
            NSTimeZone.timeZoneWithName(if (name == "UTC") "Etc/UTC" else name)
                ?: NSTimeZone.timeZoneWithAbbreviation(name)
        }
    return zone ?: fail("invalid time zone $name")
}

private fun local(
    input: DateInput.Local,
    zone: NSTimeZone,
): NSDate {
    val calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian)
    calendar.timeZone = zone
    val components = NSDateComponents()
    components.year = input.year.toLong()
    components.month = input.month.toLong()
    components.day = input.day.toLong()
    components.hour = input.hour.toLong()
    components.minute = input.minute.toLong()
    components.second = input.second.toLong()
    components.nanosecond = input.millisecond * 1_000_000L
    return calendar.dateFromComponents(components) ?: fail("invalid date")
}
