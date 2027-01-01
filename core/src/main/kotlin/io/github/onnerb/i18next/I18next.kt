// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonElement
import java.util.concurrent.ConcurrentHashMap

private const val REMEMBERED_HIERARCHIES = 200

/**
 * Translations of one configuration, as an i18next instance. It is safe to use from several threads.
 *
 * ```
 * val i18n = I18next {
 *     lng = "es-AR"
 *     fallbackLng = FallbackLanguages.of("pt")
 *     resources = mapOf("pt" to mapOf("translation" to ResourceJson.parse("""{"hi":"Olá, {{name}}"}""")))
 * }
 * i18n.t("hi", TranslationOptions(variables = mapOf("name" to JsonPrimitive("Ana"))))
 * ```
 */
public class I18next(
    configure: I18nextOptions.() -> Unit = {},
) {
    internal val options: I18nextOptions = I18nextOptions().apply(configure)

    /** Language code handling, configured as this instance. */
    public val languageUtils: LanguageUtils =
        LanguageUtils(
            fallbackLng = options.fallbackLng,
            load = options.load,
            lowerCaseLng = options.lowerCaseLng,
            cleanCode = options.cleanCode,
            supportedLngs = options.supportedLngs?.let { if ("cimode" in it) it else it + "cimode" },
            nonExplicitSupportedLngs = options.nonExplicitSupportedLngs,
        )

    /** The resources of this instance. */
    public val store: ResourceStore = ResourceStore(options.resources, options.keySeparator, true)

    /** The active language. */
    public val language: String? = options.lng?.let(languageUtils::format)

    /** Languages searched for the active language, in priority order. */
    public val languages: List<String>
        get() = hierarchy(language)

    /** The namespaces `t` searches when a call names none. */
    public val defaultNamespaces: List<String> = options.defaultNS.toList()

    internal val plurals = PluralResolver(options.pluralSeparator)
    internal val formats = ConcurrentHashMap<String, Format>()
    internal val postProcessors = ConcurrentHashMap<String, PostProcessor>(options.postProcessors)
    private val hierarchies = ConcurrentHashMap<Pair<String?, FallbackLanguages>, List<String>>()
    internal val translator = Translator(this)

    init {
        options.formats.forEach(::addFormat)
    }

    /** The text of [key]. A key that isn't found comes back as it is. */
    public fun t(
        key: String,
        options: TranslationOptions = TranslationOptions(),
    ): String = t(listOf(key), options)

    /** Tries the keys in order and uses the first that resolves; if none does, the last key is returned. */
    public fun t(
        keys: List<String>,
        options: TranslationOptions = TranslationOptions(),
    ): String = translator.translate(keys, options, CallState(language)).value.interpolationString()

    /** What the resource holds: objects and arrays are returned, with every text in them translated. */
    public fun translate(
        key: String,
        options: TranslationOptions = TranslationOptions(),
    ): JsonElement = translator.translate(listOf(key), options.copy(returnObjects = true), CallState(language)).value

    /** `t` with i18next's `returnDetails`: the result plus the key, language and namespace it came from. */
    public fun details(
        key: String,
        options: TranslationOptions = TranslationOptions(),
    ): TranslationDetails = translator.details(listOf(key), options, CallState(language))

    /** Whether [key] resolves to a translation. */
    public fun exists(
        key: String,
        options: TranslationOptions = TranslationOptions(),
    ): Boolean = translator.exists(key, options, CallState(language))

    /**
     * A translate function bound to a language (or a list of them), to namespaces and to a key prefix. What a call
     * passes itself wins.
     */
    public fun getFixedT(
        lng: String? = null,
        ns: List<String>? = null,
        keyPrefix: String? = null,
        lngs: List<String>? = null,
    ): FixedT = FixedT(this, lng, lngs, ns, keyPrefix)

    /** Registers (or replaces) a formatter. Names are case-insensitive. */
    public fun addFormat(
        name: String,
        format: Format,
    ) {
        formats[name.trim().lowercase()] = format
    }

    /** Registers (or replaces) a post-processor. */
    public fun addPostProcessor(
        name: String,
        processor: PostProcessor,
    ) {
        postProcessors[name] = processor
    }

    /** [LanguageUtils.hierarchy], remembered. Cleared when it grows large, so codes from outside can't pile up. */
    internal fun hierarchy(
        code: String?,
        fallback: FallbackLanguages = options.fallbackLng,
    ): List<String> {
        val request = code to fallback
        hierarchies[request]?.let { return it }
        val codes = languageUtils.hierarchy(code, fallback)
        if (hierarchies.size >= REMEMBERED_HIERARCHIES) hierarchies.clear()
        hierarchies[request] = codes
        return codes
    }
}

/** A translate function made by [I18next.getFixedT]. */
public class FixedT internal constructor(
    private val i18n: I18next,
    private val lng: String?,
    private val lngs: List<String>?,
    private val ns: List<String>?,
    private val keyPrefix: String?,
) {
    /** The text of [key], with what this function is bound to. */
    public operator fun invoke(
        key: String,
        options: TranslationOptions = TranslationOptions(),
    ): String = invoke(listOf(key), options)

    /** The text of the first of [keys] that resolves, with what this function is bound to. */
    public operator fun invoke(
        keys: List<String>,
        options: TranslationOptions = TranslationOptions(),
    ): String {
        val bound = options.copy(lng = options.lng ?: lng, lngs = options.lngs ?: lngs, ns = options.ns ?: ns)
        // `""` on the call switches the prefix off; an empty one anywhere else counts as none.
        val prefix = if (options.keyPrefix == "") null else options.keyPrefix ?: keyPrefix
        if (prefix.isNullOrEmpty()) return i18n.t(keys, bound)
        val separator = i18n.options.keySeparator?.takeIf { it.isNotEmpty() } ?: "."
        return i18n.t(keys.map { "$prefix$separator$it" }, bound)
    }
}
