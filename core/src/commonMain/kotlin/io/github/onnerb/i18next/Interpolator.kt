// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Applies the formatter `name` to `value`; null leaves the value as it is. */
internal fun interface Formatting {
    fun apply(
        name: String,
        value: JsonElement,
        arguments: Map<String, JsonElement>,
        variable: String,
    ): JsonElement?
}

/**
 * `{{variable}}` and `$t(key)` expansion, following i18next's `Interpolator`.
 *
 * Interpolation is a single pass: a substituted value is never read again. Nesting then runs over the result.
 */
internal class Interpolator(
    private val options: InterpolationOptions,
    private val keySeparator: String?,
    private val onMissing: ((text: String, placeholder: String, expression: String) -> String?)?,
) {
    private val prefix = options.prefix.ifEmpty { "{{" }
    private val suffix = options.suffix.ifEmpty { "}}" }
    private val formatSeparator = options.formatSeparator.ifEmpty { "," }
    private val nestingPrefix = options.nestingPrefix.ifEmpty { "\$t(" }
    private val nestingSuffix = options.nestingSuffix.ifEmpty { ")" }
    private val optionsSeparator = options.nestingOptionsSeparator.ifEmpty { "," }
    val maxReplaces: Int = if (options.maxReplaces > 0) options.maxReplaces else 1000
    private val unescapeSuffix = options.unescapeSuffix
    private val unescapePrefix = if (unescapeSuffix.isEmpty()) options.unescapePrefix.ifEmpty { "-" } else ""

    // Variables.

    fun interpolate(
        source: String,
        data: Map<String, JsonElement>,
        escape: Boolean,
        formatting: Formatting,
    ): String {
        if (!source.contains(prefix)) return source

        val output = StringBuilder()
        var position = 0
        var replacements = 0
        // Where the line being read ends. Kept, so that a long line is only walked once.
        var lineEnd = 0

        while (replacements < maxReplaces) {
            val open = source.indexOf(prefix, position)
            if (open < 0) break
            output.append(source, position, open)
            position = open
            val afterOpen = open + prefix.length
            // The expression needs at least one character, which may itself start the suffix.
            if (afterOpen >= source.length) break

            // The suffix has to start on the line the expression starts on.
            if (lineEnd < afterOpen) {
                lineEnd = afterOpen
                while (lineEnd < source.length && !isLineBreak(source[lineEnd])) lineEnd++
            }
            var close = afterOpen + 1
            while (close <= lineEnd && !source.startsWith(suffix, close)) close++
            if (close > lineEnd) {
                // No suffix for this prefix, nor for any other before the line ends: resume near the line break.
                // A delimiter may hold one itself, so step back by as much as the prefix is long.
                val next = maxOf(lineEnd + 1 - prefix.length, open + 1)
                output.append(source, open, next)
                position = next
                continue
            }

            val whole = source.substring(open, close + suffix.length)
            val snapshot = if (onMissing == null) "" else output.toString() + source.substring(open)
            position = close + suffix.length
            val replacement =
                replacement(source.substring(afterOpen, close), whole, snapshot, data, escape, formatting)
            if (replacement == null) {
                output.append(whole)
            } else {
                output.append(replacement)
                replacements++
            }
        }
        output.append(source, position, source.length)
        return output.toString()
    }

    private fun isLineBreak(character: Char): Boolean =
        character in '\n'..'\r' || character == '\u0085' || character == '\u2028' || character == '\u2029'

    /** Null leaves the `{{…}}` text as it is. */
    private fun replacement(
        expression: String,
        whole: String,
        text: String,
        data: Map<String, JsonElement>,
        escape: Boolean,
        formatting: Formatting,
    ): String? {
        var name = expression
        var unescaped = false
        if (unescapeSuffix.isNotEmpty()) {
            if (name.length > unescapeSuffix.length && name.endsWith(unescapeSuffix)) {
                name = name.dropLast(unescapeSuffix.length)
                unescaped = true
            }
        } else if (name.length > unescapePrefix.length && name.startsWith(unescapePrefix)) {
            name = name.drop(unescapePrefix.length)
            unescaped = true
        }
        val inner = name
        val value = value(name.trim(), data, formatting)

        val replaced: String
        var isRaw = false
        if (value != null) {
            replaced = value.interpolationString()
            if (value.stringOrNull == null) isRaw = options.useRawValueToEscape
        } else if (onMissing != null) {
            replaced = onMissing.invoke(text, whole, inner).orEmpty()
        } else if (options.skipOnVariables) {
            return null
        } else {
            replaced = ""
        }
        return if (escape && !unescaped && !isRaw) replaced.escapingHtml() else replaced
    }

    private fun value(
        name: String,
        data: Map<String, JsonElement>,
        formatting: Formatting,
    ): JsonElement? {
        if (!name.contains(formatSeparator)) return lookup(name, data)

        val segments = name.split(formatSeparator)
        val variable = segments[0].trim()
        var current = lookup(variable, data) ?: return null
        val chain = segments.drop(1).joinToString(formatSeparator)
        for (specification in formatSpecifications(chain)) {
            val (formatName, arguments) = parseFormat(specification)
            current = formatting.apply(formatName, current, arguments, variable) ?: current
        }
        return current
    }

    /** i18next's `deepFindWithDefaults`: the nested path first, then keys that contain the separator. */
    private fun lookup(
        key: String,
        data: Map<String, JsonElement>,
    ): JsonElement? {
        val call = JsonObject(data)
        val defaults = JsonObject(options.defaultVariables)
        val path = key.split('.')
        val found = call.valueAt(path) ?: defaults.valueAt(path)
        if (found != null && found != JsonNull) return found
        return deepFind(call, key, keySeparator) ?: deepFind(defaults, key, keySeparator)
    }

    // Nesting.

    /** Number of `$t(...)` expressions in [text]. */
    fun nestingCount(text: String): Int {
        var count = 0
        var match = nextNesting(text, 0)
        while (match != null) {
            count++
            match = nextNesting(text, match.end)
        }
        return count
    }

    /**
     * Expands `$t(key, {options})`. [translate] receives the key and the options inherited from the call that contains
     * the expression, overlaid with the ones written in it.
     */
    fun nest(
        source: String,
        call: TranslationOptions,
        escape: Boolean,
        formatting: Formatting,
        translate: (String, TranslationOptions) -> String,
    ): String {
        if (!source.contains(nestingPrefix)) return source

        val output = StringBuilder()
        var lastEnd = 0
        var match = nextNesting(source, 0)
        while (match != null) {
            var content = match.content
            var formatters = emptyList<String>()
            val keyEnd = formatterStart(content)
            if (keyEnd >= 0) {
                val written = content.substring(keyEnd).split(formatSeparator)
                formatters = written.map { it.trim() }.filter { it.isNotEmpty() }
                content = content.substring(0, keyEnd)
            }

            val (key, cloned) = keyAndOptions(content.trim(), call.copy(defaultValue = null), escape, formatting)
            var value = translate(key, cloned)
            if (formatters.isNotEmpty()) {
                val variable = key.trim()
                value =
                    formatters.fold(value.trim()) { current, specification ->
                        val (formatName, arguments) = parseFormat(specification)
                        formatting
                            .apply(formatName, JsonPrimitive(current), arguments, variable)
                            ?.interpolationString() ?: current
                    }
            }

            output.append(source, lastEnd, match.start).append(value)
            lastEnd = match.end
            match = nextNesting(source, match.end)
        }
        return output.append(source, lastEnd, source.length).toString()
    }

    /**
     * Splits `key, {"a": 1}` into the key and its options (written as JSON, single quotes tolerated). When they don't
     * parse, the whole text stays in the key, as in i18next.
     */
    private fun keyAndOptions(
        text: String,
        call: TranslationOptions,
        escape: Boolean,
        formatting: Formatting,
    ): Pair<String, TranslationOptions> {
        if (!text.contains(optionsSeparator)) return text to call

        val pieces = splitAtOptionsStart(text)
        val key = pieces[0]
        var written = "{" + (pieces.getOrNull(1) ?: "undefined")
        written = interpolate(written, call.data(), escape, formatting)

        val singles = written.count { it == '\'' }
        val doubles = written.count { it == '"' }
        if ((singles % 2 == 0 && doubles == 0) || doubles % 2 != 0) written = written.replace('\'', '"')

        val parsed = parseOptions(written) ?: return (key + optionsSeparator + written) to call
        var cloned = call.overriddenBy(parsed)
        if (cloned.defaultValue?.contains(prefix) == true) cloned = cloned.copy(defaultValue = null)
        return key to cloned
    }

    private fun parseOptions(text: String): JsonObject? =
        try {
            ResourceJson.parse(text) as? JsonObject
        } catch (_: InvalidResourceJsonException) {
            null
        } catch (_: SerializationException) {
            null
        }

    /** Splits at every separator followed by optional spaces and `{`: i18next's `key.split(/,[ ]*{/)`. */
    private fun splitAtOptionsStart(text: String): List<String> {
        val pieces = mutableListOf<String>()
        val current = StringBuilder()
        var position = 0
        var found = text.indexOf(optionsSeparator)
        while (found >= 0) {
            var after = found + optionsSeparator.length
            while (after < text.length && text[after] == ' ') after++
            if (after < text.length && text[after] == '{') {
                current.append(text, position, found)
                pieces.add(current.toString())
                current.clear()
                position = after + 1
            } else {
                current.append(text, position, found + optionsSeparator.length)
                position = found + optionsSeparator.length
            }
            found = text.indexOf(optionsSeparator, position)
        }
        pieces.add(current.append(text, position, text.length).toString())
        return pieces
    }

    /** Where formatters start: after the closing `}` of an options object, else at the first format separator. */
    private fun formatterStart(content: String): Int {
        val open = content.indexOf('{')
        val close = content.lastIndexOf('}')
        return if (open in 0 until close) close + 1 else content.indexOf(formatSeparator)
    }

    private class Nesting(
        val start: Int,
        val end: Int,
        val content: String,
    )

    /** The next `$t(…)`: any text, quoted strings and one level of parentheses, up to the first suffix. */
    private fun nextNesting(
        text: String,
        from: Int,
    ): Nesting? {
        // A prefix after the last suffix can't close: looking from each would take quadratic time.
        val lastSuffix = text.lastIndexOf(nestingSuffix)
        var start = text.indexOf(nestingPrefix, from)
        while (start >= 0 && start < lastSuffix) {
            matchNesting(text, start)?.let { return it }
            start = text.indexOf(nestingPrefix, start + 1)
        }
        return null
    }

    private fun matchNesting(
        text: String,
        start: Int,
    ): Nesting? {
        val contentStart = start + nestingPrefix.length
        var index = contentStart
        while (index < text.length) {
            if (text.startsWith(nestingSuffix, index)) {
                return Nesting(start, index + nestingSuffix.length, text.substring(contentStart, index))
            }
            index =
                when (text[index]) {
                    '"', '\'' -> afterQuote(text, index)
                    '(' -> afterParentheses(text, index)
                    else -> index + 1
                }
            if (index < 0) return null
        }
        return null
    }

    /** The index after the quote that closes the one at [open], or -1. */
    private fun afterQuote(
        text: String,
        open: Int,
    ): Int {
        val close = text.indexOf(text[open], open + 1)
        return if (close < 0) -1 else close + 1
    }

    /** `( … )` holding no other parentheses, with quoted strings allowed inside; -1 when it isn't one. */
    private fun afterParentheses(
        text: String,
        open: Int,
    ): Int {
        var index = open + 1
        while (index < text.length) {
            when (text[index]) {
                ')' -> return index + 1
                '(' -> return -1
                '"', '\'' -> index = afterQuote(text, index)
                else -> index++
            }
            if (index < 0) return -1
        }
        return -1
    }

    // Formats.

    /** Splits a chain of formats, keeping one whose parentheses contain the separator in one piece. */
    private fun formatSpecifications(text: String): List<String> {
        val raw = text.split(formatSeparator)
        val specifications = mutableListOf<String>()
        var index = 0
        while (index < raw.size) {
            val current = StringBuilder(raw[index])
            var isOpen = '(' in raw[index] && ')' !in raw[index]
            // Only the new piece is looked at, so that a long chain doesn't take quadratic time.
            while (isOpen && index + 1 < raw.size) {
                val next = raw[++index]
                current.append(formatSeparator).append(next)
                isOpen = ')' !in next
            }
            current
                .toString()
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let(specifications::add)
            index++
        }
        return specifications
    }

    /**
     * `number(minimumFractionDigits: 2; maximumFractionDigits: 3)`. Names are case-insensitive. `currency(EUR)` and
     * `relativetime(hour)` are shorthands for `currency: EUR` and `range: hour`.
     */
    private fun parseFormat(specification: String): Pair<String, Map<String, JsonElement>> {
        val open = specification.indexOf('(')
        if (open < 0) return specification.trim().lowercase() to emptyMap()
        val name = specification.substring(0, open).trim().lowercase()
        val text = specification.substring(open + 1).dropLast(1) // the closing parenthesis

        if (':' !in text && name == "currency") return name to mapOf("currency" to JsonPrimitive(text.trim()))
        if (':' !in text && name == "relativetime") return name to mapOf("range" to JsonPrimitive(text.trim()))

        val arguments = LinkedHashMap<String, JsonElement>()
        for (pair in text.split(';')) {
            val colon = pair.indexOf(':')
            if (colon < 0) continue
            val key = pair.substring(0, colon).trim()
            val raw = pair.substring(colon + 1).trim().trim('\'')
            if (raw == "true" || raw == "false") {
                arguments[key] = JsonPrimitive(raw == "true")
            } else if (raw.toDoubleOrNull() != null) {
                // `parseInt`: "1.5" is 1.
                arguments[key] = JsonPrimitive(leadingInteger.find(raw)?.value?.toLongOrNull() ?: 0)
            } else if (key !in arguments) {
                arguments[key] = JsonPrimitive(raw)
            }
        }
        return name to arguments
    }

    private companion object {
        val leadingInteger = Regex("^[+-]?[0-9]+")
    }
}

/** Applies the options object of a nested `$t(key, {...})` call. */
private fun TranslationOptions.overriddenBy(overrides: JsonObject): TranslationOptions {
    var result = this
    val variables = LinkedHashMap(this.variables)
    for ((key, value) in overrides) {
        val text = value.stringOrNull
        val flag = (value as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()
        val number = (value as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()
        val updated =
            when (key) {
                "lng" -> text?.let { result.copy(lng = it) }
                "count" -> number?.let { result.copy(count = it) }
                "context" -> result.copy(context = value.interpolationString())
                "ns" -> namespaces(value)?.let { result.copy(ns = it) }
                "defaultValue" -> text?.let { result.copy(defaultValue = it) }
                "ordinal" -> flag?.let { result.copy(ordinal = it) }
                "returnObjects" -> flag?.let { result.copy(returnObjects = it) }
                "joinArrays" -> text?.let { result.copy(joinArrays = it) }
                "keySeparator" -> separator(text, flag)?.let { result.copy(keySeparator = it) }
                "nsSeparator" -> separator(text, flag)?.let { result.copy(nsSeparator = it) }
                else -> null
            }
        if (updated != null) {
            result = updated
        } else {
            // As in i18next, a count that is text is shown but picks no plural.
            if (key == "count" && text != null) result = result.copy(count = null)
            variables[key] = value
        }
    }
    return result.copy(variables = variables)
}

private fun namespaces(value: JsonElement): List<String>? =
    value.stringOrNull?.let(::listOf) ?: (value as? JsonArray)?.map { it.interpolationString() }

private fun separator(
    text: String?,
    flag: Boolean?,
): SeparatorSetting? =
    when {
        text != null -> SeparatorSetting.Custom(text)
        flag == false -> SeparatorSetting.Disabled
        else -> null
    }
