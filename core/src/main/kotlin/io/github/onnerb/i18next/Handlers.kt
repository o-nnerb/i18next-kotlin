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
    public fun process(
        value: String,
        context: PostProcessContext,
    ): String?
}

/** Gets the key that matched, the object or array and the call's options, with `ns` set to what was searched. */
public fun interface ReturnedObjectHandler {
    public fun handle(
        key: String,
        value: JsonElement,
        options: TranslationOptions,
    ): JsonElement
}
