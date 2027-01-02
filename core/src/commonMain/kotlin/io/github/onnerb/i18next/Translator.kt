// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAXIMUM_DETOURS = 1000

/** How many objects may be open, one inside another, for a name to still lead elsewhere. */
private const val MAXIMUM_DETOUR_DEPTH = 16
private const val MAXIMUM_NESTING_DEPTH = 10

/** Depth alone doesn't bound nesting: keys holding several `$t(...)` each grow exponentially with it. */
internal class Budget(
    private var left: Int,
) {
    fun take(): Boolean {
        if (left <= 0) return false
        left--
        return true
    }
}

/** What one call carries along, beyond its options. */
internal data class CallState(
    /** The active language when the call started, so that a change in the middle of it can't mix two. */
    val language: String?,
    val nestingDepth: Int = 0,
    /** False for nested `$t(...)`: the text they are part of is post-processed once, as a whole. */
    val applyPostProcessor: Boolean = true,
    /** Set while translating the entries of an array, which must not be joined again. */
    val joinArraysDisabled: Boolean = false,
    /** Set on a nested `$t(...)`: the key whose text contained it. */
    val lastKey: String? = null,
    /** The `$t(...)` expansions left to the top-level call. */
    val nestingBudget: Budget? = null,
    /** The objects whose leaves are being translated. */
    val openObjects: Set<String> = emptySet(),
    /** What is left for leaves that are looked up somewhere else than inside their object. */
    val detourBudget: Budget? = null,
)

internal data class Resolved(
    var value: JsonElement? = null,
    var usedKey: String = "",
    var exactUsedKey: String? = null,
    var usedLng: String? = null,
    var usedNS: String? = null,
)

internal class Translation(
    val value: JsonElement,
    val resolved: Resolved,
)

private data class SplitKey(
    val key: String,
    val namespaces: List<String>,
)

/** The translation of keys, following i18next's `Translator`. */
internal class Translator(
    private val i18n: I18next,
) {
    private val options: I18nextOptions
        get() = i18n.options

    private sealed class Step {
        class Done(
            val translation: Translation,
        ) : Step()

        class Open(
            val node: OpenNode,
        ) : Step()
    }

    /** An object or array to be returned with every leaf translated. */
    private class OpenNode(
        val holder: JsonElement,
        val resolved: Resolved,
        /** What every leaf is looked up with. */
        val options: TranslationOptions,
        val state: CallState,
        val prefixKey: String,
        val separator: String,
        /** How deep in detours the object already is. */
        val depth: Int,
    ) {
        val names: List<String> =
            if (holder is JsonObject) holder.keys.toList() else (holder as JsonArray).indices.map(Int::toString)
        val leaves: MutableList<JsonElement> =
            if (holder is JsonObject) holder.values.toMutableList() else (holder as JsonArray).toMutableList()

        // The leaf being translated, and the key it was looked up with.
        var position = 0
        var key = ""

        /** The translation of the current leaf. One that only echoes its key keeps its text. */
        fun take(translated: JsonElement) {
            if (translated != JsonPrimitive(key)) leaves[position] = translated
            position++
        }

        fun rebuilt(): JsonElement =
            if (holder is JsonObject) JsonObject(names.zip(leaves).toMap()) else JsonArray(leaves)
    }

    fun translate(
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
    ): Translation =
        when (val step = step(keys, opt, state)) {
            is Step.Done -> {
                step.translation
            }

            is Step.Open -> {
                Translation(translateLeaves(step.node), step.node.resolved)
            }
        }

    fun details(
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
    ): TranslationDetails {
        val translation = translate(keys, opt, state)
        val resolved = translation.resolved
        val parameters = options.interpolation.defaultVariables + opt.data(includingContext = false)
        return TranslationDetails(
            result = translation.value,
            usedKey = resolved.usedKey,
            exactUsedKey = resolved.exactUsedKey ?: resolved.usedKey,
            usedLng = resolved.usedLng,
            usedNS = resolved.usedNS,
            usedParams = JsonObject(parameters),
        )
    }

    fun exists(
        key: String,
        opt: TranslationOptions,
        state: CallState,
    ): Boolean {
        // Like i18next, anything found counts, `null` and `""` included; an object only when objects may be returned.
        val value = resolve(listOf(key), opt, state).value ?: return false
        return !(opt.returnObjects == false && (value is JsonObject || value is JsonArray))
    }

    // Objects inside objects are kept in a list rather than translated by recursion: a resource can be nested deeper
    // than the stack of a thread has room for.
    private fun translateLeaves(root: OpenNode): JsonElement {
        val open = mutableListOf(root)
        while (true) {
            val node = open.last()
            if (node.position == node.leaves.size) {
                val value = node.rebuilt()
                open.removeAt(open.lastIndex)
                open.lastOrNull()?.take(value) ?: return value
                continue
            }
            val key = leafKey(node.names[node.position], node)
            if (key == null) {
                node.position++
                continue
            }
            node.key = key
            when (val step = step(listOf(key), node.options, node.state)) {
                is Step.Done -> node.take(step.translation.value)
                is Step.Open -> open.add(step.node)
            }
        }
    }

    /** The key to look one leaf up with, or null to leave the leaf as it is. */
    private fun leafKey(
        name: String,
        node: OpenNode,
    ): String? {
        val key = "${node.prefixKey}${node.separator}$name"
        // A name with a namespace separator sends the lookup elsewhere, from where it can go on forever without ever
        // coming back, so those are limited.
        val target = extractFromKey(key, node.options)
        if (target.key != key || target.namespaces != node.options.ns) {
            if (node.depth >= MAXIMUM_DETOUR_DEPTH || node.state.detourBudget?.take() != true) return null
        }
        return key
    }

    private fun step(
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
    ): Step {
        val lastKey = keys.lastOrNull() ?: return done(JsonPrimitive(""), Resolved())
        val (key, namespaces) = extractFromKey(lastKey, opt)
        val namespace = namespaces.lastOrNull().orEmpty()
        val lng = opt.lng ?: state.language

        if (lng?.lowercase() == "cimode") {
            val separator = nsSeparator(opt) ?: ":"
            val text = if (options.appendNamespaceToCIMode) "$namespace$separator$key" else key
            return done(JsonPrimitive(text), Resolved(null, key, key, lng, namespace))
        }

        val resolved = resolve(keys, opt, state)
        val found = resolved.value
        val defaultValue = defaultValue(opt, lng)
        // Either switch turns it on; a call can't turn off what the instance enabled.
        val returnObjects = opt.returnObjects == true || options.returnObjects
        val joinArrays = if (state.joinArraysDisabled) null else opt.joinArrays ?: options.joinArrays

        // An object or array: returned only with `returnObjects`, with every leaf translated in its own right.
        var holder = found
        if (found?.isTruthy != true && opt.hasDefaultValue) holder = defaultValue?.let(::JsonPrimitive)
        // A message format takes text only: objects and arrays come back as stored.
        val handlesObjects = options.messageFormat == null
        val container =
            holder?.takeIf { handlesObjects && (it is JsonObject || (it is JsonArray && joinArrays == null)) }

        if (container != null && !returnObjects) {
            options.returnedObjectHandler?.let { handler ->
                val usedKey = resolved.usedKey.ifEmpty { key }
                return done(handler.handle(usedKey, container, opt.copy(ns = namespaces)), resolved)
            }
        }

        if (container != null && returnObjects) {
            val separator = keySeparator(opt) ?: return done(container, resolved)
            val prefixKey = if (container is JsonArray) resolved.exactUsedKey ?: key else resolved.usedKey
            // A leaf led back to an object that is being translated: it keeps its text, as a missing one does.
            val parts = listOf(resolved.usedLng.orEmpty(), resolved.usedNS.orEmpty(), prefixKey)
            val identity = parts.joinToString("\u0000")
            if (identity in state.openObjects) return done(JsonPrimitive(lastKey), resolved)
            val usedDefault = opt.hasDefaultValue && found?.isTruthy != true
            return Step.Open(
                OpenNode(
                    holder = container,
                    resolved = resolved,
                    options = opt.copy(ns = namespaces, defaultValue = opt.defaultValue.takeUnless { usedDefault }),
                    state =
                        state.copy(
                            joinArraysDisabled = true,
                            openObjects = state.openObjects + identity,
                            detourBudget = state.detourBudget ?: Budget(MAXIMUM_DETOURS),
                        ),
                    prefixKey = prefixKey,
                    separator = separator,
                    depth = state.openObjects.size,
                ),
            )
        }

        if (handlesObjects && joinArrays != null && found is JsonArray) {
            var joined = found.joinToString(joinArrays) { it.interpolationString() }
            if (joined.isNotEmpty()) joined = extend(joined, keys, opt, state, resolved)
            return done(JsonPrimitive(joined), resolved)
        }

        // Objects that are not returned count as missing.
        var result = if (container != null) null else found
        var usedDefault = false
        var usedKey = false
        if (!isValidLookup(result) && opt.hasDefaultValue) {
            usedDefault = true
            result = defaultValue?.let(::JsonPrimitive)
        }
        if (!isValidLookup(result) && !(usedDefault && result == JsonPrimitive(""))) {
            usedKey = true
            result = JsonPrimitive(key)
        }

        val value = result ?: return done(JsonPrimitive(key), resolved)
        val text = value.stringOrNull ?: return done(value, resolved)

        // A key that was not found (or whose text differs from the default given) is reported before interpolation.
        val updateMissing = opt.hasDefaultValue && defaultValue != text && options.updateMissing
        if (container == null && (usedKey || usedDefault || updateMissing)) {
            val noValue =
                (opt.missingKeyNoValueFallbackToKey == true || options.missingKeyNoValueFallbackToKey) && usedKey
            val report = Report(key, namespace, text, text.takeUnless { noValue }, defaultValue, updateMissing)
            reportMissing(report, opt, state)
        }

        var output = extend(text, keys, opt, state, resolved)
        val separator = nsSeparator(opt) ?: ":"
        if (usedKey && output == key && options.appendNamespaceToMissingKey) output = "$namespace$separator$key"
        val parse = options.parseMissingKeyHandler
        if ((usedKey || usedDefault) && parse != null) {
            val reported = if (options.appendNamespaceToMissingKey) "$namespace$separator$key" else key
            output = parse(reported, output.takeIf { usedDefault }, opt)
        }
        return done(JsonPrimitive(output), resolved)
    }

    private class Report(
        val key: String,
        val namespace: String,
        /** What `t` is about to return, before interpolation. */
        val text: String,
        val valueForMissing: String?,
        val defaultValue: String?,
        val isUpdate: Boolean,
    )

    /**
     * i18next's `saveMissing`: hands the key to `missingKeyHandler` (or the backend) once per language, and per plural
     * form when `saveMissingPlurals` is on, then emits the event.
     */
    private fun reportMissing(
        report: Report,
        opt: TranslationOptions,
        state: CallState,
    ) {
        if (!options.saveMissing) return

        val current = opt.lng ?: state.language
        val fallbacks = i18n.languageUtils.fallbackCodes(options.fallbackLng, current)
        val languages =
            when {
                options.saveMissingTo == SaveMissingTo.FALLBACK && fallbacks.isNotEmpty() -> fallbacks
                options.saveMissingTo == SaveMissingTo.ALL -> i18n.languageUtils.hierarchy(current)
                else -> listOfNotNull(current)
            }

        fun send(
            targets: List<String>,
            key: String,
            specific: String?,
        ) {
            val fallbackValue =
                if (opt.hasDefaultValue && specific != report.text) specific else report.valueForMissing
            val missing = MissingKey(targets, report.namespace, key, fallbackValue, report.isUpdate)
            val handler = options.missingKeyHandler
            if (handler != null) handler(missing) else i18n.save(missing)
            i18n.hub.emit(I18nextEvent.Missing(missing, report.text))
        }

        val count = opt.count?.toDouble()
        if (!options.saveMissingPlurals || count == null) {
            send(languages, report.key, report.defaultValue)
            return
        }

        val forms = if (opt.ordinal) opt.ordinalDefaultValues else opt.defaultValues
        val zeroNeeded = count == 0.0 && !opt.ordinal && !opt.defaultValues[PluralCategory.ZERO].isNullOrEmpty()
        val separator = options.pluralSeparator
        for (language in languages) {
            var categories = i18n.plurals.categories(language, opt.ordinal)
            if (zeroNeeded && PluralCategory.ZERO !in categories) categories = categories + PluralCategory.ZERO
            for (category in categories) {
                val suffix = separator + (if (opt.ordinal) "ordinal$separator" else "") + category.key
                val specific = forms[category]?.takeIf { it.isNotEmpty() } ?: report.defaultValue
                send(listOf(language), report.key + suffix, specific)
            }
        }
    }

    private fun done(
        value: JsonElement,
        resolved: Resolved,
    ): Step = Step.Done(Translation(value, resolved))

    /** i18next's default value rules: `defaultValue_zero`, the category, `defaultValue`, then the `other` form. */
    private fun defaultValue(
        opt: TranslationOptions,
        lng: String?,
    ): String? {
        val count = opt.count?.toDouble() ?: return opt.defaultValue
        val code = lng ?: "dev"
        val category = i18n.plurals.category(count, code, opt.ordinal)
        val cardinal = i18n.plurals.category(count, code)
        val forms = if (opt.ordinal) opt.ordinalDefaultValues else opt.defaultValues

        fun Map<PluralCategory, String>.present(form: PluralCategory) = this[form]?.takeIf { it.isNotEmpty() }

        if (count == 0.0 && !opt.ordinal) opt.defaultValues.present(PluralCategory.ZERO)?.let { return it }
        forms.present(category)?.let { return it }
        if (opt.ordinal) opt.defaultValues.present(cardinal)?.let { return it }
        return opt.defaultValue ?: forms[PluralCategory.OTHER]
    }

    private fun isValidLookup(value: JsonElement?): Boolean =
        when {
            value == null -> false
            value === JsonNull -> options.returnNull
            value.stringOrNull == "" -> options.returnEmptyString
            else -> true
        }

    // Keys and namespaces.

    private fun nsSeparator(opt: TranslationOptions): String? =
        if (opt.nsSeparator != null) opt.nsSeparator.text else options.nsSeparator

    private fun keySeparator(opt: TranslationOptions): String? =
        if (opt.keySeparator != null) opt.keySeparator.text else options.keySeparator

    /** Splits `ns:key`. A key that reads like a sentence is left alone unless separators were set on purpose. */
    private fun extractFromKey(
        key: String,
        opt: TranslationOptions,
    ): SplitKey {
        val nsSeparator = nsSeparator(opt)
        val keySeparator = keySeparator(opt)
        val namespaces = opt.ns ?: i18n.defaultNamespaces
        if (nsSeparator.isNullOrEmpty() || nsSeparator !in key) return SplitKey(key, namespaces)

        val seemsNaturalLanguage =
            !options.isKeySeparatorSet &&
                opt.keySeparator == null &&
                !options.isNsSeparatorSet &&
                opt.nsSeparator == null &&
                !looksLikeObjectPath(key, nsSeparator, keySeparator.orEmpty())
        if (seemsNaturalLanguage || interpolator(opt).nestingCount(key) > 0) return SplitKey(key, namespaces)

        var parts = key.split(nsSeparator)
        var resultNamespaces = namespaces
        val configured = options.ns ?: i18n.defaultNamespaces
        if (nsSeparator != keySeparator || parts[0] in configured) {
            resultNamespaces = listOf(parts[0])
            parts = parts.drop(1)
        }
        return SplitKey(parts.joinToString(keySeparator ?: nsSeparator), resultNamespaces)
    }

    /** i18next's heuristic: a key with none of ` ,?!;` (other than the separators) is a path, not a sentence. */
    private fun looksLikeObjectPath(
        key: String,
        nsSeparator: String,
        keySeparator: String,
    ): Boolean {
        val stops = " ,?!;".filter { it !in nsSeparator && it !in keySeparator }
        if (stops.isEmpty() || key.none { it in stops }) return true
        val end = if (keySeparator.isEmpty()) -1 else key.indexOf(keySeparator)
        return end > 0 && key.substring(0, end).none { it in stops }
    }

    // Resolve.

    private fun resolve(
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
    ): Resolved {
        val resolved = Resolved(usedKey = keys.lastOrNull().orEmpty())
        for (rawKey in keys) {
            if (isValidLookup(resolved.value)) break
            val (key, searched) = extractFromKey(rawKey, opt)
            resolved.usedKey = key
            val codes =
                opt.lngs ?: i18n.hierarchy(opt.lng ?: state.language, opt.fallbackLng ?: options.fallbackLng)

            for (namespace in searched + options.fallbackNS) {
                if (isValidLookup(resolved.value)) break
                resolved.usedNS = namespace
                for (code in codes) {
                    if (isValidLookup(resolved.value)) break
                    resolved.usedLng = code
                    search(resolved, code, namespace, candidateKeys(key, code, opt), opt)
                }
            }
        }
        return resolved
    }

    // From the most to the least specific candidate; an empty key ends the search.
    private fun search(
        resolved: Resolved,
        code: String,
        namespace: String,
        candidates: List<String>,
        opt: TranslationOptions,
    ) {
        for (candidate in candidates.asReversed()) {
            if (candidate.isEmpty() || isValidLookup(resolved.value)) return
            resolved.exactUsedKey = candidate
            resolved.value =
                i18n.store.getResource(
                    code,
                    namespace,
                    candidate,
                    // Only the call overrides the store's: a clone shares the store, whatever its own separator.
                    keySeparator = if (opt.keySeparator != null) opt.keySeparator.text else i18n.store.keySeparator,
                    ignoreJSONStructure = opt.ignoreJSONStructure ?: i18n.store.ignoreJSONStructure,
                )
        }
    }

    /** Keys from the least to the most specific. */
    private fun candidateKeys(
        key: String,
        code: String,
        opt: TranslationOptions,
    ): List<String> {
        val separator = options.pluralSeparator
        val ordinalPrefix = "${separator}ordinal$separator"
        val contextSeparator = options.contextSeparator.ifEmpty { "_" }
        val count = opt.count?.toDouble()
        val pluralSuffix = count?.let { i18n.plurals.suffix(it, code, opt.ordinal) }
        val context = opt.context?.takeIf { it.isNotEmpty() }
        val keys = mutableListOf(key)
        // The message chooses the plural or context form itself.
        if (options.messageFormat != null) return keys

        fun addPlurals(base: String) {
            if (pluralSuffix == null) return
            // The cardinal spelling of an ordinal suffix (`_ordinal_one` to `_one`), tried right before it.
            if (opt.ordinal && pluralSuffix.startsWith(ordinalPrefix)) {
                keys.add(base + separator + pluralSuffix.removePrefix(ordinalPrefix))
            }
            keys.add(base + pluralSuffix)
            if (!opt.ordinal && count == 0.0) keys.add("$base${separator}zero")
        }

        addPlurals(key)
        if (context != null) {
            val contextKey = "$key$contextSeparator$context"
            keys.add(contextKey)
            addPlurals(contextKey)
        }
        val otherSuffix = (if (opt.ordinal) ordinalPrefix else separator) + "other"
        if (pluralSuffix != null && pluralSuffix != otherSuffix) {
            if (context != null) keys.add(0, "$key$contextSeparator$context$otherSuffix")
            keys.add(0, key + otherSuffix)
        }
        return keys
    }

    // Interpolation and nesting.

    private fun interpolator(opt: TranslationOptions): Interpolator {
        val handler = opt.missingInterpolationHandler ?: options.missingInterpolationHandler
        val onMissing =
            handler?.let {
                { text: String, placeholder: String, expression: String ->
                    it.text(MissingInterpolation(text, placeholder, expression, opt))
                }
            }
        return Interpolator(options.interpolation, options.keySeparator, onMissing)
    }

    /**
     * Formats the text (with the message format, or by interpolating and nesting), then runs the post-processors, which
     * also see texts that skip interpolation.
     */
    private fun extend(
        text: String,
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
        resolved: Resolved,
    ): String {
        val messageFormat = options.messageFormat
        val output =
            when {
                messageFormat != null -> messageFormat.format(text, messageContext(opt, state, resolved))
                opt.skipInterpolation -> text
                else -> interpolate(text, keys, opt, state, resolved.usedLng)
            }
        return postProcess(output, keys, opt, state, resolved)
    }

    private fun messageContext(
        opt: TranslationOptions,
        state: CallState,
        resolved: Resolved,
    ): MessageContext =
        MessageContext(
            key = resolved.usedKey,
            namespace = resolved.usedNS,
            language = opt.lng ?: state.language ?: resolved.usedLng,
            values = options.interpolation.defaultVariables + opt.data(),
            options = opt,
        )

    private fun postProcess(
        text: String,
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
        resolved: Resolved,
    ): String {
        if (!state.applyPostProcessor) return text
        val names = opt.postProcess ?: options.postProcess
        if (names.isEmpty()) return text
        val context =
            PostProcessContext(
                keys = keys,
                language = opt.lng ?: state.language ?: resolved.usedLng,
                options = opt,
                usedKey = resolved.usedKey,
                usedLng = resolved.usedLng,
                usedNS = resolved.usedNS,
                translator = i18n,
            )
        return names.fold(text) { result, name -> i18n.postProcessor(name)?.process(result, context) ?: result }
    }

    private fun interpolate(
        text: String,
        keys: List<String>,
        opt: TranslationOptions,
        state: CallState,
        usedLng: String?,
    ): String {
        val interpolator = interpolator(opt)
        val settings = options.interpolation
        val escape = opt.escapeValue ?: settings.escapeValue
        val data = opt.data()
        val formatting = formatting(opt, data, opt.lng ?: state.language ?: usedLng)

        val nestedBefore = if (settings.skipOnVariables) interpolator.nestingCount(text) else 0
        val result = interpolator.interpolate(text, data, escape, formatting)
        // A value that brings its own `$t(...)` into the text switches nesting off for it.
        if (settings.skipOnVariables && nestedBefore < interpolator.nestingCount(result)) return result

        val inherited = opt.copy(lng = opt.lng ?: state.language ?: usedLng)
        var budget = state.nestingBudget
        return interpolator.nest(result, inherited, escape, formatting) { key, nested ->
            // A key reached again from the key it was nested in ends the recursion (`a` to `b` to `a`).
            if ((state.lastKey == key && opt.context == null) || state.nestingDepth >= MAXIMUM_NESTING_DEPTH) {
                return@nest ""
            }
            val shared = budget ?: Budget(interpolator.maxReplaces).also { budget = it }
            if (!shared.take()) return@nest ""
            val next =
                state.copy(
                    applyPostProcessor = false,
                    nestingBudget = shared,
                    nestingDepth = state.nestingDepth + 1,
                    lastKey = keys.lastOrNull(),
                )
            translate(listOf(key), nested, next).value.interpolationString()
        }
    }

    private fun formatting(
        opt: TranslationOptions,
        data: Map<String, JsonElement>,
        language: String?,
    ): Formatting =
        Formatting { name, value, arguments, variable ->
            val format = i18n.format(name)
            if (format == null || value === JsonNull) return@Formatting null

            val merged = LinkedHashMap(arguments)
            merged.putAll(data)
            opt.lng?.let { merged["lng"] = JsonPrimitive(it) }
            val parameters = (data["formatParams"] as? JsonObject)?.get(variable) as? JsonObject
            parameters?.let(merged::putAll)
            val locale =
                sequenceOf(parameters?.get("locale"), parameters?.get("lng"), merged["locale"], merged["lng"])
                    .firstNotNullOfOrNull { it.stringOrNull } ?: language
            // A formatter that throws leaves the value as it was, as in i18next.
            runCatching { format.format(value, FormatContext(locale, merged, variable)) }.getOrNull()
        }
}
