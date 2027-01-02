// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

private const val LARGEST_EXACT_LONG = 9.007199254740992e15

/**
 * What JavaScript's `String(value)` gives, which is what i18next puts into a translation: `null` is empty, arrays are
 * joined with commas, objects are `[object Object]`.
 */
@InternalI18nextApi
public fun JsonElement.interpolationString(): String =
    when {
        this === JsonNull -> ""
        this is JsonObject -> "[object Object]"
        this is JsonArray -> joinToString(",") { it.interpolationString() }
        this is JsonPrimitive && !isString -> content.toDoubleOrNull()?.let(::javaScriptNumber) ?: content
        else -> (this as JsonPrimitive).content
    }

/** A number as JSON holds it: a whole one without a fraction. */
internal fun jsonNumber(value: Number): JsonPrimitive {
    val double = value.toDouble()
    val isWhole = double % 1 == 0.0 && abs(double) <= LARGEST_EXACT_LONG
    return if (isWhole) JsonPrimitive(double.toLong()) else JsonPrimitive(double)
}

/** The text of a JSON string, or null for anything else. */
internal val JsonElement?.stringOrNull: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** `& < > " '` as HTML entities. (i18next 27 no longer escapes `/`.) */
internal fun String.escapingHtml(): String {
    val result = StringBuilder(length)
    for (character in this) {
        when (character) {
            '&' -> result.append("&amp;")
            '<' -> result.append("&lt;")
            '>' -> result.append("&gt;")
            '"' -> result.append("&quot;")
            '\'' -> result.append("&#39;")
            else -> result.append(character)
        }
    }
    return result.toString()
}
