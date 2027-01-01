// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val LARGEST_SAFE_INTEGER = 9_007_199_254_740_991L

/**
 * The options that a call writes inline, as i18next's `t(key, { count, name })`: the names it gives a meaning to set
 * that option when the value has its type, and everything else is a variable.
 */
internal fun inlineOptions(values: Array<out Pair<String, Any?>>): TranslationOptions {
    var options = TranslationOptions()
    val variables = LinkedHashMap<String, JsonElement>()
    for ((name, value) in values) {
        when {
            // Only a number picks a plural; a text is just a variable.
            name == "count" && value is Number -> {
                options = options.copy(count = value)
            }

            name == "ordinal" && value is Boolean -> {
                options = options.copy(ordinal = value)
            }

            name == "context" && value != null -> {
                options = options.copy(context = value.asJson().interpolationString())
            }

            name == "defaultValue" && value is String -> {
                options = options.copy(defaultValue = value)
            }

            name == "lng" && value is String -> {
                options = options.copy(lng = value)
            }

            name == "ns" && value is String -> {
                options = options.copy(ns = listOf(value))
            }

            else -> {
                variables[name] = value.asJson()
            }
        }
    }
    return options.copy(variables = variables)
}

private fun longAsJson(value: Long): JsonPrimitive =
    if (value in -LARGEST_SAFE_INTEGER..LARGEST_SAFE_INTEGER) JsonPrimitive(value) else JsonPrimitive("$value")

/** Maps become objects, lists and arrays become arrays, and anything unknown is its `toString()`. */
private fun Any?.asJson(): JsonElement =
    when (this) {
        null -> JsonNull
        is JsonElement -> this
        is String -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is Byte, is Short, is Int -> JsonPrimitive(this as Number)
        // Numbers are written as JavaScript does, which would round a long identifier: as text, it keeps its digits.
        is Long -> longAsJson(this)
        is Number -> jsonNumber(this)
        is Map<*, *> -> JsonObject(entries.associate { it.key.toString() to it.value.asJson() })
        is Iterable<*> -> JsonArray(map { it.asJson() })
        is Array<*> -> JsonArray(map { it.asJson() })
        else -> JsonPrimitive(toString())
    }
