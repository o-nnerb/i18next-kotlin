// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonElement

/**
 * A message syntax of its own in place of i18next's `{{value}}` interpolation: i18next's `i18nFormat` plugins, such as
 * `i18next-icu`. The `i18next-icu` module has one for ICU MessageFormat.
 *
 * With [I18nextOptions.messageFormat] set:
 *
 * - Every text found (or the default value, or the key when there is neither) goes to [format] instead of being
 *   interpolated. `{{value}}`, `$t(…)` and `skipInterpolation` have no effect.
 * - Keys are looked up exactly as written: no plural (`key_one`) or context (`key_male`) suffixes. The message chooses
 *   the form itself.
 * - Objects and arrays are handed back as stored: `returnObjects`, `joinArrays` and `returnedObjectHandler` don't
 *   apply.
 * - Post-processors still run on the result.
 */
public fun interface MessageFormat {
    /**
     * The text to show for [message]. A message that can't be formatted should be returned as it is, or replaced by the
     * implementation's own fallback: this must not throw, and may be called from several threads at once.
     */
    public fun format(
        message: String,
        context: MessageContext,
    ): String
}

/**
 * What a [MessageFormat] is told about the message it is handed.
 *
 * @property key the key the message was found under (or the last one asked for).
 * @property namespace the namespace of the key.
 * @property language the language to format for: the call's `lng`, the active language, or the one the key was found
 * in.
 * @property values `interpolation.defaultVariables`, overridden by the call's variables, `count` and `context`.
 * @property options the call's options.
 */
public data class MessageContext(
    val key: String,
    val namespace: String? = null,
    val language: String? = null,
    val values: Map<String, JsonElement> = emptyMap(),
    val options: TranslationOptions = TranslationOptions(),
)
