// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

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
public class I18next private constructor(
    setup: Setup,
) {
    /**
     * An instance with its resources and, possibly, a backend. With a backend, call [initialize] once before
     * translating.
     */
    public constructor(configure: I18nextOptions.() -> Unit = {}) : this(Setup.of(I18nextOptions().apply(configure)))

    internal val options: I18nextOptions = setup.options
    internal val hub: EventHub = setup.hub
    private val parent: I18next? = setup.parent
    private val connector: BackendConnector? = setup.connector

    /** The resources of this instance. */
    public val store: ResourceStore = setup.store

    /** Language code handling, configured as this instance. */
    public val languageUtils: LanguageUtils = setup.languageUtils

    internal val plurals = PluralResolver(options.pluralSeparator)
    internal val translator = Translator(this)
    private val ownFormats = CopyOnWriteMap<String, Format>()
    private val ownPostProcessors = CopyOnWriteMap<String, PostProcessor>(options.postProcessors)
    private val hierarchies = CopyOnWriteMap<Pair<String?, FallbackLanguages>, List<String>>()
    private val background by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    private class LanguageChange(
        val token: Int,
        val language: String?,
        val resolved: String?,
    )

    // Everything below that changes is guarded by this lock.
    private val lock = newLock()
    private var activeLanguage: String? = setup.language
    private var activeResolvedLanguage: String? = null
    private var namespaces: List<String> = setup.namespaces
    private var activeDefaultNamespaces: List<String> = options.defaultNS.toList()
    private var isInitialized = setup.isInitialized

    // Language changes are numbered as they are requested, so that the latest one wins.
    private var requestedChange = 0
    private val pendingChanges = HashSet<Int>()
    private var finishedChange: LanguageChange? = null
    private var appliedChange = 0
    private var hydratedStore = false
    private var hydratedLanguage = false

    init {
        store.share(hub)
        options.formats.forEach { (name, format) -> addFormat(name, format) }
        refreshResolvedLanguage()
    }

    /** Whether [cloneInstance] made this instance. */
    public val isClone: Boolean
        get() = parent != null

    /**
     * What happens to this instance: loading, language changes, missing keys, store changes. A collector sees what
     * happens from the moment it starts collecting, and keeps the newest 1000 events it hasn't read yet. The flow never
     * completes.
     */
    public val events: SharedFlow<I18nextEvent>
        get() = hub.flow

    // Language.

    /** The active language. */
    public val language: String?
        get() = lock.withLock { activeLanguage }

    /** Languages searched for the active language, in priority order. */
    public val languages: List<String>
        get() = hierarchy(language)

    /**
     * The first language of the active language's hierarchy that has translations: `pt` while `pt-BR` is active but
     * only `pt` is loaded. It is worked out when the language changes and when [initialize] finishes, as in i18next.
     */
    public val resolvedLanguage: String?
        get() = lock.withLock { activeResolvedLanguage }

    /** The writing direction of [lng], by default the resolved or active language. */
    public fun dir(lng: String? = null): LanguageDirection {
        val code = lng ?: resolvedLanguage ?: languages.firstOrNull() ?: language
        return languageUtils.direction(code)
    }

    /** Switches the language at once, without loading anything. Use [changeLanguage] to load it first. */
    public fun setLanguage(lng: String?) {
        val formatted = lng?.let(languageUtils::format)
        val resolved = resolvedLanguageFor(formatted)
        lock.withLock {
            appliedChange = ++requestedChange
            finishedChange = null
            activeLanguage = formatted
            activeResolvedLanguage = resolved
        }
        hub.emit(I18nextEvent.LanguageChanged(formatted))
        if (formatted != null && options.languageDetector != null) {
            background.launch { cacheLanguage(formatted) }
        }
    }

    /**
     * Loads [lng] and its fallbacks, then makes it the active language. One that
     * [I18nextOptions.supportedLngs] has neither as itself nor as its language, and that has no translations, gives
     * way to the closest supported one, or the first fallback. Null asks the detector, and changes nothing without one or when it finds none.
     *
     * The most recently requested change wins, whatever order the loads finish in. Cancelling the call gives the change
     * up, and the latest change that wasn't cancelled is the one made.
     */
    public suspend fun changeLanguage(lng: String?): LoadReport {
        val detector = options.languageDetector
        if (lng == null && detector == null) {
            hub.emit(I18nextEvent.LanguageChanging(null))
            return LoadReport()
        }
        // Taken before anything suspends, so that a slow detector can't override a later request.
        val token = lock.withLock { (++requestedChange).also(pendingChanges::add) }
        var settled = false
        try {
            // A detector that finds nothing leaves the language as it is.
            val requested = lng ?: detector?.let { languageUtils.bestMatch(detected(it)) } ?: return LoadReport()
            val formatted = supported(languageUtils.format(requested))
            hub.emit(I18nextEvent.LanguageChanging(formatted))

            val codes = languagesToLoad(formatted)
            var wanted = namespacesToLoad()
            var report = load(codes, wanted)
            while (true) {
                currentCoroutineContext().ensureActive()
                val resolved = resolvedLanguageFor(formatted)
                var change: LanguageChange? = null
                val added =
                    lock.withLock {
                        val isStale = token <= appliedChange || token <= (finishedChange?.token ?: 0)
                        // `loadNamespaces` loaded these for the previous language, while this one was loading.
                        val missing = if (isStale) emptyList() else namespaces.filter { it !in wanted }
                        if (missing.isEmpty()) {
                            pendingChanges.remove(token)
                            if (!isStale) finishedChange = LanguageChange(token, formatted, resolved)
                            change = applyFinishedChange()
                        }
                        missing
                    }
                if (added.isEmpty()) {
                    settled = true
                    announce(change)
                    return report
                }
                wanted = wanted + added
                report += load(codes, added)
            }
        } finally {
            // Given up. An earlier change may have been waiting to know whether this one would happen.
            if (!settled) {
                val change =
                    lock.withLock {
                        pendingChanges.remove(token)
                        applyFinishedChange()
                    }
                withContext(NonCancellable) { announce(change) }
            }
        }
    }

    // A regional variant of a supported language is kept, for the formats to follow the region.
    private fun supported(lng: String): String {
        val isKnown =
            lng == "cimode" ||
                languageUtils.isSupported(lng) ||
                languageUtils.isSupported(languageUtils.languagePart(lng)) ||
                store.hasLanguageSomeTranslations(lng)
        return if (isKnown) lng else languageUtils.bestMatch(listOf(lng)) ?: lng
    }

    // The change that finished, made once no later one is still loading. Called with the lock held.
    private fun applyFinishedChange(): LanguageChange? {
        val change = finishedChange ?: return null
        if (pendingChanges.any { it > change.token }) return null
        finishedChange = null
        appliedChange = change.token
        activeLanguage = change.language
        activeResolvedLanguage = change.resolved
        return change
    }

    private suspend fun announce(change: LanguageChange?) {
        if (change == null) return
        hub.emit(I18nextEvent.LanguageChanged(change.language))
        change.language?.let { cacheLanguage(it) }
    }

    // Writes can finish out of order, so this repeats until what was written last is still the language.
    private suspend fun cacheLanguage(lng: String) {
        val detector = options.languageDetector ?: return
        var written = lng
        while (true) {
            // Remembering the language is a convenience: failing at it must not fail what asked for the change.
            ignoringFailures { detector.cacheUserLanguage(written) }
            val current = language
            if (current == null || current == written) return
            written = current
        }
    }

    private fun resolvedLanguageFor(current: String?): String? {
        if (current == null || current == "cimode" || current == "dev") return null
        val hierarchy = languageUtils.hierarchy(current)
        val resolved =
            hierarchy.firstOrNull { it != "cimode" && it != "dev" && store.hasLanguageSomeTranslations(it) }
        if (resolved == null && current !in hierarchy && store.hasLanguageSomeTranslations(current)) return current
        return resolved
    }

    private fun refreshResolvedLanguage() {
        val current = language
        val resolved = resolvedLanguageFor(current)
        lock.withLock {
            // A change that got in between has written its own.
            if (activeLanguage == current) activeResolvedLanguage = resolved
        }
    }

    // Loading. All of these do nothing, and report nothing, without a backend.

    /**
     * Loads the active language, its fallbacks and [I18nextOptions.preload] for every configured namespace. Without a
     * language, the detector is asked for one first. Call once after creating the instance.
     */
    public suspend fun initialize(): LoadReport {
        if (language == null) detectLanguage()
        language?.let { cacheLanguage(it) }
        val report = load(languagesToLoad(language), namespacesToLoad())
        currentCoroutineContext().ensureActive()
        lock.withLock { isInitialized = true }
        refreshResolvedLanguage()
        hub.emit(I18nextEvent.Initialized)
        return report
    }

    private suspend fun detected(detector: LanguageDetector): List<String> =
        ignoringFailures { detector.detect() }.orEmpty()

    // The detector is the caller's code. Its failures stop here; the cancellation of this coroutine doesn't.
    private suspend fun <T> ignoringFailures(call: suspend () -> T): T? =
        try {
            call()
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }

    private suspend fun detectLanguage() {
        val detector = options.languageDetector ?: return
        val chosen = languageUtils.bestMatch(detected(detector)) ?: return
        lock.withLock {
            if (activeLanguage == null) activeLanguage = chosen
        }
        refreshResolvedLanguage()
    }

    /** Adds namespaces to the ones kept loaded and loads them for the active language. */
    public suspend fun loadNamespaces(vararg namespaces: String): LoadReport {
        val current =
            lock.withLock {
                this.namespaces = (this.namespaces + namespaces).distinct()
                activeLanguage
            }
        return load(languagesToLoad(current), namespaces.toList())
    }

    /** Loads other languages without activating them. */
    public suspend fun loadLanguages(vararg languages: String): LoadReport =
        load(languages.flatMap(::languagesToLoad).distinct(), namespacesToLoad())

    /** Reads bundles from the backend again, replacing what is stored, and retries the ones that failed. */
    public suspend fun reloadResources(
        languages: List<String>? = null,
        namespaces: List<String>? = null,
    ): LoadReport =
        connector?.load(
            languages ?: languagesToLoad(language),
            namespaces ?: namespacesToLoad(),
            force = true,
            onEvent = hub::emit,
        ) ?: LoadReport()

    private suspend fun load(
        languages: List<String>,
        namespaces: List<String>,
    ): LoadReport = connector?.load(languages, namespaces, onEvent = hub::emit) ?: LoadReport()

    private fun languagesToLoad(code: String?): List<String> {
        val preloaded = options.preload.flatMap { languageUtils.hierarchy(it, FallbackLanguages.None) }
        // `cimode` echoes keys and `dev` is i18next's placeholder fallback: neither has files to fetch.
        return (languageUtils.hierarchy(code) + preloaded).distinct().filter { it != "cimode" && it != "dev" }
    }

    private fun namespacesToLoad(): List<String> = (lock.withLock { namespaces } + options.fallbackNS).distinct()

    // Namespaces.

    /** The namespaces `t` searches when a call names none. */
    public val defaultNamespaces: List<String>
        get() = lock.withLock { activeDefaultNamespaces }

    /** Replaces the default namespaces. Nothing is loaded. */
    public fun setDefaultNamespace(vararg namespaces: String) {
        val copy = namespaces.toList()
        lock.withLock { activeDefaultNamespaces = copy }
    }

    /**
     * Whether [ns] is ready for [lng] (by default the resolved or active language), as i18next's `hasLoadedNamespace`:
     * it is stored, or its load has finished, even unsuccessfully, for [lng] and for the last fallback. An instance
     * without a backend is always ready; one with a backend isn't until [initialize] has run, nor for a namespace that
     * was never asked for.
     */
    public fun hasLoadedNamespace(
        ns: String,
        lng: String? = null,
    ): Boolean {
        if (!lock.withLock { isInitialized }) return false
        val hierarchy = languages
        val first = hierarchy.firstOrNull()
        if (first == null) return false

        val code = lng ?: resolvedLanguage ?: first
        if (code.lowercase() == "cimode" || store.hasResourceBundle(code, ns)) return true
        val connector = connector ?: return true

        val loaded =
            when {
                lng == null -> code
                languageUtils.isSupported(code) -> languageUtils.hierarchy(code, FallbackLanguages.None).firstOrNull()
                else -> null
            }
        val languageSettled = loaded == null || connector.isSettled(ResourceKey(loaded, ns))
        val fallbackSettled =
            options.fallbackLng == FallbackLanguages.None || connector.isSettled(ResourceKey(hierarchy.last(), ns))
        return languageSettled && fallbackSettled
    }

    // Missing keys without a handler: the backend creates them and the store keeps them, as in i18next.
    internal fun save(missing: MissingKey) {
        // A namespace that hasn't loaded yet may hold the key: saving it would be a false alarm.
        if (!hasLoadedNamespace(missing.namespace) || missing.key.isEmpty()) return
        connector?.create(missing)
        val language = missing.languages.firstOrNull() ?: return
        val value = missing.fallbackValue ?: return
        store.addResource(language, missing.namespace, missing.key, JsonPrimitive(value))
    }

    // Seeding and cloning.

    /**
     * Seeds the instance with resources produced elsewhere, as i18next's `hydrate`, without loading anything.
     * [resources] replace everything in the store, and [lng] is switched to as [setLanguage] does. Each happens once:
     * a second call's is ignored, and a clone ignores the call altogether.
     */
    public fun hydrate(
        resources: Resources? = null,
        lng: String? = null,
    ) {
        if (isClone) return

        if (resources != null && lock.withLock { !hydratedStore.also { hydratedStore = true } }) {
            store.replaceAll(resources)
            val hydrated = resources.values.flatMap { it.keys }.sorted()
            lock.withLock {
                namespaces = (namespaces + hydrated).distinct()
                isInitialized = true
            }
        }
        if (!lng.isNullOrEmpty() && lock.withLock { !hydratedLanguage.also { hydratedLanguage = true } }) {
            setLanguage(lng)
        }
    }

    /**
     * A new instance that starts out like this one, for a screen, a request or a test that needs its own language or
     * options. [configure] changes a copy of this instance's options, which starts in the current language and default
     * namespaces and with no `preload`, formats or post-processors of its own.
     *
     * The clone sees the formats and post-processors registered here, and keeps its own. It shares the store, and with
     * it the loading, unless [forkResourceStore] is true; then it gets a copy of what is stored now, and loads through
     * the backend of its options. Its language and its events are its own.
     */
    public fun cloneInstance(
        forkResourceStore: Boolean = false,
        configure: I18nextOptions.() -> Unit = {},
    ): I18next {
        val cloned = options.copy()
        cloned.lng = language
        cloned.defaultNS = defaultNamespaces
        cloned.preload = emptyList()
        cloned.formats = emptyMap()
        cloned.postProcessors = emptyMap()
        cloned.configure()

        val cloneStore: ResourceStore
        val cloneConnector: BackendConnector?
        if (forkResourceStore) {
            cloneStore = ResourceStore(store.data, cloned.keySeparator, true)
            // An original without a loader leaves the choice to the rule of the constructor.
            cloneConnector =
                if (connector == null) {
                    Setup.connector(cloned, cloneStore)
                } else {
                    cloned.backend?.let { BackendConnector(it, cloneStore, cloned.backendOptions) }
                }
        } else {
            cloneStore = store
            cloneConnector = connector
        }

        val utils = Setup.languageUtils(cloned)
        val (kept, initialized) = lock.withLock { namespaces to isInitialized }
        // A loader the original didn't have hasn't loaded anything yet.
        val isNewConnector = connector == null && cloneConnector != null
        return I18next(
            Setup(
                options = cloned,
                store = cloneStore,
                connector = cloneConnector,
                languageUtils = utils,
                language = cloned.lng?.let(utils::format),
                namespaces = (kept + cloned.ns.orEmpty() + cloned.defaultNS).distinct(),
                isInitialized = !isNewConnector && initialized,
                parent = this,
            ),
        )
    }

    // Translation.

    /** The text of [key]. A key that isn't found comes back as it is. */
    public fun t(
        key: String,
        options: TranslationOptions = TranslationOptions(),
    ): String = t(listOf(key), options)

    /**
     * The text of [key], with its variables written inline: `t("hi", "name" to "Ana")`.
     *
     * `count` (a number), `context`, `ordinal`, `defaultValue`, `lng` and `ns` are the options of i18next by those
     * names; the rest are variables. Use [TranslationOptions] for anything else.
     */
    public fun t(
        key: String,
        vararg values: Pair<String, Any?>,
    ): String = t(listOf(key), inlineOptions(values))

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

    // Resources, forwarded to the store.

    /** [ResourceStore.addResourceBundle] on [store]. */
    public fun addResourceBundle(
        lng: String,
        ns: String,
        resources: JsonElement,
        deep: Boolean = false,
        overwrite: Boolean = false,
    ) {
        store.addResourceBundle(lng, ns, resources, deep, overwrite)
    }

    /** Whether [store] holds the bundle of [ns] in [lng]. */
    public fun hasResourceBundle(
        lng: String,
        ns: String,
    ): Boolean = store.hasResourceBundle(lng, ns)

    /** Every namespace stored for [lng], or null when there is none. */
    public fun getDataByLanguage(lng: String): Map<String, JsonElement>? = store.getDataByLanguage(lng)

    // Formats and post-processors.

    /** Registers (or replaces) a formatter. Names are case-insensitive. */
    public fun addFormat(
        name: String,
        format: Format,
    ) {
        ownFormats[name.trim().lowercase()] = format
    }

    /** Registers (or replaces) a post-processor. Names that aren't registered are skipped. */
    public fun addPostProcessor(
        name: String,
        processor: PostProcessor,
    ) {
        ownPostProcessors[name] = processor
    }

    // A clone's own come before those of the instance it was cloned from.
    internal fun format(name: String): Format? = ownFormats[name] ?: parent?.format(name)

    internal fun postProcessor(name: String): PostProcessor? = ownPostProcessors[name] ?: parent?.postProcessor(name)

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

    // What an instance starts from.
    private class Setup(
        val options: I18nextOptions,
        val store: ResourceStore,
        val connector: BackendConnector?,
        val languageUtils: LanguageUtils,
        val language: String?,
        val namespaces: List<String>,
        val isInitialized: Boolean,
        val parent: I18next?,
    ) {
        val hub = EventHub()

        companion object {
            fun of(options: I18nextOptions): Setup {
                val store = ResourceStore(options.resources, options.keySeparator, true)
                val connector = connector(options, store)
                val utils = languageUtils(options)
                return Setup(
                    options = options,
                    store = store,
                    connector = connector,
                    languageUtils = utils,
                    language = options.lng?.let(utils::format),
                    namespaces = ((options.ns ?: options.defaultNS) + options.defaultNS).distinct(),
                    isInitialized = connector == null,
                    parent = null,
                )
            }

            /** The loader of the backend, when it is in use: bundled resources replace it unless they are partial. */
            fun connector(
                options: I18nextOptions,
                store: ResourceStore,
            ): BackendConnector? {
                if (options.resources.isNotEmpty() && !options.partialBundledLanguages) return null
                return options.backend?.let { BackendConnector(it, store, options.backendOptions) }
            }

            fun languageUtils(options: I18nextOptions): LanguageUtils =
                LanguageUtils(
                    fallbackLng = options.fallbackLng,
                    load = options.load,
                    lowerCaseLng = options.lowerCaseLng,
                    cleanCode = options.cleanCode,
                    supportedLngs = options.supportedLngs?.let { if ("cimode" in it) it else it + "cimode" },
                    nonExplicitSupportedLngs = options.nonExplicitSupportedLngs,
                )
        }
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

    /** The text of [key], with what this function is bound to and inline variables, as [I18next.t] takes them. */
    public operator fun invoke(
        key: String,
        vararg values: Pair<String, Any?>,
    ): String = invoke(listOf(key), inlineOptions(values))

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
