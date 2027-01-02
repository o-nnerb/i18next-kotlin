// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyAccountingStyle
import platform.Foundation.NSNumberFormatterCurrencyISOCodeStyle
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
import platform.Foundation.componentsFromLocaleIdentifier
import platform.Foundation.currentLocale
import platform.Foundation.localeIdentifierFromComponents
import platform.Foundation.numberWithDouble
import kotlin.math.abs

internal fun localeOf(language: String?): NSLocale =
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

internal actual fun formatNumber(
    value: Double,
    spec: NumberSpec,
    language: String?,
): String {
    val format = NSNumberFormatter()
    format.locale = localeOf(language)
    format.numberStyle =
        when {
            spec.style == NumberStyle.DECIMAL -> NSNumberFormatterDecimalStyle
            spec.style == NumberStyle.PERCENT -> NSNumberFormatterPercentStyle
            spec.accounting -> NSNumberFormatterCurrencyAccountingStyle
            spec.showsCurrencyCode -> NSNumberFormatterCurrencyISOCodeStyle
            else -> NSNumberFormatterCurrencyStyle
        }
    spec.currency?.let { format.currencyCode = it }
    // Accounting has no style of its own with the code: the code takes the place of the symbol.
    if (spec.accounting && spec.showsCurrencyCode) format.currencySymbol = spec.currency + "\u00A0"
    val significant = spec.significant
    if (significant != null) {
        format.usesSignificantDigits = true
        format.minimumSignificantDigits = significant.first.toULong()
        format.maximumSignificantDigits = significant.last.toULong()
    } else {
        format.maximumFractionDigits = spec.fraction.last.toULong()
        format.minimumFractionDigits = spec.fraction.first.toULong()
        format.minimumIntegerDigits = spec.minimumIntegerDigits.toULong()
    }
    format.usesGroupingSeparator = spec.grouping
    format.roundingMode =
        when (spec.rounding) {
            Rounding.CEILING -> NSNumberFormatterRoundCeiling
            Rounding.FLOOR -> NSNumberFormatterRoundFloor
            Rounding.EXPAND -> NSNumberFormatterRoundUp
            Rounding.TRUNCATE -> NSNumberFormatterRoundDown
            Rounding.HALF_EVEN -> NSNumberFormatterRoundHalfEven
            Rounding.HALF_EXPAND -> NSNumberFormatterRoundHalfUp
            Rounding.HALF_TRUNCATE -> NSNumberFormatterRoundHalfDown
        }
    if (spec.showsPlus) {
        // The plus goes where the locale puts the minus; in accounting, which has none, before the positive number.
        val minus = format.minusSign
        val prefix = format.negativePrefix
        val suffix = format.negativeSuffix
        if (minus in prefix + suffix) {
            format.positivePrefix = prefix.replace(minus, format.plusSign)
            format.positiveSuffix = suffix.replace(minus, format.plusSign)
        } else {
            format.positivePrefix = format.plusSign + format.positivePrefix
        }
    }
    // A double loses digits inside the formatter, and `Intl` rounds the shortest ones that read back as it. Far from
    // the limits of `NSDecimalNumber`, past which it reads NaN, or ends the process when a percentage multiplies it.
    // Neither has a zero keep its sign.
    val number =
        if (abs(value) in 1e-100..1e100) {
            NSDecimalNumber(string = value.toString())
        } else {
            NSNumber.numberWithDouble(value)
        }
    var text = requireNotNull(format.stringFromNumber(number)) { "can't format $value" }
    // Foundation leaves the minimum of integer digits out when it counts significant ones: the number it rounded to is
    // written again, with the decimals it showed.
    if (significant != null && spec.minimumIntegerDigits > 1 && value.isFinite()) {
        val rounded = requireNotNull(format.numberFromString(text)) { "can't format $value" }
        val separator = text.indexOf(format.decimalSeparator)
        val decimals = if (separator < 0) 0 else text.substring(separator + 1).count { it.isDigit() }
        format.usesSignificantDigits = false
        format.minimumIntegerDigits = spec.minimumIntegerDigits.toULong()
        format.maximumFractionDigits = decimals.toULong()
        format.minimumFractionDigits = decimals.toULong()
        text = requireNotNull(format.stringFromNumber(rounded)) { "can't format $value" }
    }
    return text
}
