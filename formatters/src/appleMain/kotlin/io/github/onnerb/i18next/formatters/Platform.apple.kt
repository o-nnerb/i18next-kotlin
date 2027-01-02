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
import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSLocale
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
import platform.Foundation.distantPast
import platform.Foundation.knownTimeZoneNames
import platform.Foundation.localeIdentifier
import platform.Foundation.localeIdentifierFromComponents
import platform.Foundation.numberWithDouble
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.Foundation.timeZoneWithAbbreviation
import platform.Foundation.timeZoneWithName
import kotlin.math.abs

private fun localeOf(language: String?): NSLocale =
    when {
        language.isNullOrEmpty() -> {
            NSLocale.currentLocale
        }

        // Foundation can't format with some `-u-` extensions, such as `-u-nu-latn`, unless they are written its way,
        // as `@numbers=latn`.
        language.contains("-u-", ignoreCase = true) || '@' in language -> {
            NSLocale(localeIdentifier = keywordForm(language))
        }

        else -> {
            NSLocale(localeIdentifier = language)
        }
    }

// A numbering system Foundation doesn't know makes it answer `nil` where it promises a text, which ends the process:
// it is left out, as `Intl` ignores it.
private fun keywordForm(language: String): String {
    val components = NSLocale.componentsFromLocaleIdentifier(language)
    val numbers = components["numbers"] as String?
    val known = numbers == null || numbers.lowercase() in numberingSystems
    return NSLocale.localeIdentifierFromComponents(if (known) components else components - "numbers")
}

// The numbering systems `Intl` takes: those with digits of their own.
private val numberingSystems =
    (
        "adlm ahom arab arabext bali beng bhks brah cakm cham deva diak fullwide gong gonm gujr guru hanidec " +
            "hmng hmnp java kali kawi khmr knda lana lanatham laoo latn lepc limb mathbold mathdbl mathmono mathsanb " +
            "mathsans mlym modi mong mroo mtei mymr mymrshan mymrtlng nagm newa nkoo olck orya osma rohg saur " +
            "segment shrd sind sinh sora sund takr talu tamldec telu thai tibt tirh tnsa vaii wara wcho"
    ).split(' ').toSet()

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

    var text = formatter.stringFromNumber(exact(value)) ?: fail("can't format $value")
    // As `Intl`, NaN keeps the percent sign or the currency, which Foundation leaves out.
    if (value.isNaN() && !named) text = formatter.positivePrefix + text + formatter.positiveSuffix
    return when {
        named -> withCurrencyName(text, value, formatter, request.currency.orEmpty())
        request.style == NumberStyle.UNIT -> measured(value, formatter, request)
        else -> text
    }
}

/**
 * [number], as [formatter] wrote [value], with the name of the currency [code] in the plural form of what was written,
 * on the side of the number Foundation puts it.
 */
private fun withCurrencyName(
    number: String,
    value: Double,
    formatter: NSNumberFormatter,
    code: String,
): String {
    val style = NSNumberFormatter()
    style.locale = formatter.locale
    style.numberStyle = NSNumberFormatterCurrencyPluralStyle
    // Only the side and the spacing come from this sample: its name is the one of the locale's currency.
    val sample = style.stringFromNumber(NSNumber.numberWithDouble(2.0)) ?: fail("can't name $code")
    val first = sample.indexOfFirst { it.isDigit() }
    if (first < 0) fail("can't name $code")
    val before = sample.substring(0, first)
    val after = sample.substring(sample.indexOfLast { it.isDigit() } + 1)

    // A pattern with `¤¤¤` writes the name of `currencyCode`, in the plural form of the digits it writes.
    val names = NSNumberFormatter()
    names.locale = formatter.locale
    names.numberStyle = NSNumberFormatterDecimalStyle
    names.currencyCode = code
    names.positiveFormat = "0 \u00A4\u00A4\u00A4"
    // The name is asked for the amount without its sign, which turns rounding up into rounding down.
    names.roundingMode =
        when {
            value >= 0 -> formatter.roundingMode
            formatter.roundingMode == NSNumberFormatterRoundCeiling -> NSNumberFormatterRoundFloor
            formatter.roundingMode == NSNumberFormatterRoundFloor -> NSNumberFormatterRoundCeiling
            else -> formatter.roundingMode
        }
    if (formatter.usesSignificantDigits) {
        names.usesSignificantDigits = true
        names.maximumSignificantDigits = formatter.maximumSignificantDigits
        names.minimumSignificantDigits = formatter.minimumSignificantDigits
    } else {
        names.maximumFractionDigits = formatter.maximumFractionDigits
        names.minimumFractionDigits = formatter.minimumFractionDigits
    }
    val amount = if (value.isFinite()) abs(value) else 0.0
    val name = names.stringFromNumber(exact(amount))?.substringAfter(' ') ?: fail("can't name $code")
    return if (before.any { it.isLetter() }) {
        name + before.takeLastWhile { it.isWhitespace() } + number
    } else {
        number + after.takeWhile { it.isWhitespace() } + name
    }
}

/**
 * The shortest digits that read back as [value], which are what `Intl` rounds: as a `Double`, 83.335 is a little less
 * and would round down.
 */
private fun exact(value: Double): NSNumber =
    // Far from the limits of `NSDecimalNumber`, past which it reads NaN, or ends the process when a percentage
    // multiplies it. Zero keeps its sign as a `Double`.
    if (abs(value) in 1e-100..1e100) {
        NSDecimalNumber(string = value.toString())
    } else {
        NSNumber.numberWithDouble(value)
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
        formatter.stringFromNumber(exact(abs(value))) ==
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
    // `Intl` counts every date in the Gregorian calendar; Foundation turns to the Julian one before 1582.
    formatter.gregorianStartDate = NSDate.distantPast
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
            // `Intl` reads the names of zones in any case.
            val known = NSTimeZone.knownTimeZoneNames.map { it as String }.firstOrNull { it.equals(name, true) }
            NSTimeZone.timeZoneWithName(if (name == "UTC") "Etc/UTC" else known ?: name)
                ?: NSTimeZone.timeZoneWithAbbreviation(name)
        }
    return zone ?: fail("invalid time zone $name")
}

private fun local(
    input: DateInput.Local,
    zone: NSTimeZone,
): NSDate {
    // `NSCalendar` is Julian before 1582: the days are counted here, and the zone takes its offset away.
    if (input.year < 1583) {
        val seconds =
            daysFromEpoch(input.year, input.month, input.day) * 86_400 +
                input.hour * 3_600 + input.minute * 60 + input.second
        val utc = NSDate.dateWithTimeIntervalSince1970(seconds + input.millisecond / 1000.0)
        val offset = zone.secondsFromGMTForDate(utc)
        return NSDate.dateWithTimeIntervalSince1970(seconds - offset + input.millisecond / 1000.0)
    }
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
