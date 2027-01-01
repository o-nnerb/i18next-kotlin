// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/** Which languages `saveMissing` reports a key for. */
public enum class SaveMissingTo {
    /** The fallback languages (the current one when there are none). */
    FALLBACK,
    CURRENT,

    /** The whole resolution hierarchy. */
    ALL,
}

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

    /** A message syntax of its own, such as ICU MessageFormat, in place of interpolation and nesting. */
    public var messageFormat: MessageFormat? = null

    /** How variables and nested keys are written and replaced. */
    public var interpolation: InterpolationOptions = InterpolationOptions()

    /** Reports keys that `t` could not find, to [missingKeyHandler] or the backend. */
    public var saveMissing: Boolean = false

    /** Which languages a missing key is reported for. */
    public var saveMissingTo: SaveMissingTo = SaveMissingTo.FALLBACK

    /** With a count, report every plural form of the language instead of the bare key. */
    public var saveMissingPlurals: Boolean = true

    /** Also report keys that exist but whose text differs from the `defaultValue` given. */
    public var updateMissing: Boolean = false

    /** With [saveMissing], report a key that has no default without a value, instead of with the key as its value. */
    public var missingKeyNoValueFallbackToKey: Boolean = false

    /** Receives every key reported by [saveMissing]; without it the backend's `create` is used. */
    public var missingKeyHandler: ((MissingKey) -> Unit)? = null

    /** Chooses the language when [lng] is not set. */
    public var languageDetector: LanguageDetector? = null

    /** Languages to load in addition to the active one (and its fallbacks). */
    public var preload: List<String> = emptyList()

    /** Where missing bundles are loaded from. Without one, only [resources] are available. */
    public var backend: Backend? = null

    /** Limits of the [backend]. */
    public var backendOptions: BackendOptions = BackendOptions()

    /** With [resources] set, the backend is ignored unless this is true (bundled resources are the whole truth). */
    public var partialBundledLanguages: Boolean = false

    /** Changes [interpolation]. */
    public fun interpolation(configure: InterpolationOptions.() -> Unit) {
        interpolation.configure()
    }

    internal fun copy(): I18nextOptions {
        val copy = I18nextOptions()
        copy.lng = lng
        copy.fallbackLng = fallbackLng
        copy.load = load
        copy.lowerCaseLng = lowerCaseLng
        copy.cleanCode = cleanCode
        copy.supportedLngs = supportedLngs
        copy.nonExplicitSupportedLngs = nonExplicitSupportedLngs
        copy.defaultNS = defaultNS
        copy.ns = ns
        copy.fallbackNS = fallbackNS
        copy.resources = resources
        copy.keySeparator = keySeparator
        copy.nsSeparator = nsSeparator
        // The setters above marked both as chosen.
        copy.isKeySeparatorSet = isKeySeparatorSet
        copy.isNsSeparatorSet = isNsSeparatorSet
        copy.contextSeparator = contextSeparator
        copy.pluralSeparator = pluralSeparator
        copy.returnEmptyString = returnEmptyString
        copy.returnNull = returnNull
        copy.returnObjects = returnObjects
        copy.joinArrays = joinArrays
        copy.appendNamespaceToMissingKey = appendNamespaceToMissingKey
        copy.appendNamespaceToCIMode = appendNamespaceToCIMode
        copy.parseMissingKeyHandler = parseMissingKeyHandler
        copy.returnedObjectHandler = returnedObjectHandler
        copy.missingInterpolationHandler = missingInterpolationHandler
        copy.formats = formats
        copy.postProcessors = postProcessors
        copy.postProcess = postProcess
        copy.messageFormat = messageFormat
        copy.interpolation = interpolation.copy()
        copy.saveMissing = saveMissing
        copy.saveMissingTo = saveMissingTo
        copy.saveMissingPlurals = saveMissingPlurals
        copy.updateMissing = updateMissing
        copy.missingKeyNoValueFallbackToKey = missingKeyNoValueFallbackToKey
        copy.missingKeyHandler = missingKeyHandler
        copy.languageDetector = languageDetector
        copy.preload = preload
        copy.backend = backend
        copy.backendOptions = backendOptions
        copy.partialBundledLanguages = partialBundledLanguages
        return copy
    }
}
