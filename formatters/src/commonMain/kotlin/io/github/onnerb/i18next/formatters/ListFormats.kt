// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.FormatContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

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
    // One row for each type and width: `c|l|start|middle|end|pair`.
    val patterns =
        localeRows(context.language, ::listTable)["${type.first()}|${width.first()}"]
            ?: fail("no list data for ${context.language}")
    val language = lookupTags(context.language.orEmpty()).last()
    return JsonPrimitive(
        joined(items, start = patterns[2], middle = patterns[3], end = patterns[4], pair = patterns[5], language),
    )
}

private fun joined(
    items: List<String>,
    start: String,
    middle: String,
    end: String,
    pair: String,
    language: String,
): String {
    fun join(
        pattern: String,
        first: String,
        second: String,
    ): String = substituted(contextual(pattern, second, language), first, second)

    return when (items.size) {
        0 -> {
            ""
        }

        1 -> {
            items[0]
        }

        2 -> {
            join(pair, items[0], items[1])
        }

        else -> {
            var text = join(end, items[items.size - 2], items[items.size - 1])
            for (index in items.size - 3 downTo 0) {
                text = join(if (index == 0) start else middle, items[index], text)
            }
            text
        }
    }
}

/** `{0}` and `{1}` replaced at once: only the pattern is searched, so a `{1}` inside an item stays text. */
private fun substituted(
    pattern: String,
    first: String,
    second: String,
): String = pattern.split("{0}").joinToString(first) { part -> part.split("{1}").joinToString(second) }

/** The changes ICU makes to a pattern for what follows it: Spanish "e" and "u", and the Hebrew hyphen. */
private fun contextual(
    pattern: String,
    next: String,
    language: String,
): String =
    when (language) {
        "es" -> {
            if (soundsAsI(next)) {
                pattern.replace(" y {1}", " e {1}")
            } else if (soundsAsO(next)) {
                pattern.replace(" o {1}", " u {1}")
            } else {
                pattern
            }
        }

        "he" -> {
            if (next.isNotEmpty() && next[0] !in '\u0590'..'\u05FF') {
                pattern.replace("\u05D5{1}", "\u05D5-{1}")
            } else {
                pattern
            }
        }

        else -> {
            pattern
        }
    }

private fun soundsAsI(word: String): Boolean {
    val text = word.take(3).lowercase()
    return text.startsWith("i") || (text.startsWith("hi") && text.getOrNull(2) !in setOf('a', 'e'))
}

private fun soundsAsO(word: String): Boolean {
    val text = word.lowercase()
    return text.startsWith("o") || text.startsWith("8") || text.startsWith("ho") ||
        text == "11" || text.startsWith("11 ")
}

/** The code points of [text], each as a text. */
private fun characters(text: String): List<String> {
    val result = mutableListOf<String>()
    var index = 0
    while (index < text.length) {
        val surrogates = text[index].isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()
        val end = index + if (surrogates) 2 else 1
        result.add(text.substring(index, end))
        index = end
    }
    return result
}
