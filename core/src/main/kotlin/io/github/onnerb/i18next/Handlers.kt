// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonElement

/**
 * What a post-processor is told about the translation it is handed.
 *
 * @property keys the keys `t` was called with.
 * @property language the call's `lng`, the active language, or the one the key was found in.
 * @property translator the instance doing the translating.
 * @property options the options of the call.
 * @property usedKey the key that resolved, without its namespace.
 * @property usedLng the language the text was found in.
 * @property usedNS the namespace the text was found in.
 */
public data class PostProcessContext(
    val keys: List<String>,
    val language: String?,
    val options: TranslationOptions,
    val usedKey: String,
    val usedLng: String?,
    val usedNS: String?,
    val translator: I18next,
)

/** Transforms a finished translation. Returning null keeps the text as it was. */
public fun interface PostProcessor {
    /** The new text for [value], or null to keep it. */
    public fun process(
        value: String,
        context: PostProcessContext,
    ): String?
}

/** Gets the key that matched, the object or array and the call's options, with `ns` set to what was searched. */
public fun interface ReturnedObjectHandler {
    /** The text to return in place of the object or array [value] found at [key]. */
    public fun handle(
        key: String,
        value: JsonElement,
        options: TranslationOptions,
    ): JsonElement
}
