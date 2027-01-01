// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.TranslationOptions
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `{{v, [specification]}}` of [value] in [language], with the spaces of the locale data made plain. */
internal fun format(
    specification: String,
    value: Any,
    language: String = "en-US",
    options: Map<String, JsonElement> = emptyMap(),
): String {
    val bundle = JsonObject(mapOf("k" to JsonPrimitive("{{- v, $specification}}")))
    val i18n =
        I18next {
            lng = language
            resources = mapOf(language to mapOf("translation" to bundle))
            formats = BuiltInFormats.all
        }
    val element =
        when (value) {
            is JsonElement -> value
            is Number -> JsonPrimitive(value)
            else -> JsonPrimitive(value.toString())
        }
    return i18n
        .t("k", TranslationOptions(variables = options + ("v" to element)))
        .replace('\u00A0', ' ')
        .replace('\u202F', ' ')
}
