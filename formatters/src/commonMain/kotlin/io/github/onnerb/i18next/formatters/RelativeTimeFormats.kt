// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.FormatContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

private val relativeUnits = setOf("second", "minute", "hour", "day", "week", "month", "quarter", "year")

/** [unit] is one of `Intl.RelativeTimeFormat`'s, [width] `long`, `short` or `narrow`. */
internal expect fun platformRelativeTime(
    amount: Double,
    unit: String,
    named: Boolean,
    width: String,
    language: String?,
): String

internal fun formatRelativeTime(
    value: JsonElement,
    context: FormatContext,
): JsonElement {
    val amount = value.asNumber()?.takeIf { it.isFinite() } ?: fail("not a number")
    val options = FormatOptions(context.options)
    val unit = (options.string("range") ?: "day").removeSuffix("s")
    if (unit !in relativeUnits) fail("invalid unit $unit")
    val named = options.choice("numeric", "always", "auto") == "auto"
    val width = options.choice("style", "long", "short", "narrow") ?: "long"
    return JsonPrimitive(platformRelativeTime(amount, unit, named, width, context.language))
}
