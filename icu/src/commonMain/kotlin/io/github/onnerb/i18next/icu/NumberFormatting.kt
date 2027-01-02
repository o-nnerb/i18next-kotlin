// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import io.github.onnerb.i18next.Format
import io.github.onnerb.i18next.FormatContext
import io.github.onnerb.i18next.interpolationString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

/** `Intl`'s `roundingMode`, less the two that depend on the sign, which are resolved into these. */
internal enum class Rounding {
    CEILING,
    FLOOR,
    EXPAND,
    TRUNCATE,
    HALF_EVEN,
    HALF_EXPAND,
    HALF_TRUNCATE,
}

internal enum class NumberStyle {
    DECIMAL,
    PERCENT,
    CURRENCY,
}

/** Everything a platform needs to write a number. The fraction limits are unused with significant digits. */
internal data class NumberSpec(
    val style: NumberStyle,
    val currency: String?,
    val showsCurrencyCode: Boolean,
    val accounting: Boolean,
    val minimumIntegerDigits: Int,
    val fraction: IntRange,
    val significant: IntRange?,
    val grouping: Boolean,
    val rounding: Rounding,
    val showsPlus: Boolean,
)

internal expect fun formatNumber(
    value: Double,
    spec: NumberSpec,
    language: String?,
): String

// The longest a double needs; more is only zeros, and the platforms don't agree on how many they write.
private const val MAXIMUM_DIGITS = 100
private const val MAXIMUM_SIGNIFICANT_DIGITS = 21

// ISO 4217's decimals, as `Intl` has them.
private val currenciesWithoutDecimals =
    setOf(
        "BIF",
        "BYR",
        "CLP",
        "DJF",
        "GNF",
        "ISK",
        "JPY",
        "KMF",
        "KRW",
        "PYG",
        "RWF",
        "UGX",
        "UYI",
        "VND",
        "VUV",
        "XAF",
        "XOF",
        "XPF",
    )
private val currenciesWithThreeDecimals = setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")

/** `{x, number, …}` with the platform's formatter, for the `Intl.NumberFormat` options it can follow. */
internal object PlatformNumberFormat : Format {
    override fun format(
        value: JsonElement,
        context: FormatContext,
    ): JsonElement {
        val number = javaScriptToNumber(value)
        val options = context.options

        fun text(name: String): String? = options[name]?.interpolationString()

        fun choice(
            name: String,
            vararg allowed: String,
        ): String? {
            val given = text(name) ?: return null
            require(given in allowed) { "$name: $given is not supported" }
            return given
        }

        fun integer(
            name: String,
            range: IntRange,
        ): Int? {
            val given = text(name) ?: return null
            return requireNotNull(given.toIntOrNull()?.takeIf { it in range }) { "invalid $name" }
        }

        choice("notation", "standard")
        val style =
            when (choice("style", "decimal", "percent", "currency")) {
                "percent" -> NumberStyle.PERCENT
                "currency" -> NumberStyle.CURRENCY
                else -> NumberStyle.DECIMAL
            }
        var currency: String? = null
        var showsCode = false
        var accounting = false
        if (style == NumberStyle.CURRENCY) {
            val code = requireNotNull(text("currency")) { "currency code is required" }
            require(code.length == 3 && code.all { it in 'a'..'z' || it in 'A'..'Z' }) { "invalid currency code $code" }
            currency = code.uppercase()
            showsCode = choice("currencyDisplay", "symbol", "code") == "code"
            accounting = choice("currencySign", "standard", "accounting") == "accounting"
        }

        val minimumSignificant = integer("minimumSignificantDigits", 1..MAXIMUM_SIGNIFICANT_DIGITS)
        val maximumSignificant = integer("maximumSignificantDigits", 1..MAXIMUM_SIGNIFICANT_DIGITS)
        var significant: IntRange? = null
        if (minimumSignificant != null || maximumSignificant != null) {
            val low = minimumSignificant ?: 1
            val high = maximumSignificant ?: MAXIMUM_SIGNIFICANT_DIGITS
            require(low <= high) { "invalid significant digits" }
            significant = low..high
        }

        val decimals =
            when {
                style == NumberStyle.PERCENT -> 0..0
                style == NumberStyle.DECIMAL -> 0..3
                currency in currenciesWithoutDecimals -> 0..0
                currency == "CLF" -> 4..4
                currency in currenciesWithThreeDecimals -> 3..3
                else -> 2..2
            }
        // An unset bound follows the other: a minimum of 4 raises the maximum, a maximum of 1 lowers the minimum.
        val minimum = integer("minimumFractionDigits", 0..MAXIMUM_DIGITS)
        val maximum = integer("maximumFractionDigits", 0..MAXIMUM_DIGITS)
        val low = minimum ?: minOf(decimals.first, maximum ?: decimals.first)
        val high = maximum ?: maxOf(decimals.last, low)
        require(low <= high) { "invalid fraction digits" }

        val negative = number < 0 || (number == 0.0 && 1 / number < 0)
        val rounding =
            when (
                choice(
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
            ) {
                "ceil" -> Rounding.CEILING
                "floor" -> Rounding.FLOOR
                "expand" -> Rounding.EXPAND
                "trunc" -> Rounding.TRUNCATE
                "halfEven" -> Rounding.HALF_EVEN
                "halfTrunc" -> Rounding.HALF_TRUNCATE
                "halfCeil" -> if (negative) Rounding.HALF_TRUNCATE else Rounding.HALF_EXPAND
                "halfFloor" -> if (negative) Rounding.HALF_EXPAND else Rounding.HALF_TRUNCATE
                else -> Rounding.HALF_EXPAND
            }

        val spec =
            NumberSpec(
                style = style,
                currency = currency,
                showsCurrencyCode = showsCode,
                accounting = accounting,
                minimumIntegerDigits = integer("minimumIntegerDigits", 1..MAXIMUM_SIGNIFICANT_DIGITS) ?: 1,
                fraction = low..high,
                significant = significant,
                grouping = text("useGrouping") != "false",
                rounding = rounding,
                showsPlus = false,
            )

        val sign = choice("signDisplay", "auto", "never", "always", "exceptZero", "negative") ?: "auto"
        var shown = formatNumber(number, spec, context.language)
        // A number that rounds to zero shows no nonzero digit.
        val isZero = !number.isInfinite() && shown.none { it.isDigit() && it.digitToInt() != 0 }
        val hasNoSign = number.isNaN() || sign == "never" || ((sign == "exceptZero" || sign == "negative") && isZero)
        if (hasNoSign) {
            if (negative) shown = formatNumber(abs(number), spec, context.language)
        } else if (!negative && (sign == "always" || sign == "exceptZero")) {
            shown = formatNumber(number, spec.copy(showsPlus = true), context.language)
        }
        // Foundation leaves the sign of a percentage off what isn't a number.
        if (number.isNaN() && style == NumberStyle.PERCENT && '%' !in shown) shown += "%"
        return JsonPrimitive(shown)
    }
}

/** JavaScript's `Number(value)`. */
internal fun javaScriptToNumber(value: JsonElement): Double {
    if (value !is JsonPrimitive) return Double.NaN
    val text = value.interpolationString()
    if (!value.isString) {
        return when (value.content) {
            "null" -> 0.0
            "true" -> 1.0
            "false" -> 0.0
            else -> value.content.toDoubleOrNull() ?: Double.NaN
        }
    }
    val trimmed = text.trim()
    return when {
        trimmed.isEmpty() -> 0.0
        decimalNumber.matches(trimmed) -> trimmed.toDouble()
        else -> Double.NaN
    }
}

// `toDouble` also takes `1d` or `NaN` on some platforms.
private val decimalNumber = Regex("[+-]?(Infinity|(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?)")
