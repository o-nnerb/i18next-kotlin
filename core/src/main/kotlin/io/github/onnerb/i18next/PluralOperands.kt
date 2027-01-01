// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

private const val SHOWN_DECIMALS = 3
private const val INTEGER_DIGITS = 18

/**
 * CLDR plural operands of a number (https://unicode.org/reports/tr35/tr35-numbers.html#Operands). The compact-notation
 * operands, `c` and `e`, are always 0: a plain number has no exponent.
 *
 * @property n absolute value.
 * @property i integer digits.
 * @property v count of visible fraction digits, with trailing zeros.
 * @property w count of visible fraction digits, without trailing zeros.
 * @property f visible fraction digits, with trailing zeros.
 * @property t visible fraction digits, without trailing zeros.
 */
internal class PluralOperands private constructor(
    val n: Double,
    integer: String,
    fraction: String,
) {
    val i: Long = integer.toLongOrNull() ?: 0
    val v: Int = fraction.length
    val f: Long = fraction.toLongOrNull() ?: 0
    val w: Int
    val t: Long

    init {
        val trimmed = fraction.trimEnd('0')
        w = trimmed.length
        t = trimmed.toLongOrNull() ?: 0
    }

    companion object {
        /**
         * From a number, as `Intl.PluralRules` reads it: three decimals at most, rounded half up on the decimal digits
         * (`1.0005` is 1.001), and of a huge one the last 18 integer digits. A double carries no trailing zeros.
         */
        fun of(value: Double): PluralOperands {
            if (!value.isFinite()) return PluralOperands(Double.POSITIVE_INFINITY, "0", "")
            val shown =
                BigDecimal
                    .valueOf(abs(value))
                    .setScale(SHOWN_DECIMALS, RoundingMode.HALF_UP)
                    .stripTrailingZeros()
                    .toPlainString()
            return PluralOperands(
                shown.toDouble(),
                shown.substringBefore('.').takeLast(INTEGER_DIGITS),
                shown.substringAfter('.', ""),
            )
        }

        /** From a decimal string such as `"1.50"`, keeping its visible fraction digits. */
        fun ofDecimal(text: String): PluralOperands? {
            if (!decimal.matches(text)) return null
            val unsigned = text.removePrefix("-")
            return PluralOperands(
                unsigned.toDouble(),
                unsigned.substringBefore('.'),
                unsigned.substringAfter('.', ""),
            )
        }

        private val decimal = Regex("""-?[0-9]+(\.[0-9]*)?""")
    }
}
