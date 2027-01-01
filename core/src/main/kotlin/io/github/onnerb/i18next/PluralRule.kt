// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/**
 * One condition of a CLDR plural rule, such as `v = 0 and i % 10 = 2..4 and i % 100 != 12..14`.
 * Syntax: https://unicode.org/reports/tr35/tr35-numbers.html#Language_Plural_Rules
 */
internal class PluralCondition private constructor(
    // Any of the groups, each one all of its relations.
    private val alternatives: List<List<Relation>>,
) {
    private class Relation(
        val operand: Char,
        val modulus: Long?,
        val negated: Boolean,
        val ranges: List<LongRange>,
    ) {
        fun matches(operands: PluralOperands): Boolean = contains(operands) != negated

        private fun contains(operands: PluralOperands): Boolean {
            val integer: Long? =
                when (operand) {
                    'i' -> operands.i
                    'v' -> operands.v.toLong()
                    'w' -> operands.w.toLong()
                    'f' -> operands.f
                    't' -> operands.t
                    'c', 'e' -> 0
                    else -> null
                }
            if (integer != null) {
                val value = if (modulus == null) integer else integer % modulus
                return ranges.any { value in it }
            }
            // `n` may have a fraction, which no integer or range of integers includes.
            val value = if (modulus == null) operands.n else operands.n % modulus
            return value % 1 == 0.0 && ranges.any { value >= it.first && value <= it.last }
        }
    }

    fun matches(operands: PluralOperands): Boolean =
        alternatives.any { relations -> relations.all { it.matches(operands) } }

    companion object {
        private const val RANGE = """[0-9]+(?:\.\.[0-9]+)?"""

        // operand, modulus, operator and the list of values: `i % 10 != 2..4,8`.
        private val relation = Regex("""([nivwftce])(?: % ([0-9]+))? (!?=) ($RANGE(?:,$RANGE)*)""")

        fun parse(text: String): PluralCondition =
            PluralCondition(text.split(" or ").map { group -> group.split(" and ").map(::parseRelation) })

        private fun parseRelation(text: String): Relation {
            val match = requireNotNull(relation.matchEntire(text.trim())) { "unsupported plural rule: $text" }
            val (operand, modulus, operator, list) = match.destructured
            val ranges =
                list.split(',').map { range ->
                    range.substringBefore("..").toLong()..range.substringAfter("..").toLong()
                }
            return Relation(operand.single(), modulus.toLongOrNull(), operator == "!=", ranges)
        }
    }
}
