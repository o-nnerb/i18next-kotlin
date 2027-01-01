// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals

/** Against `numbers.tsv`, which JavaScript wrote. */
class NumberTest {
    private val numbers =
        checkNotNull(NumberTest::class.java.getResource("/numbers.tsv"))
            .readText()
            .lines()
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split('\t') }

    @Test
    fun `numbers are written as JavaScript writes them`() {
        val wrong =
            numbers.mapNotNull { (bits, written, _) ->
                val actual = javaScriptNumber(Double.fromBits(bits.toULong(16).toLong()))
                if (actual == written) null else "$bits: $written, not $actual"
            }
        assertEquals(emptyList(), wrong.take(10), "${wrong.size} of ${numbers.size}")
    }

    @Test
    fun `plural rules see three decimals, rounded half up`() {
        val wrong =
            numbers.mapNotNull { (bits, _, shown) ->
                val magnitude = kotlin.math.abs(Double.fromBits(bits.toULong(16).toLong()))
                val actual = DecimalDigits.of(magnitude).rounded(3).plain()
                if (actual == shown) null else "$bits: $shown, not $actual"
            }
        assertEquals(emptyList(), wrong.take(10), "${wrong.size} of ${numbers.size}")
    }
}
