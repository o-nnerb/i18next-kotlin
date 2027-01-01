// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A separator of a call that replaces the instance's: i18next's `keySeparator` and `nsSeparator`. */
public sealed class SeparatorSetting {
    /** `false`: keys aren't split. */
    public data object Disabled : SeparatorSetting()

    /** Splits keys on [value]. */
    public data class Custom(
        /** The separator. */
        val value: String,
    ) : SeparatorSetting()

    internal val text: String?
        get() = (this as? Custom)?.value
}

/**
 * Options of one `t` call. What is left null follows the instance.
 *
 * @property lng overrides the active language.
 * @property lngs languages to try, in order, instead of the resolved hierarchy (no fallbacks are added).
 * @property fallbackLng overrides the instance's; [FallbackLanguages.None] is `fallbackLng: false`.
 * @property ns namespaces to search.
 * @property count drives plural resolution and is `{{count}}` in the text.
 * @property defaultValue returned (and interpolated) when the key can't be resolved.
 * @property defaultValues default values per plural category (`defaultValue_one`…).
 * @property ordinalDefaultValues default values per ordinal category (`defaultValue_ordinal_one`…).
 * @property returnObjects lets an object or array be returned, with every text in it translated.
 * @property joinArrays joins an array resource into one text with this separator.
 * @property postProcess post-processors of this call, replacing the instance's. An empty list applies none.
 * @property keyPrefix prefixes the key in a function from [I18next.getFixedT], replacing the one it was created with;
 * `""` switches it off. `I18next.t` itself ignores it, as in i18next.
 * @property missingKeyNoValueFallbackToKey true turns the instance's setting on for this call.
 * @property ordinal uses the ordinal plural categories for [count].
 * @property context selects the variant of the key for a context.
 * @property variables the values of the variables in the text.
 * @property escapeValue overrides whether the values are HTML-escaped.
 * @property skipInterpolation returns the text without replacing variables or nested keys.
 * @property keySeparator replaces the key separator of the instance.
 * @property nsSeparator replaces the namespace separator of the instance.
 * @property ignoreJSONStructure overrides whether a key may be found as a flat entry of the resource.
 * @property missingInterpolationHandler replaces the handler of the instance for missing variables.
 */
public data class TranslationOptions(
    val lng: String? = null,
    val lngs: List<String>? = null,
    val fallbackLng: FallbackLanguages? = null,
    val ns: List<String>? = null,
    val count: Number? = null,
    val ordinal: Boolean = false,
    val context: String? = null,
    val defaultValue: String? = null,
    val defaultValues: Map<PluralCategory, String> = emptyMap(),
    val ordinalDefaultValues: Map<PluralCategory, String> = emptyMap(),
    val variables: Map<String, JsonElement> = emptyMap(),
    val escapeValue: Boolean? = null,
    val skipInterpolation: Boolean = false,
    val keySeparator: SeparatorSetting? = null,
    val nsSeparator: SeparatorSetting? = null,
    val ignoreJSONStructure: Boolean? = null,
    val returnObjects: Boolean? = null,
    val joinArrays: String? = null,
    val postProcess: List<String>? = null,
    val keyPrefix: String? = null,
    val missingInterpolationHandler: MissingInterpolationHandler? = null,
    val missingKeyNoValueFallbackToKey: Boolean? = null,
) {
    internal val hasDefaultValue: Boolean
        get() = defaultValue != null || defaultValues.isNotEmpty() || ordinalDefaultValues.isNotEmpty()

    /** The variables a text sees: the call's, plus what i18next takes from the options themselves. */
    internal fun data(includingContext: Boolean = true): Map<String, JsonElement> {
        val data = LinkedHashMap(variables)
        count?.let { data["count"] = jsonNumber(it) }
        if (includingContext) context?.let { data["context"] = kotlinx.serialization.json.JsonPrimitive(it) }
        return data
    }
}

/**
 * What [I18next.details] reports about a lookup (i18next's `returnDetails`).
 *
 * @property result the translation.
 * @property usedKey the key that resolved, without its namespace.
 * @property exactUsedKey the resource key that was read, with its context and plural suffixes.
 * @property usedLng the language the text was found in.
 * @property usedNS the namespace the text was found in.
 */
public data class TranslationDetails(
    val result: JsonElement,
    val usedKey: String,
    val exactUsedKey: String,
    val usedLng: String?,
    val usedNS: String?,
    /** The variables the translation could use: the default ones, the call's and `count`. */
    val usedParams: JsonObject,
)
