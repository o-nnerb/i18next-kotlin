// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import io.github.onnerb.i18next.Format
import io.github.onnerb.i18next.FormatContext
import io.github.onnerb.i18next.MessageContext
import io.github.onnerb.i18next.MessageFormat
import io.github.onnerb.i18next.PluralCategory
import io.github.onnerb.i18next.PluralResolver
import io.github.onnerb.i18next.interpolationString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/**
 * Named styles for `{x, number, name}`, `{x, date, name}` and `{x, time, name}`, as `Intl` options. One named after a
 * built-in style (`integer`, `percent`, `currency`, `short`, `medium`, `long`, `full`) adds to its options.
 *
 * @property number the styles of `number` arguments.
 * @property date the styles of `date` arguments.
 * @property time the styles of `time` arguments.
 */
public data class IcuStyles(
    val number: Map<String, Map<String, JsonElement>> = emptyMap(),
    val date: Map<String, Map<String, JsonElement>> = emptyMap(),
    val time: Map<String, Map<String, JsonElement>> = emptyMap(),
)

/** The text to show for a message that could not be parsed or formatted. */
public fun interface IcuErrorHandler {
    /** The text to use in place of [message]. */
    public fun text(
        error: IcuMessageError,
        message: String,
        context: MessageContext,
    ): String
}

/**
 * ICU MessageFormat in place of i18next's interpolation, as the `i18next-icu` plugin does:
 *
 * ```kotlin
 * val i18n =
 *     I18next {
 *         lng = "en"
 *         messageFormat = IcuMessageFormat()
 *         resources = mapOf("en" to mapOf("translation" to ResourceJson.parse(
 *             """{"files": "{count, plural, =0 {No files} one {# file} other {# files}}"}""")))
 *     }
 * ```
 *
 * Arguments are `{name}`, `{name, number}`, `{name, date}`, `{name, time}`, `{name, plural, …}`,
 * `{name, selectordinal, …}` and `{name, select, …}`. They read the call's variables, `count` and `context`.
 *
 * Values are inserted as they are: `interpolation.escapeValue` doesn't apply, see [escapeVariables].
 *
 * Numbers and dates are formatted by the platform: `java.text` and `java.time` on the JVM and Android, Foundation on
 * Apple platforms. The `Intl` options they are given this way are the usual ones only:
 *
 * - numbers: the decimal, percent and currency styles, digits, grouping, sign display and rounding. Units, compact,
 *   scientific and engineering notation and currency names are not available.
 * - dates: every field on Apple platforms. On the JVM and Android, which can't compose a pattern from fields, the
 *   `short`, `medium`, `long` and `full` styles and the skeletons with the same fields, a single date field, and the
 *   time of day.
 *
 * What is not available makes the message fail, as a broken one does. To format more, or differently, pass other
 * formatters in [formats], such as `BuiltInFormats.all` of the `i18next-formatters` module.
 *
 * An instance can be shared between threads.
 *
 * @param styles named number, date and time styles.
 * @param escapeVariables HTML-escapes the strings in the variables, lists included, before formatting. Off, as in
 * `i18next-icu`, which only escapes a variable that is itself a string.
 * @param requiresOtherClause whether `plural` and `select` must have an `other` case.
 * @param formats formatters that replace the platform's, by name: `number` and `datetime`. Their options are `Intl`'s,
 * and the language is in the [FormatContext]. One that throws makes the message fail.
 * @param errorHandler what to show for a broken message or a missing variable. Without one, the message as written.
 */
public class IcuMessageFormat(
    private val styles: IcuStyles = IcuStyles(),
    private val escapeVariables: Boolean = false,
    private val requiresOtherClause: Boolean = true,
    private val formats: Map<String, Format> = emptyMap(),
    private val errorHandler: IcuErrorHandler? = null,
) : MessageFormat {
    private val cache = MessageCache()

    /** [message] formatted for the language and with the values of [context]. */
    override fun format(
        message: String,
        context: MessageContext,
    ): String =
        try {
            val nodes = cache.nodes(message, requiresOtherClause)
            val values =
                if (escapeVariables) context.values.mapValues { escapingHtml(it.value) } else context.values
            buildString { render(nodes, values, context.language, null, this) }
        } catch (error: IcuMessageError) {
            errorHandler?.text(error, message, context) ?: message
        }

    private fun render(
        nodes: List<MessageNode>,
        values: Map<String, JsonElement>,
        language: String?,
        pound: Double?,
        output: StringBuilder,
    ) {
        fun value(name: String): JsonElement = values[name] ?: throw IcuMessageError("no value for $name")

        for (node in nodes) {
            when (node) {
                is MessageNode.Literal -> {
                    output.append(node.text)
                }

                is MessageNode.Argument -> {
                    val given = value(node.name)
                    if (given != JsonNull && !given.isFalse) output.append(given.interpolationString())
                }

                is MessageNode.Formatted -> {
                    output.append(formatted(value(node.name), node.kind, node.style, language))
                }

                MessageNode.Pound -> {
                    output.append(call("number", JsonPrimitive(pound ?: Double.NaN), emptyMap(), language))
                }

                is MessageNode.Select -> {
                    val selected = value(node.name)
                    val key = if (selected == JsonNull) "null" else selected.interpolationString()
                    val arm =
                        node.cases[key] ?: node.cases["other"]
                            ?: throw IcuMessageError("${node.name}: no case for $key")
                    render(arm, values, language, null, output)
                }

                is MessageNode.Plural -> {
                    val given = value(node.name)
                    val number = javaScriptToNumber(given) - node.offset
                    val arm =
                        node.cases["=" + given.interpolationString()]
                            ?: node.cases[category(number, language, node.ordinal).key]
                            ?: node.cases["other"]
                            ?: throw IcuMessageError("${node.name}: no case for ${given.interpolationString()}")
                    render(arm, values, language, number, output)
                }
            }
        }
    }

    private fun category(
        number: Double,
        language: String?,
        ordinal: Boolean,
    ): PluralCategory {
        if (!number.isFinite()) return PluralCategory.OTHER
        // `Intl.PluralRules` looks at three decimals.
        val rounded = sign(number) * floor(abs(number) * 1000 + 0.5) / 1000
        return PluralResolver().category(rounded, language ?: "en", ordinal)
    }

    private fun formatted(
        value: JsonElement,
        kind: ArgumentKind,
        style: ArgumentStyle?,
        language: String?,
    ): String {
        if (kind == ArgumentKind.NUMBER) {
            var scale = 1.0
            val options =
                when (style) {
                    is ArgumentStyle.Named -> {
                        merged(style.name, styles.number, Styles.number)
                    }

                    is ArgumentStyle.Skeleton -> {
                        val skeleton = Styles.numberSkeleton(style.skeleton)
                        scale = skeleton.scale
                        skeleton.options
                    }

                    null -> {
                        emptyMap()
                    }
                }
            val number = if (scale == 1.0) value else JsonPrimitive(javaScriptToNumber(value) * scale)
            return call("number", number, options, language)
        }
        val custom = if (kind == ArgumentKind.DATE) styles.date else styles.time
        val builtIn = if (kind == ArgumentKind.DATE) Styles.date else Styles.time
        val options =
            when (style) {
                is ArgumentStyle.Named -> merged(style.name, custom, builtIn)
                is ArgumentStyle.Skeleton -> Styles.dateSkeleton(style.skeleton)
                null -> if (kind == ArgumentKind.TIME) merged("medium", custom, builtIn) else emptyMap()
            }
        return call("datetime", value, options, language)
    }

    // A custom style with the name of a built-in one adds to its options, as in `intl-messageformat`.
    private fun merged(
        name: String,
        custom: Map<String, Map<String, JsonElement>>,
        builtIn: Map<String, Map<String, JsonElement>>,
    ): Map<String, JsonElement> = builtIn[name].orEmpty() + custom[name].orEmpty()

    private fun call(
        name: String,
        value: JsonElement,
        options: Map<String, JsonElement>,
        language: String?,
    ): String {
        // `Intl` reads `null` as zero.
        val given = if (value == JsonNull) JsonPrimitive(0) else value
        val format = formats[name] ?: if (name == "number") PlatformNumberFormat else PlatformDateFormat
        return try {
            format.format(given, FormatContext(language, options)).interpolationString()
        } catch (error: Exception) {
            throw IcuMessageError("$name: ${error.message}")
        }
    }

    private val JsonElement.isFalse: Boolean
        get() = this is JsonPrimitive && !isString && content == "false"

    // A list prints its items, so they are escaped too. An object prints none of its content.
    private fun escapingHtml(value: JsonElement): JsonElement =
        when {
            value is JsonArray -> JsonArray(value.map(::escapingHtml))
            value is JsonPrimitive && value.isString -> JsonPrimitive(escaped(value.content))
            else -> value
        }

    private fun escaped(text: String): String =
        text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
