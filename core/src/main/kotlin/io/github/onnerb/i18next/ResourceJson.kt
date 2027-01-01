// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A text that isn't a JSON document a translation resource can be read from. */
public class InvalidResourceJsonException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

/** Reads translation resources from JSON text. */
public object ResourceJson {
    /** The deepest nesting of objects and arrays that is accepted. */
    public const val MAXIMUM_DEPTH: Int = 64

    private val number = Regex("""-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?""")

    /**
     * Parses [text], which may come from the network. Throws [InvalidResourceJsonException] when it isn't JSON or
     * nests deeper than [MAXIMUM_DEPTH].
     */
    public fun parse(text: String): JsonElement {
        // Checked first: parsing a document nested too deeply could overflow the stack.
        checkDepth(text)
        val element =
            try {
                Json.parseToJsonElement(text)
            } catch (error: SerializationException) {
                throw InvalidResourceJsonException("Invalid JSON", error)
            }
        checkLiterals(element)
        return element
    }

    private fun checkDepth(text: String) {
        var depth = 0
        var inString = false
        var index = 0
        while (index < text.length) {
            val character = text[index]
            if (inString) {
                // The character after a backslash is skipped: it can't end the string.
                when (character) {
                    '\\' -> index++
                    '"' -> inString = false
                }
            } else if (character == '"') {
                inString = true
            } else if (character == '{' || character == '[') {
                depth++
                if (depth > MAXIMUM_DEPTH) {
                    throw InvalidResourceJsonException("JSON nested deeper than $MAXIMUM_DEPTH levels")
                }
            } else if (character == '}' || character == ']') {
                depth--
            }
            index++
        }
    }

    // The parser takes any unquoted word as a value.
    private fun checkLiterals(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                element.values.forEach(::checkLiterals)
            }

            is JsonArray -> {
                element.forEach(::checkLiterals)
            }

            JsonNull -> {
                return
            }

            is JsonPrimitive -> {
                val content = element.content
                if (!element.isString && content != "true" && content != "false" && !number.matches(content)) {
                    throw InvalidResourceJsonException("Invalid JSON value")
                }
            }
        }
    }
}
