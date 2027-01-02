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

internal fun localeOf(language: String?): NSLocale =
    when {
        language.isNullOrEmpty() -> NSLocale.currentLocale

        // Foundation can't format with some `-u-` extensions, such as `-u-nu-latn`, unless they are written its way,
        // as `@numbers=latn`.
        language.contains("-u-", ignoreCase = true) -> NSLocale(localeIdentifier = keywordForm(language))

        else -> NSLocale(localeIdentifier = language)
    }

private fun keywordForm(language: String): String =
    NSLocale.localeIdentifierFromComponents(NSLocale.componentsFromLocaleIdentifier(language))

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
            spec.showsCurrencyCode -> NSNumberFormatterCurrencyISOCodeStyle
            spec.accounting -> NSNumberFormatterCurrencyAccountingStyle
            else -> NSNumberFormatterCurrencyStyle
        }
    spec.currency?.let { format.currencyCode = it }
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
    // A double loses digits inside the formatter, and `Intl` rounds the shortest ones that read back as it. A decimal
    // number has no infinity, nor a negative zero.
    val number =
        if (value.isFinite() && value != 0.0) {
            // A magnitude beyond `NSDecimalNumber` reads as NaN.
            NSDecimalNumber(string = value.toString()).takeUnless { it.doubleValue.isNaN() }
                ?: NSNumber.numberWithDouble(value)
        } else {
            NSNumber.numberWithDouble(value)
        }
    return requireNotNull(format.stringFromNumber(number)) { "can't format $value" }
}
