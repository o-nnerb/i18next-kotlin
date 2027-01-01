// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.math.abs

/**
 * The decimal digits of a finite magnitude: `0.[digits] × 10^[point]`, with no zeros at either end.
 *
 * Written here because platforms differ in how they print a double, and not all of them find the fewest digits that
 * read back as the same number, which is what JavaScript prints.
 */
internal class DecimalDigits private constructor(
    val digits: String,
    val point: Int,
) {
    /** At most [decimals] decimals, rounded half up on these digits. */
    fun rounded(decimals: Int): DecimalDigits {
        val kept = point + decimals
        if (kept >= digits.length) return this
        if (kept < 0) return DecimalDigits("", 0)
        val head = digits.take(kept)
        return if (digits[kept] >= '5') normalized(increment(head), point - kept) else normalized(head, point - kept)
    }

    /** The whole part, without leading zeros: `0` when there is none. */
    val integerPart: String
        get() =
            when {
                point <= 0 -> "0"
                point >= digits.length -> digits + "0".repeat(point - digits.length)
                else -> digits.take(point)
            }

    /** The digits after the decimal point, without trailing zeros. */
    val fractionPart: String
        get() =
            when {
                point >= digits.length -> ""
                point >= 0 -> digits.substring(point)
                else -> "0".repeat(-point) + digits
            }

    /** Without an exponent. */
    fun plain(): String = if (fractionPart.isEmpty()) integerPart else "$integerPart.$fractionPart"

    companion object {
        private val zero = DecimalDigits("", 0)

        /** The fewest digits that read back as [magnitude], which is finite and not negative. */
        fun of(magnitude: Double): DecimalDigits {
            if (magnitude == 0.0) return zero
            var shortest = parse(magnitude.toString())
            while (shortest.digits.length > 1) {
                shortest = shorter(shortest, magnitude) ?: break
            }
            return shortest
        }

        // One digit less, the nearer of the two candidates first, if either still reads back as the same number.
        private fun shorter(
            value: DecimalDigits,
            magnitude: Double,
        ): DecimalDigits? {
            val head = value.digits.dropLast(1)
            val exponent = value.point - head.length
            val down = head
            val up = increment(head)
            val candidates = if (value.digits.last() >= '5') listOf(up, down) else listOf(down, up)
            val found = candidates.firstOrNull { "${it}E$exponent".toDouble() == magnitude } ?: return null
            return normalized(found, exponent)
        }

        // `123.45`, `1.2345E-7`…
        private fun parse(text: String): DecimalDigits {
            val mantissa = text.substringBefore('E').substringBefore('e')
            val exponent = text.substring(mantissa.length).drop(1).toIntOrNull() ?: 0
            val whole = mantissa.substringBefore('.')
            val digits = whole + mantissa.substringAfter('.', "")
            return normalized(digits, exponent - (digits.length - whole.length))
        }

        // The integer [digits] times 10^[exponent].
        private fun normalized(
            digits: String,
            exponent: Int,
        ): DecimalDigits {
            val significant = digits.trimStart('0')
            if (significant.isEmpty()) return zero
            return DecimalDigits(significant.trimEnd('0'), significant.length + exponent)
        }

        private fun increment(digits: String): String {
            val last = digits.indexOfLast { it != '9' }
            val zeros = "0".repeat(digits.length - 1 - last)
            return if (last < 0) "1$zeros" else digits.take(last) + (digits[last] + 1) + zeros
        }
    }
}

private const val LARGEST_PLAIN_POINT = 21
private const val SMALLEST_PLAIN_POINT = -5

/** `Number.prototype.toString`: plain digits from 1e-6 up to 1e21, exponent form outside that range. */
internal fun javaScriptNumber(value: Double): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value < 0) "-Infinity" else "Infinity"
    if (value == 0.0) return "0"

    val sign = if (value < 0) "-" else ""
    val decimal = DecimalDigits.of(abs(value))
    if (decimal.point in SMALLEST_PLAIN_POINT..LARGEST_PLAIN_POINT) return sign + decimal.plain()

    val rest = decimal.digits.drop(1)
    val mantissa = decimal.digits.take(1) + if (rest.isEmpty()) "" else ".$rest"
    val exponent = decimal.point - 1
    return sign + mantissa + "e" + (if (exponent < 0) "-" else "+") + abs(exponent)
}
