// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Why a formatter declined a value or option. i18next keeps the value. */
internal class FormatFailure(
    message: String,
) : Exception(message)

internal fun fail(message: String): Nothing = throw FormatFailure(message)

/** Typed reads of the options a formatter was given, with the leniency of `Intl` (numeric text is a number). */
internal class FormatOptions(
    private val values: Map<String, JsonElement>,
) {
    fun string(name: String): String? = (values[name] as? JsonPrimitive)?.takeIf { it != JsonNull }?.content

    fun int(name: String): Int? {
        if (name !in values) return null
        val number = string(name)?.toDoubleOrNull()
        if (number == null || number % 1.0 != 0.0 || number !in -1e9..1e9) fail("$name must be an integer")
        return number.toInt()
    }

    fun bool(name: String): Boolean? = string(name)?.toBooleanStrictOrNull()

    /** One of [allowed], or null when the option is absent. Anything else is a `RangeError` in `Intl`. */
    fun choice(
        name: String,
        vararg allowed: String,
    ): String? {
        val text = string(name) ?: return null
        if (text !in allowed) fail("$name: $text is not one of ${allowed.toList()}")
        return text
    }
}

/** A number, or text that reads as one, as `Intl.NumberFormat` accepts (blank text is zero). */
internal fun JsonElement.asNumber(): Double? {
    val primitive = this as? JsonPrimitive ?: return null
    if (primitive == JsonNull) return null
    val text = primitive.content
    if (!primitive.isString) {
        if (text == "true") return 1.0
        if (text == "false") return 0.0
    }
    val trimmed = text.trim()
    return if (trimmed.isEmpty()) 0.0 else trimmed.toDoubleOrNull()
}
