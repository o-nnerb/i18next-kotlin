// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/** Settings of an [I18next] instance, as i18next's `init` options. */
public class I18nextOptions {
    /** The active language. */
    public var lng: String? = null

    /** The languages tried when a translation is missing. */
    public var fallbackLng: FallbackLanguages = FallbackLanguages.None

    /** Which variants of the active language are resolved and loaded. */
    public var load: LoadStrategy = LoadStrategy.ALL

    /** `pt-br` stays `pt-br` instead of `pt-BR`. */
    public var lowerCaseLng: Boolean = false

    /** Lower-cases codes that aren't well-formed tags too. Null leaves them alone. */
    public var cleanCode: Boolean? = null

    /** Only these languages are resolved (`cimode` is always allowed). */
    public var supportedLngs: List<String>? = null

    /** With [supportedLngs], accept `de-AT` when `de` is supported. */
    public var nonExplicitSupportedLngs: Boolean = false

    /** The namespaces searched when a call names none. */
    public var defaultNS: List<String> = listOf("translation")

    /** The namespaces of the instance. */
    public var ns: List<String>? = null

    /** The namespaces searched when a key is missing in the others. */
    public var fallbackNS: List<String> = emptyList()

    /** The translations, by language and namespace. */
    public var resources: Resources = emptyMap()

    /** Null switches the separator off (`keySeparator: false`). */
    public var keySeparator: String? = "."
        set(value) {
            field = value
            isKeySeparatorSet = true
        }

    /** Separates the namespace from the key. Null switches it off. */
    public var nsSeparator: String? = ":"
        set(value) {
            field = value
            isNsSeparatorSet = true
        }

    internal var isKeySeparatorSet: Boolean = false
    internal var isNsSeparatorSet: Boolean = false

    /** Goes between a key and its context. */
    public var contextSeparator: String = "_"

    /** Goes between a key and its plural suffix. */
    public var pluralSeparator: String = "_"

    /** When false, as in i18next, an empty text counts as missing. */
    public var returnEmptyString: Boolean = false

    /** When true, a `null` in the resources is a translation. */
    public var returnNull: Boolean = false

    /** Objects and arrays are returned by [I18next.translate] anyway; this also lets `t` turn them into text. */
    public var returnObjects: Boolean = false

    /** Joins array resources into one text with this separator. */
    public var joinArrays: String? = null

    /** A missing key comes back as `ns:key`. */
    public var appendNamespaceToMissingKey: Boolean = false

    /** In `cimode`, `t` returns `ns:key` instead of `key`. */
    public var appendNamespaceToCIMode: Boolean = false

    /** Maps a missing key (and the default value, when one was used) to the text `t` returns. */
    public var parseMissingKeyHandler: ((key: String, defaultValue: String?, TranslationOptions) -> String)? = null

    /** Called instead of returning the key when `t` hits an object or array and `returnObjects` is off. */
    public var returnedObjectHandler: ReturnedObjectHandler? = null

    /** Used for every variable that isn't provided, unless the call has its own. */
    public var missingInterpolationHandler: MissingInterpolationHandler? = null

    /** Formatters, by name (case-insensitive). */
    public var formats: Map<String, Format> = emptyMap()

    /** Post-processors, by name (case-sensitive). */
    public var postProcessors: Map<String, PostProcessor> = emptyMap()

    /** Post-processors applied, in order, to every translation. */
    public var postProcess: List<String> = emptyList()

    /** How variables and nested keys are written and replaced. */
    public var interpolation: InterpolationOptions = InterpolationOptions()

    /** Changes [interpolation]. */
    public fun interpolation(configure: InterpolationOptions.() -> Unit) {
        interpolation.configure()
    }
}
