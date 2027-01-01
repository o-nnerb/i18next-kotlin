// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonElement

/**
 * How `{{variable}}` and `$t(key)` are written and replaced.
 *
 * @property escapeValue HTML-escapes the values. A call can override it.
 * @property unescapePrefix `{{- name}}` inserts `name` without escaping.
 * @property unescapeSuffix `{{name-}}`, an alternative to [unescapePrefix]; when set, the prefix is ignored.
 * @property maxReplaces the most placeholders replaced in one text, and the most `$t(...)` one call expands.
 * @property skipOnVariables a variable that isn't given leaves `{{name}}` in place. When false it becomes empty.
 * @property defaultVariables variables every translation has; those of the call win.
 * @property useRawValueToEscape escapes only values that are texts.
 * @property prefix what opens a variable.
 * @property suffix what closes a variable.
 * @property formatSeparator separates a variable from its formatters.
 * @property nestingPrefix what opens a reference to another key.
 * @property nestingSuffix what closes a reference to another key.
 * @property nestingOptionsSeparator separates a referenced key from its options.
 */
public class InterpolationOptions {
    public var escapeValue: Boolean = true
    public var prefix: String = "{{"
    public var suffix: String = "}}"
    public var unescapePrefix: String = "-"
    public var unescapeSuffix: String = ""
    public var formatSeparator: String = ","
    public var nestingPrefix: String = "\$t("
    public var nestingSuffix: String = ")"
    public var nestingOptionsSeparator: String = ","
    public var maxReplaces: Int = 1000
    public var skipOnVariables: Boolean = true
    public var defaultVariables: Map<String, JsonElement> = emptyMap()
    public var useRawValueToEscape: Boolean = false

    internal fun copy(): InterpolationOptions {
        val copy = InterpolationOptions()
        copy.escapeValue = escapeValue
        copy.prefix = prefix
        copy.suffix = suffix
        copy.unescapePrefix = unescapePrefix
        copy.unescapeSuffix = unescapeSuffix
        copy.formatSeparator = formatSeparator
        copy.nestingPrefix = nestingPrefix
        copy.nestingSuffix = nestingSuffix
        copy.nestingOptionsSeparator = nestingOptionsSeparator
        copy.maxReplaces = maxReplaces
        copy.skipOnVariables = skipOnVariables
        copy.defaultVariables = defaultVariables
        copy.useRawValueToEscape = useRawValueToEscape
        return copy
    }
}

/**
 * A `{{variable}}` that `t` wasn't given a value for.
 *
 * @property text the text being interpolated (earlier placeholders may already be replaced).
 * @property placeholder the whole placeholder, such as `{{name}}`.
 * @property expression what is inside it, such as `name` or `name, number`.
 * @property options the options of the call.
 */
public data class MissingInterpolation(
    val text: String,
    val placeholder: String,
    val expression: String,
    val options: TranslationOptions,
)

/** Gives the text of a variable that wasn't provided; null means an empty text. It is escaped like any value. */
public fun interface MissingInterpolationHandler {
    /** The text to use for the [missing] variable. */
    public fun text(missing: MissingInterpolation): String?
}

/**
 * What a formatter is told.
 *
 * @property language the variable's `formatParams` locale, the call's `lng`, or the active language.
 * @property options the arguments written in the text, the call's variables and the `formatParams` entry for the
 * variable, the last one winning.
 * @property variable the name of the variable being formatted.
 */
public data class FormatContext(
    val language: String?,
    val options: Map<String, JsonElement> = emptyMap(),
    val variable: String = "value",
)

/** A `{{value, name(arg: x)}}` formatter. Throwing leaves the value as it was. */
public fun interface Format {
    /** The formatted form of [value]. */
    public fun format(
        value: JsonElement,
        context: FormatContext,
    ): JsonElement
}
