// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.FormatContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** [type] is `conjunction`, `disjunction` or `unit`, and [width] `long`, `short` or `narrow`. */
internal expect fun platformList(
    items: List<String>,
    type: String,
    width: String,
    language: String?,
): String

internal fun formatList(
    value: JsonElement,
    context: FormatContext,
): JsonElement {
    // `Intl.ListFormat` takes strings only (a string is a list of its characters).
    val items =
        when {
            value is JsonArray -> {
                value.map { (it as? JsonPrimitive)?.takeIf { item -> item.isString }?.content ?: fail("not a string") }
            }

            value is JsonPrimitive && value != JsonNull && value.isString -> {
                characters(value.content)
            }

            else -> {
                fail("not a list")
            }
        }
    val options = FormatOptions(context.options)
    val type = options.choice("type", "conjunction", "disjunction", "unit") ?: "conjunction"
    val width = options.choice("style", "long", "short", "narrow") ?: "long"
    return JsonPrimitive(platformList(items, type, width, context.language))
}

/** The code points of [text], each as a text. */
private fun characters(text: String): List<String> {
    val result = mutableListOf<String>()
    var index = 0
    while (index < text.length) {
        val pair = text[index].isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()
        val end = index + if (pair) 2 else 1
        result.add(text.substring(index, end))
        index = end
    }
    return result
}
