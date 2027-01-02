// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

internal fun localeOf(language: String?): Locale =
    if (language.isNullOrEmpty()) Locale.getDefault() else Locale.forLanguageTag(language.replace('_', '-'))

private val Rounding.mode: RoundingMode
    get() =
        when (this) {
            Rounding.CEILING -> RoundingMode.CEILING
            Rounding.FLOOR -> RoundingMode.FLOOR
            Rounding.EXPAND -> RoundingMode.UP
            Rounding.TRUNCATE -> RoundingMode.DOWN
            Rounding.HALF_EVEN -> RoundingMode.HALF_EVEN
            Rounding.HALF_EXPAND -> RoundingMode.HALF_UP
            Rounding.HALF_TRUNCATE -> RoundingMode.HALF_DOWN
        }

internal actual fun formatNumber(
    value: Double,
    spec: NumberSpec,
    language: String?,
): String {
    var locale = localeOf(language)
    val format =
        when (spec.style) {
            NumberStyle.DECIMAL -> {
                NumberFormat.getNumberInstance(locale)
            }

            NumberStyle.PERCENT -> {
                NumberFormat.getPercentInstance(locale)
            }

            NumberStyle.CURRENCY -> {
                // A runtime that ignores the extension writes a negative amount with its minus sign.
                if (spec.accounting) {
                    locale =
                        Locale
                            .Builder()
                            .setLocale(locale)
                            .setUnicodeLocaleKeyword("cf", "account")
                            .build()
                }
                NumberFormat.getCurrencyInstance(locale)
            }
        } as DecimalFormat

    if (spec.currency != null) {
        // `Intl` takes any well-formed code, and writes one Java doesn't know as it is.
        val known = runCatching { Currency.getInstance(spec.currency) }.getOrNull()
        if (known != null) format.currency = known
        val symbols = format.decimalFormatSymbols
        if (known == null || spec.showsCurrencyCode) {
            symbols.currencySymbol = spec.currency
            format.decimalFormatSymbols = symbols
        }
        // As `Intl`, a no-break space sets apart a number from letters written right before it.
        if (format.positivePrefix.lastOrNull()?.isLetter() == true) {
            symbols.currencySymbol = symbols.currencySymbol + "\u00A0"
            format.decimalFormatSymbols = symbols
        }
    }
    format.roundingMode = spec.rounding.mode
    format.isGroupingUsed = spec.grouping
    format.minimumIntegerDigits = spec.minimumIntegerDigits
    if (spec.showsPlus) {
        // The plus goes where the locale puts the minus; in accounting, which has none, before the positive number.
        val minus = format.decimalFormatSymbols.minusSign
        if (minus in format.negativePrefix + format.negativeSuffix) {
            val suffix = format.negativeSuffix.replace(minus, '+')
            format.positivePrefix = format.negativePrefix.replace(minus, '+')
            format.positiveSuffix = suffix
        } else {
            format.positivePrefix = "+" + format.positivePrefix
        }
    }

    // `Intl` rounds the shortest digits of a number, not its binary value. A zero keeps its sign as a double.
    var decimal: BigDecimal? = if (value.isFinite() && value != 0.0) BigDecimal(value.toString()) else null
    var fraction = spec.fraction
    val significant = spec.significant
    if (significant != null) {
        val rounded =
            (decimal ?: BigDecimal.ZERO)
                .round(MathContext(significant.last, spec.rounding.mode))
                .stripTrailingZeros()
        // How many decimals show the digits there are, then as many as the minimum asks for.
        val scale = maxOf(rounded.scale(), significant.first - rounded.precision() + rounded.scale())
        // A zero has no digits for the two places of a percentage to move.
        val shift = if (spec.style == NumberStyle.PERCENT && decimal != null) 2 else 0
        val decimals = maxOf(0, scale - shift)
        fraction = decimals..decimals
        if (decimal != null) decimal = rounded
    }
    format.maximumFractionDigits = fraction.last
    format.minimumFractionDigits = fraction.first
    if (significant == null && decimal != null) {
        // Rounded here: `DecimalFormat` gets `ceil`, `floor` and `expand` wrong for values that round to one digit.
        // A value that rounds to zero goes back to being a double, which keeps its sign.
        val shift = if (spec.style == NumberStyle.PERCENT) 2 else 0
        val rounded = decimal.movePointRight(shift).setScale(fraction.last, spec.rounding.mode).movePointLeft(shift)
        if (rounded.signum() == 0) return format.format(if (value < 0) -0.0 else 0.0)
        decimal = rounded
    }
    return decimal?.let { format.format(it) } ?: format.format(value)
}
