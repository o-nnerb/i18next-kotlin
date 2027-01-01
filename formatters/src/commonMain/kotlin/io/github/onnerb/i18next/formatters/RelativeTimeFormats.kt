// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.FormatContext
import io.github.onnerb.i18next.PluralResolver
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

private val relativeUnits = setOf("second", "minute", "hour", "day", "week", "month", "quarter", "year")

private val plurals = PluralResolver()

internal fun formatRelativeTime(
    value: JsonElement,
    context: FormatContext,
): JsonElement {
    val amount = value.asNumber()?.takeIf { it.isFinite() } ?: fail("not a number")
    val options = FormatOptions(context.options)
    val unit = (options.string("range") ?: "day").removeSuffix("s")
    if (unit !in relativeUnits) fail("invalid unit $unit")
    val named = options.choice("numeric", "always", "auto") == "auto"
    val width = listOf("long", "short", "narrow").indexOf(options.choice("style", "long", "short", "narrow") ?: "long")

    // One row for each phrase: `unit|key|long|short|narrow`, where an empty short is the long one, and so on.
    val rows = localeRows(context.language, ::relativeTimeTable)

    fun phrase(key: String): String? {
        val fields = rows["$unit|$key"] ?: return null
        return (2 + width downTo 2).firstNotNullOfOrNull { fields.getOrNull(it)?.ifEmpty { null } }
    }

    if (named && amount % 1.0 == 0.0 && abs(amount) <= 2) {
        phrase("n:${amount.toInt()}")?.let { return JsonPrimitive(it) }
    }
    val direction = if (amount < 0 || (amount == 0.0 && amount.toRawBits() < 0)) "p" else "f"
    val magnitude = abs(amount)
    val category = plurals.category(magnitude, context.language.orEmpty()).key
    val pattern =
        phrase("$direction:$category") ?: phrase("$direction:other")
            ?: fail("no relative time data for ${context.language}")
    // Numbers are shown as `Intl.NumberFormat` shows them, to three decimals at most.
    val number = platformNumber(magnitude, context.language, NumberRequest())
    return JsonPrimitive(pattern.replace("{0}", number))
}
