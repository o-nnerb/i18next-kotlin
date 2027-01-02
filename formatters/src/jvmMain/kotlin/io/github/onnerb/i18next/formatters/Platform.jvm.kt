// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

internal fun localeOf(language: String?): Locale =
    if (language.isNullOrEmpty()) Locale.getDefault() else Locale.forLanguageTag(language.replace('_', '-'))

internal actual fun platformNumber(
    value: Double,
    language: String?,
    request: NumberRequest,
): String {
    val locale = localeOf(language)
    if (request.style == NumberStyle.UNIT) fail("units are not supported on the JVM and Android")
    if (request.accounting) fail("currencySign: accounting is not supported on the JVM and Android")
    if (request.currencyDisplay == CurrencyDisplay.NAME) {
        fail("currencyDisplay: name is not supported on the JVM and Android")
    }

    val format =
        when (request.style) {
            NumberStyle.PERCENT -> NumberFormat.getPercentInstance(locale)
            NumberStyle.CURRENCY -> NumberFormat.getCurrencyInstance(locale)
            else -> NumberFormat.getNumberInstance(locale)
        } as? DecimalFormat ?: fail("no decimal format for $locale")
    if (request.style == NumberStyle.CURRENCY) applyCurrency(format, request)

    format.isGroupingUsed = request.grouping
    format.roundingMode = request.rounding.mode()

    // The decimal digits of the Double, not its binary value: 1.005 rounds up, as in `Intl`.
    val decimal = if (value.isFinite()) BigDecimal.valueOf(value) else null
    val significant = request.significantDigits
    if (significant == null) {
        format.minimumIntegerDigits = request.minimumIntegerDigits
        // The maximum goes first: setting a minimum above it would raise it.
        format.maximumFractionDigits = request.maximumFractionDigits
        format.minimumFractionDigits = request.minimumFractionDigits
    } else if (decimal != null) {
        val scale = if (request.style == NumberStyle.PERCENT) 2 else 0
        val digits = fractionDigits(decimal.movePointRight(scale), significant, request.rounding.mode())
        format.minimumIntegerDigits = 1
        format.maximumFractionDigits = digits.second
        format.minimumFractionDigits = digits.second
        // Rounded here, as `DecimalFormat` can't round off integer digits.
        return signed(format, digits.first.movePointLeft(scale), value, request)
    }
    // Rounded here: `DecimalFormat` gets `ceil`, `floor` and `expand` wrong for values that round to one digit.
    val scale = if (request.style == NumberStyle.PERCENT) 2 else 0
    val rounded =
        decimal
            ?.movePointRight(scale)
            ?.setScale(request.maximumFractionDigits, request.rounding.mode())
            ?.movePointLeft(scale)
    return signed(format, rounded, value, request)
}

/** [value] rounded to the significant digits, and the decimals it is then written with. */
private fun fractionDigits(
    value: BigDecimal,
    significant: IntRange,
    rounding: RoundingMode,
): Pair<BigDecimal, Int> {
    if (value.signum() == 0) return value to significant.first - 1
    val rounded = value.round(MathContext(significant.last, rounding)).stripTrailingZeros()
    val missing = maxOf(significant.first - rounded.precision(), 0)
    return rounded to maxOf(rounded.scale() + missing, 0)
}

private fun signed(
    format: DecimalFormat,
    decimal: BigDecimal?,
    value: Double,
    request: NumberRequest,
): String {
    fun write(): String =
        when {
            // As `Intl`, NaN keeps the percent sign or the currency.
            value.isNaN() -> {
                format.positivePrefix + format.decimalFormatSymbols.naN + format.positiveSuffix
            }

            decimal == null -> {
                format.format(value)
            }

            // `BigDecimal` has no negative zero, which `Intl` shows as "-0".
            value.toRawBits() < 0 && decimal.signum() == 0 -> {
                format.negativePrefix +
                    format.format(decimal).let {
                        it.removePrefix(format.positivePrefix).removeSuffix(format.positiveSuffix)
                    } + format.negativeSuffix
            }

            else -> {
                format.format(decimal)
            }
        }
    if (request.sign == SignDisplay.AUTO) return write()

    val symbols = format.decimalFormatSymbols
    val affixes =
        Affixes(format.positivePrefix, format.positiveSuffix, format.negativePrefix, format.negativeSuffix)
    val negativeValue = value.toRawBits() < 0
    format.negativePrefix = affixes.positivePrefix
    format.negativeSuffix = affixes.positiveSuffix
    // What the number and zero read as without a sign tells whether it rounded to zero.
    val magnitude = decimal?.abs()
    val zero = magnitude != null && format.format(magnitude) == format.format(BigDecimal.ZERO)
    val chosen = affixes.forSign(request.sign, zero, minusSign(symbols.minusSign, affixes), "+")
    format.positivePrefix = chosen.positivePrefix
    format.positiveSuffix = chosen.positiveSuffix
    format.negativePrefix = chosen.negativePrefix
    format.negativeSuffix = chosen.negativeSuffix
    val number =
        when {
            value.isNaN() -> chosen.positivePrefix + format.decimalFormatSymbols.naN + chosen.positiveSuffix
            decimal != null -> format.format(decimal.abs())
            else -> format.format(abs(value))
        }
    val body = number.removePrefix(chosen.positivePrefix).removeSuffix(chosen.positiveSuffix)
    return if (negativeValue) {
        chosen.negativePrefix + body + chosen.negativeSuffix
    } else {
        chosen.positivePrefix + body + chosen.positiveSuffix
    }
}

private fun minusSign(
    symbol: Char,
    affixes: Affixes,
): String = if (symbol in affixes.negativePrefix || symbol in affixes.negativeSuffix) symbol.toString() else "-"

private fun applyCurrency(
    format: DecimalFormat,
    request: NumberRequest,
) {
    val code = request.currency.orEmpty()
    val known = runCatching { Currency.getInstance(code) }.getOrNull()
    if (known != null) format.currency = known
    // `Intl` takes any well-formed code, and writes an unknown one as it is.
    if (known == null || request.currencyDisplay == CurrencyDisplay.CODE) {
        val symbols = format.decimalFormatSymbols
        symbols.currencySymbol = code
        format.decimalFormatSymbols = symbols
        // As `Intl`, keep a code apart from the number.
        format.positivePrefix = format.positivePrefix.spaced(code, after = true)
        format.negativePrefix = format.negativePrefix.spaced(code, after = true)
        format.positiveSuffix = format.positiveSuffix.spaced(code, after = false)
        format.negativeSuffix = format.negativeSuffix.spaced(code, after = false)
    }
    // As `Intl`, a symbol that ends in a letter, such as `CZK` in English, doesn't touch the number.
    if (format.positivePrefix.lastOrNull()?.isLetter() == true) format.positivePrefix += "\u00A0"
    if (format.negativePrefix.lastOrNull()?.isLetter() == true) format.negativePrefix += "\u00A0"
}

private fun String.spaced(
    code: String,
    after: Boolean,
): String =
    when {
        after && endsWith(code) -> "$this\u00A0"
        !after && startsWith(code) -> "\u00A0$this"
        else -> this
    }

private fun Rounding.mode(): RoundingMode =
    when (this) {
        Rounding.CEILING -> RoundingMode.CEILING
        Rounding.FLOOR -> RoundingMode.FLOOR
        Rounding.EXPAND -> RoundingMode.UP
        Rounding.TRUNCATE -> RoundingMode.DOWN
        Rounding.HALF_EXPAND -> RoundingMode.HALF_UP
        Rounding.HALF_TRUNC -> RoundingMode.HALF_DOWN
        Rounding.HALF_EVEN -> RoundingMode.HALF_EVEN
    }

internal actual fun exponentSymbol(language: String?): String {
    val format = DecimalFormat("0E0", DecimalFormatSymbols.getInstance(localeOf(language)))
    val one = format.format(1L)
    return one.substring(1, one.length - 1)
}
