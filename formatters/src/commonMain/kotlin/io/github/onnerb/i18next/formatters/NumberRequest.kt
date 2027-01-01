// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.FormatContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10

internal enum class NumberStyle { DECIMAL, PERCENT, CURRENCY, UNIT }

internal enum class CurrencyDisplay { SYMBOL, CODE, NAME }

internal enum class SignDisplay { AUTO, NEVER, ALWAYS, EXCEPT_ZERO, NEGATIVE }

/** `Intl`'s `roundingMode`, with `halfCeil` and `halfFloor` already turned into one of the two halves. */
internal enum class Rounding { CEILING, FLOOR, EXPAND, TRUNCATE, HALF_EXPAND, HALF_TRUNC, HALF_EVEN }

/** What a platform is asked to write a number with. */
internal data class NumberRequest(
    val style: NumberStyle = NumberStyle.DECIMAL,
    val currency: String? = null,
    val currencyDisplay: CurrencyDisplay = CurrencyDisplay.SYMBOL,
    val accounting: Boolean = false,
    val unit: String? = null,
    val unitDisplay: String = "short",
    val minimumIntegerDigits: Int = 1,
    val minimumFractionDigits: Int = 0,
    val maximumFractionDigits: Int = 3,
    /** When set, the fraction and integer digits don't apply. */
    val significantDigits: IntRange? = null,
    val rounding: Rounding = Rounding.HALF_EXPAND,
    val sign: SignDisplay = SignDisplay.AUTO,
    val grouping: Boolean = true,
)

/** The platform's number formatting, for [language] (null is the device's). */
internal expect fun platformNumber(
    value: Double,
    language: String?,
    request: NumberRequest,
): String

/** The symbol that stands between a mantissa and its exponent. */
internal expect fun exponentSymbol(language: String?): String

internal fun formatNumber(
    value: JsonElement,
    context: FormatContext,
    currency: Boolean,
): JsonElement {
    // `Intl.NumberFormat` turns anything that isn't a number into NaN and prints that.
    val number = value.asNumber() ?: Double.NaN
    val options = FormatOptions(context.options)
    val notation = options.choice("notation", "standard", "scientific", "engineering", "compact") ?: "standard"
    if (notation == "compact") fail("compact notation is not supported")
    val request = numberRequest(options, currency, number)
    if (notation == "standard" || !number.isFinite()) {
        return JsonPrimitive(platformNumber(number, context.language, request))
    }
    if (request.style != NumberStyle.DECIMAL) fail("$notation notation is only supported for plain numbers")
    val step = if (notation == "engineering") 3 else 1
    return JsonPrimitive(exponential(number, step, context.language, request))
}

/** Scientific notation with the exponent a multiple of [step] (3 for engineering). */
private fun exponential(
    value: Double,
    step: Int,
    language: String?,
    request: NumberRequest,
): String {
    val mantissaRequest = request.copy(grouping = false)
    var exponent = 0
    if (value != 0.0) {
        exponent = floor(log10(abs(value))).toInt()
        exponent -= exponent.mod(step)
    }
    var mantissa = shifted(value, -exponent)
    var text = platformNumber(mantissa, language, mantissaRequest)
    // Rounding can carry into the next power: 999999 to two digits is 1E6.
    val limit = platformNumber(shifted(if (value < 0) -1.0 else 1.0, step), language, mantissaRequest)
    if (value != 0.0 && text == limit) {
        exponent += step
        mantissa = shifted(value, -exponent)
        text = platformNumber(mantissa, language, mantissaRequest)
    }
    val plain = NumberRequest(grouping = false)
    return text + exponentSymbol(language) + platformNumber(exponent.toDouble(), language, plain)
}

/** `value * 10^places`, with the decimal point of its digits moved, so no binary error is added. */
internal fun shifted(
    value: Double,
    places: Int,
): Double {
    val parts = value.toString().split('e', 'E')
    val exponent = parts.getOrNull(1)?.toInt() ?: 0
    return "${parts[0]}e${exponent + places}".toDouble()
}

internal fun numberRequest(
    options: FormatOptions,
    currencyFormatter: Boolean,
    number: Double,
): NumberRequest {
    val style =
        if (currencyFormatter) {
            NumberStyle.CURRENCY
        } else {
            when (options.choice("style", "decimal", "percent", "currency", "unit")) {
                "percent" -> NumberStyle.PERCENT
                "currency" -> NumberStyle.CURRENCY
                "unit" -> NumberStyle.UNIT
                else -> NumberStyle.DECIMAL
            }
        }
    var code: String? = null
    var display = CurrencyDisplay.SYMBOL
    if (style == NumberStyle.CURRENCY) {
        val given = options.string("currency") ?: fail("currency code is required")
        if (given.length != 3 || !given.all { it in 'a'..'z' || it in 'A'..'Z' }) fail("invalid currency code $given")
        code = given.uppercase()
        display =
            when (options.choice("currencyDisplay", "symbol", "narrowSymbol", "code", "name")) {
                "code" -> CurrencyDisplay.CODE
                "name" -> CurrencyDisplay.NAME
                "narrowSymbol" -> fail("currencyDisplay: narrowSymbol is not supported")
                else -> CurrencyDisplay.SYMBOL
            }
    }
    val unit = if (style == NumberStyle.UNIT) options.string("unit") ?: fail("unit is required") else null

    val sign =
        when (options.choice("signDisplay", "auto", "never", "always", "exceptZero", "negative")) {
            "never" -> SignDisplay.NEVER
            "always" -> SignDisplay.ALWAYS
            "exceptZero" -> SignDisplay.EXCEPT_ZERO
            "negative" -> SignDisplay.NEGATIVE
            else -> SignDisplay.AUTO
        }
    val negative = number < 0
    val mode =
        options.choice(
            "roundingMode",
            "ceil",
            "floor",
            "expand",
            "trunc",
            "halfCeil",
            "halfFloor",
            "halfExpand",
            "halfTrunc",
            "halfEven",
        )
    val rounding =
        when (mode) {
            "ceil" -> Rounding.CEILING
            "floor" -> Rounding.FLOOR
            "expand" -> Rounding.EXPAND
            "trunc" -> Rounding.TRUNCATE
            "halfTrunc" -> Rounding.HALF_TRUNC
            "halfEven" -> Rounding.HALF_EVEN
            "halfCeil" -> if (negative) Rounding.HALF_TRUNC else Rounding.HALF_EXPAND
            "halfFloor" -> if (negative) Rounding.HALF_EXPAND else Rounding.HALF_TRUNC
            else -> Rounding.HALF_EXPAND
        }

    val integer = options.int("minimumIntegerDigits") ?: 1
    if (integer !in 1..21) fail("invalid integer digits")

    // `Intl` caps decimals at 3, percents at 0 and currencies at their own.
    val (defaultMinimum, defaultMaximum) =
        when (style) {
            NumberStyle.PERCENT -> 0 to 0
            NumberStyle.CURRENCY -> currencyDigits(code).let { it to it }
            else -> 0 to 3
        }

    val minimumSignificant = options.int("minimumSignificantDigits")
    val maximumSignificant = options.int("maximumSignificantDigits")
    var significant: IntRange? = null
    var minimum = defaultMinimum
    var maximum = defaultMaximum
    if (minimumSignificant != null || maximumSignificant != null) {
        val low = minimumSignificant ?: 1
        val high = maximumSignificant ?: 21
        if (low !in 1..21 || high !in low..21) fail("invalid significant digits")
        significant = low..high
    } else {
        // An unset bound follows the other: a minimum of 4 raises the maximum, a maximum of 1 lowers the minimum.
        val low = options.int("minimumFractionDigits")
        val high = options.int("maximumFractionDigits")
        minimum = low ?: minOf(defaultMinimum, high ?: defaultMinimum)
        maximum = high ?: maxOf(defaultMaximum, minimum)
        if (minimum !in 0..100 || maximum !in minimum..100) fail("invalid fraction digits")
    }

    return NumberRequest(
        style = style,
        currency = code,
        currencyDisplay = display,
        accounting = options.choice("currencySign", "standard", "accounting") == "accounting",
        unit = unit,
        unitDisplay = options.choice("unitDisplay", "short", "narrow", "long") ?: "short",
        minimumIntegerDigits = integer,
        minimumFractionDigits = minimum,
        maximumFractionDigits = maximum,
        significantDigits = significant,
        rounding = rounding,
        sign = sign,
        grouping = options.bool("useGrouping") ?: true,
    )
}

/** ISO 4217's decimals, as `Intl` has them. Platforms also know what cash is rounded to, which isn't the same. */
internal fun currencyDigits(code: String?): Int =
    when (code) {
        "BIF", "BYR", "CLP", "DJF", "GNF", "ISK", "JPY", "KMF", "KRW", "PYG", "RWF", "UGX", "UYI", "VND", "VUV",
        "XAF", "XOF", "XPF",
        -> 0

        "BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND" -> 3

        "CLF" -> 4

        else -> 2
    }

/**
 * The positive affixes and the negative ones, as a platform wrote them, turned into what `signDisplay` asks of a
 * number. `zero` says the number reads as zero once rounded.
 */
internal class Affixes(
    val positivePrefix: String,
    val positiveSuffix: String,
    val negativePrefix: String,
    val negativeSuffix: String,
) {
    fun forSign(
        sign: SignDisplay,
        zero: Boolean,
        minus: String,
        plus: String,
    ): Affixes {
        val unsigned = Affixes(positivePrefix, positiveSuffix, positivePrefix, positiveSuffix)
        val plused =
            if (minus in negativePrefix || minus in negativeSuffix) {
                Affixes(
                    negativePrefix.replace(minus, plus),
                    negativeSuffix.replace(minus, plus),
                    negativePrefix,
                    negativeSuffix,
                )
            } else {
                // Accounting writes a negative amount in parentheses.
                Affixes(plus + positivePrefix, positiveSuffix, negativePrefix, negativeSuffix)
            }
        return when (sign) {
            SignDisplay.AUTO -> this
            SignDisplay.NEVER -> unsigned
            SignDisplay.ALWAYS -> plused
            SignDisplay.EXCEPT_ZERO -> if (zero) unsigned else plused
            SignDisplay.NEGATIVE -> if (zero) unsigned else this
        }
    }
}
