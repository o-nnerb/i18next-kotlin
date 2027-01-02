// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

/** Why an ICU message could not be parsed or formatted. */
public class IcuMessageError internal constructor(
    message: String,
) : Exception(message)

/** A piece of a parsed message. */
internal sealed interface MessageNode {
    data class Literal(
        val text: String,
    ) : MessageNode

    /** `{name}` */
    data class Argument(
        val name: String,
    ) : MessageNode

    /** `{name, number}`, `{name, date, long}`, `{name, time, ::Hm}` */
    data class Formatted(
        val name: String,
        val kind: ArgumentKind,
        val style: ArgumentStyle?,
    ) : MessageNode

    /** `{name, select, …}` */
    data class Select(
        val name: String,
        val cases: Map<String, List<MessageNode>>,
    ) : MessageNode

    /** `{name, plural, …}` and `{name, selectordinal, …}` */
    data class Plural(
        val name: String,
        val ordinal: Boolean,
        val offset: Double,
        val cases: Map<String, List<MessageNode>>,
    ) : MessageNode

    /** `#` inside a plural arm: the number, less the offset. */
    data object Pound : MessageNode
}

internal enum class ArgumentKind {
    NUMBER,
    DATE,
    TIME,
}

internal sealed interface ArgumentStyle {
    data class Named(
        val name: String,
    ) : ArgumentStyle

    data class Skeleton(
        val skeleton: String,
    ) : ArgumentStyle
}

// Deeper than any message written by hand; keeps a hostile one from overflowing the stack.
private const val MAXIMUM_DEPTH = 50

/** Unicode's `Pattern_Syntax`, a set that never changes (UAX #31). `_` is not part of it. */
private val patternSyntax =
    listOf(
        0x21..0x2F,
        0x3A..0x40,
        0x5B..0x5E,
        0x60..0x60,
        0x7B..0x7E,
        0xA1..0xA7,
        0xA9..0xA9,
        0xAB..0xAC,
        0xAE..0xAE,
        0xB0..0xB1,
        0xB6..0xB6,
        0xBB..0xBB,
        0xBF..0xBF,
        0xD7..0xD7,
        0xF7..0xF7,
        0x2010..0x2027,
        0x2030..0x203E,
        0x2041..0x2053,
        0x2055..0x205E,
        0x2190..0x245F,
        0x2500..0x2775,
        0x2794..0x2BFF,
        0x2E00..0x2E7F,
        0x3001..0x3003,
        0x3008..0x3020,
        0x3030..0x3030,
        0xFD3E..0xFD3F,
        0xFE45..0xFE46,
    )

/** Unicode's `Pattern_White_Space`. */
internal fun Char.isPatternWhitespace(): Boolean =
    code in 0x09..0x0D || code == 0x20 || code == 0x85 || code == 0x200E || code == 0x200F || code == 0x2028 ||
        code == 0x2029

/** ICU MessageFormat as `intl-messageformat` reads it (the parser behind `i18next-icu`), with tags left as text. */
internal class MessageParser private constructor(
    private val source: String,
    private val requiresOtherClause: Boolean,
) {
    private var position = 0

    private val current: Char?
        get() = source.getOrNull(position)

    /** Text and arguments up to the end, or up to the `}` closing the arm being read. */
    private fun message(
        depth: Int,
        inPlural: Boolean,
    ): List<MessageNode> {
        if (depth > MAXIMUM_DEPTH) throw IcuMessageError("message is nested too deeply")

        val nodes = mutableListOf<MessageNode>()
        val text = StringBuilder()

        fun flush() {
            if (text.isNotEmpty()) nodes.add(MessageNode.Literal(text.toString()))
            text.clear()
        }

        while (true) {
            val character = current ?: break
            if (character == '{') {
                flush()
                nodes.add(argument(depth))
            } else if (character == '}' && depth > 0) {
                break
            } else if (character == '#' && inPlural) {
                flush()
                nodes.add(MessageNode.Pound)
                position++
            } else if (character == '\'') {
                quoted(inPlural, text)
            } else {
                text.append(character)
                position++
            }
        }
        flush()
        return nodes
    }

    // `''` is an apostrophe; an apostrophe before `{`, `}`, `<`, `>` (or `#` in a plural) starts text taken literally,
    // up to the next lone apostrophe. Any other apostrophe is just itself.
    private fun quoted(
        inPlural: Boolean,
        text: StringBuilder,
    ) {
        val following = source.getOrNull(position + 1)
        if (following == '\'') {
            position += 2
            text.append('\'')
            return
        }
        val opens = following != null && (following in "{}<>" || (following == '#' && inPlural))
        position++
        if (!opens) {
            text.append('\'')
            return
        }
        while (true) {
            val character = current ?: break
            position++
            if (character != '\'') {
                text.append(character)
            } else if (current == '\'') {
                text.append('\'')
                position++
            } else {
                break
            }
        }
    }

    private fun argument(depth: Int): MessageNode {
        position++ // {
        skipSpace()
        if (current == null) throw IcuMessageError("expected a closing brace")
        if (current == '}') throw IcuMessageError("empty argument")
        val name = identifier()
        if (name.isEmpty()) throw IcuMessageError("malformed argument")
        skipSpace()

        if (consume('}')) return MessageNode.Argument(name)
        if (!consume(',')) throw IcuMessageError("expected , or } after $name")
        skipSpace()
        val type = identifier()
        skipSpace()

        return when (type) {
            "number", "date", "time" -> {
                var style: ArgumentStyle? = null
                if (consume(',')) {
                    skipSpace()
                    style = argumentStyle()
                }
                expect('}')
                MessageNode.Formatted(name, ArgumentKind.valueOf(type.uppercase()), style)
            }

            "select" -> {
                expect(',')
                skipSpace()
                val cases = cases(depth, plural = false, first = identifier())
                expect('}')
                MessageNode.Select(name, cases)
            }

            "plural", "selectordinal" -> {
                expect(',')
                skipSpace()
                var first = selector(plural = true)
                var offset = 0.0
                if (first == "offset") {
                    expect(':')
                    skipSpace()
                    offset = integer().toDoubleOrNull() ?: throw IcuMessageError("offset must be an integer")
                    skipSpace()
                    first = selector(plural = true)
                }
                val cases = cases(depth, plural = true, first = first)
                expect('}')
                MessageNode.Plural(name, type == "selectordinal", offset, cases)
            }

            else -> {
                throw IcuMessageError("unknown argument type ${type.ifEmpty { "(none)" }}")
            }
        }
    }

    // `one {…} other {…}`
    private fun cases(
        depth: Int,
        plural: Boolean,
        first: String,
    ): Map<String, List<MessageNode>> {
        val cases = LinkedHashMap<String, List<MessageNode>>()
        var key = first
        while (key.isNotEmpty()) {
            if (key in cases) throw IcuMessageError("$key appears twice")
            skipSpace()
            expect('{')
            cases[key] = message(depth + 1, inPlural = plural)
            expect('}')
            skipSpace()
            key = selector(plural)
        }
        if (cases.isEmpty()) throw IcuMessageError("expected a case")
        if (requiresOtherClause && "other" !in cases) throw IcuMessageError("missing the other case")
        return cases
    }

    // A keyword, or `=N` in a plural.
    private fun selector(plural: Boolean): String {
        if (!plural || current != '=') return identifier()
        position++
        val number = integer()
        return if (number.isEmpty()) "" else "=$number"
    }

    private fun integer(): String {
        val text = StringBuilder()
        if (current == '-' || current == '+') {
            if (current == '-') text.append('-')
            position++
        }
        while (true) {
            val character = current?.takeIf { it in '0'..'9' } ?: break
            text.append(character)
            position++
        }
        return text.toString()
    }

    // The rest of `{x, number, …`: everything up to the unmatched `}`, apostrophes hiding braces.
    private fun argumentStyle(): ArgumentStyle {
        val start = position
        var open = 0
        while (true) {
            val character = current ?: break
            if (character == '\'') {
                position++
                while (current != null && current != '\'') position++
                if (current == null) throw IcuMessageError("unclosed quote in a style")
            } else if (character == '{') {
                open++
            } else if (character == '}') {
                if (open == 0) break
                open--
            }
            position++
        }

        val text = source.substring(start, position).trimEnd { it.isPatternWhitespace() }
        if (text.isEmpty()) throw IcuMessageError("expected a style")
        if (!text.startsWith("::")) return ArgumentStyle.Named(text)
        val skeleton = text.drop(2).trimStart { it.isPatternWhitespace() }
        if (skeleton.isEmpty()) throw IcuMessageError("expected a skeleton")
        return ArgumentStyle.Skeleton(skeleton)
    }

    private fun identifier(): String {
        val start = position
        while (true) {
            val character = current ?: break
            if (character.isPatternWhitespace() || patternSyntax.any { character.code in it }) break
            position++
        }
        return source.substring(start, position)
    }

    private fun skipSpace() {
        while (current?.isPatternWhitespace() == true) position++
    }

    private fun consume(character: Char): Boolean {
        if (current != character) return false
        position++
        return true
    }

    private fun expect(character: Char) {
        if (!consume(character)) throw IcuMessageError("expected $character")
    }

    companion object {
        fun parse(
            message: String,
            requiresOtherClause: Boolean = true,
        ): List<MessageNode> = MessageParser(message, requiresOtherClause).message(depth = 0, inPlural = false)
    }
}
