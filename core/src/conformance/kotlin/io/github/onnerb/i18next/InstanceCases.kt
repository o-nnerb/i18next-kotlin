// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Maps the JSON options of the scenarios that need an instance onto this port's API. The named handlers and
 * post-processors are the ones `scripts/conformance/harness.js` defines.
 */
internal object InstanceCases {
    fun translate(scenario: Scenario): JsonElement {
        val i18n = instance(scenario.init)
        val keys = if (scenario.key is JsonArray) scenario.key.texts else listOf(scenario.key.text)
        val (options, state) = options(scenario.options, CallState(i18n.language))

        if (scenario.options["returnDetails"]?.jsonPrimitive?.boolean == true) {
            val details = i18n.translator.details(keys, options, state)
            return JsonObject(
                mapOf(
                    "res" to details.result,
                    "usedKey" to JsonPrimitive(details.usedKey),
                    "exactUsedKey" to JsonPrimitive(details.exactUsedKey),
                    "usedLng" to JsonPrimitive(details.usedLng),
                    "usedNS" to JsonPrimitive(details.usedNS),
                    "usedParams" to details.usedParams,
                ),
            )
        }
        val value = i18n.translator.translate(keys, options, state).value
        // `t` is text here; these settings make i18next return something else (an object, or null).
        val returnsValues =
            options.returnObjects == true ||
                listOf("returnObjects", "returnNull").any { scenario.init[it] == JsonPrimitive(true) } ||
                "returnedObjectHandler" in scenario.init
        return if (returnsValues) value else JsonPrimitive(value.interpolationString())
    }

    fun exists(scenario: Scenario): JsonElement {
        val i18n = instance(scenario.init)
        val (options, _) = options(scenario.options, CallState(i18n.language))
        return JsonPrimitive(i18n.exists(scenario.key.text, options))
    }

    fun fixedT(scenario: Scenario): JsonElement {
        val i18n = instance(scenario.init)
        val fixed = scenario.options["fixed"]?.jsonObject.orEmpty()
        val call =
            scenario.options["call"]?.let { options(it.jsonObject, CallState(i18n.language)).first }
                ?: TranslationOptions()
        val translate =
            i18n.getFixedT(
                lng = fixed["lng"]?.text,
                ns = fixed["ns"]?.let(::strings),
                keyPrefix = fixed["keyPrefix"]?.text,
                lngs = fixed["lngs"]?.let(::strings),
            )
        val keys = if (scenario.key is JsonArray) scenario.key.texts else listOf(scenario.key.text)
        return JsonPrimitive(translate(keys, call))
    }

    fun dir(scenario: Scenario): JsonElement {
        val code = (scenario.key as JsonPrimitive).contentOrNull
        return JsonPrimitive(instance(scenario.init).dir(code).name.lowercase())
    }

    fun resolvedLanguage(scenario: Scenario): JsonElement {
        val i18n = instance(scenario.init)
        scenario.options["changeTo"]?.let { i18n.setLanguage(it.stringValue) }
        return JsonPrimitive(i18n.resolvedLanguage)
    }

    fun hasLoadedNamespace(scenario: Scenario): JsonElement {
        val lng = scenario.options["lng"]?.stringValue
        return JsonPrimitive(instance(scenario.init).hasLoadedNamespace(scenario.key.text, lng))
    }

    /** Runs `t` and records every key the `missingKeyHandler` receives. */
    fun missing(scenario: Scenario): JsonElement {
        val calls = mutableListOf<JsonElement>()
        val i18n =
            instance(scenario.init) {
                missingKeyHandler = { missing ->
                    calls.add(
                        JsonObject(
                            mapOf(
                                "languages" to JsonArray(missing.languages.map(::JsonPrimitive)),
                                "namespace" to JsonPrimitive(missing.namespace),
                                "key" to JsonPrimitive(missing.key),
                                "fallbackValue" to JsonPrimitive(missing.fallbackValue),
                                "isUpdate" to JsonPrimitive(missing.isUpdate),
                            ),
                        ),
                    )
                }
            }
        val keys = if (scenario.key is JsonArray) scenario.key.texts else listOf(scenario.key.text)
        val (options, state) = options(scenario.options, CallState(i18n.language))
        val result = i18n.translator.translate(keys, options, state).value
        return JsonObject(mapOf("result" to result, "calls" to JsonArray(calls)))
    }

    /** Runs the steps of a `session` scenario (see harness.js) and answers with one entry per step. */
    fun session(scenario: Scenario): JsonElement {
        val instances = mutableMapOf("i18n" to instance(scenario.init))
        val steps = scenario.options.getValue("steps").jsonArray
        return JsonArray(steps.map { run(instances, it.jsonArray) })
    }

    private fun run(
        instances: MutableMap<String, I18next>,
        step: JsonArray,
    ): JsonElement {
        val target = instances.getValue(step[0].text)
        val arguments = (step.getOrNull(2) as? JsonArray).orEmpty()

        fun argument(index: Int): JsonElement = arguments.getOrNull(index) ?: JsonNull

        fun text(index: Int): String = argument(index).text

        fun call(): TranslationOptions =
            (argument(1) as? JsonObject)?.let { options(it, CallState(target.language)).first } ?: TranslationOptions()

        when (val method = step[1].text) {
            "cloneInstance" -> {
                val settings = (argument(0) as? JsonObject).orEmpty()
                val fork = settings["forkResourceStore"] == JsonPrimitive(true)
                instances[step[3].text] =
                    target.cloneInstance(forkResourceStore = fork) {
                        for ((name, value) in settings - "forkResourceStore") apply(name, value)
                    }
            }

            "t" -> {
                return JsonPrimitive(target.t(text(0), call()))
            }

            "exists" -> {
                return JsonPrimitive(target.exists(text(0), call()))
            }

            "language" -> {
                return JsonPrimitive(target.language)
            }

            "languages" -> {
                return JsonArray(target.languages.map(::JsonPrimitive))
            }

            "resolvedLanguage" -> {
                return JsonPrimitive(target.resolvedLanguage)
            }

            "changeLanguage" -> {
                target.setLanguage(argument(0).stringValue)
            }

            "addResource" -> {
                target.store.addResource(text(0), text(1), text(2), argument(3))
            }

            "addResources" -> {
                target.store.addResources(text(0), text(1), argument(2).jsonObject)
            }

            "addResourceBundle" -> {
                target.store.addResourceBundle(
                    text(0),
                    text(1),
                    argument(2),
                    deep = argument(3) == JsonPrimitive(true),
                    overwrite = argument(4) == JsonPrimitive(true),
                )
            }

            "removeResourceBundle" -> {
                target.store.removeResourceBundle(text(0), text(1))
            }

            "getResource" -> {
                return target.store.getResource(text(0), text(1), text(2)) ?: JsonNull
            }

            "getResourceBundle" -> {
                return target.store.getResourceBundle(text(0), text(1)) ?: JsonNull
            }

            "hasResourceBundle" -> {
                return JsonPrimitive(target.hasResourceBundle(text(0), text(1)))
            }

            "getDataByLanguage" -> {
                return target.getDataByLanguage(text(0))?.let(::JsonObject) ?: JsonNull
            }

            "hasLanguageSomeTranslations" -> {
                return JsonPrimitive(target.store.hasLanguageSomeTranslations(text(0)))
            }

            "toJSON" -> {
                return JsonObject(target.store.data.mapValues { JsonObject(it.value) })
            }

            "hydrate" -> {
                val resources =
                    (argument(0) as? JsonObject)?.mapValues { it.value.jsonObject as Map<String, JsonElement> }
                target.hydrate(resources, argument(1).stringValue)
            }

            "usePostProcessor" -> {
                val name = text(0)
                target.addPostProcessor(name, postProcessors[name] ?: lateProcessors.getValue(name))
            }

            else -> {
                error("unsupported session method $method")
            }
        }
        return JsonNull
    }

    /** The post-processors `harness.js` lets a session register after the instance exists. */
    private val lateProcessors =
        mapOf(
            "angle" to PostProcessor { value, _ -> "<$value>" },
            "question" to PostProcessor { value, _ -> "$value?" },
        )

    private fun instance(
        init: JsonObject,
        configure: I18nextOptions.() -> Unit = {},
    ): I18next {
        val i18n =
            I18next {
                for ((name, value) in init) apply(name, value)
                configure()
            }
        for ((name, processor) in postProcessors) i18n.addPostProcessor(name, processor)
        return i18n
    }

    private fun I18nextOptions.apply(
        name: String,
        value: JsonElement,
    ) {
        when (name) {
            "initAsync", "debug" -> Unit
            "lng" -> lng = value.text
            "fallbackLng" -> fallbackLng = fallbacks(value)
            "ns" -> ns = strings(value)
            "defaultNS" -> defaultNS = strings(value)
            "fallbackNS" -> fallbackNS = strings(value)
            "resources" -> resources = value.jsonObject.mapValues { it.value.jsonObject }
            "keySeparator" -> keySeparator = separator(value)
            "nsSeparator" -> nsSeparator = separator(value)
            "contextSeparator" -> contextSeparator = value.text
            "pluralSeparator" -> pluralSeparator = value.text
            "returnEmptyString" -> returnEmptyString = value.flag
            "returnObjects" -> returnObjects = value.flag
            "returnNull" -> returnNull = value.flag
            "saveMissing" -> saveMissing = value.flag
            "saveMissingPlurals" -> saveMissingPlurals = value.flag
            "updateMissing" -> updateMissing = value.flag
            "missingKeyNoValueFallbackToKey" -> missingKeyNoValueFallbackToKey = value.flag
            "saveMissingTo" -> saveMissingTo = SaveMissingTo.valueOf(value.text.uppercase())
            "appendNamespaceToMissingKey" -> appendNamespaceToMissingKey = value.flag
            "missingInterpolationHandler" -> missingInterpolationHandler = missingHandler(value.text)
            "returnedObjectHandler" -> returnedObjectHandler = objectHandler(value.text)
            "joinArrays" -> joinArrays = value.text
            "postProcess" -> postProcess = if (value == JsonPrimitive("")) emptyList() else strings(value)
            "supportedLngs" -> supportedLngs = strings(value)
            "nonExplicitSupportedLngs" -> nonExplicitSupportedLngs = value.flag
            "lowerCaseLng" -> lowerCaseLng = value.flag
            "cleanCode" -> cleanCode = value.flag
            "interpolation" -> interpolation { for ((key, setting) in value.jsonObject) apply(key, setting) }
            else -> error("unsupported init option $name")
        }
    }

    private fun InterpolationOptions.apply(
        name: String,
        value: JsonElement,
    ) {
        when (name) {
            "escapeValue" -> escapeValue = value.flag
            "prefix" -> prefix = value.text
            "suffix" -> suffix = value.text
            "unescapePrefix" -> unescapePrefix = value.text
            "unescapeSuffix" -> unescapeSuffix = value.text
            "maxReplaces" -> maxReplaces = value.jsonPrimitive.int
            "skipOnVariables" -> skipOnVariables = value.flag
            "useRawValueToEscape" -> useRawValueToEscape = value.flag
            "defaultVariables" -> defaultVariables = value.jsonObject
            else -> error("unsupported interpolation option $name")
        }
    }

    // Option names that i18next treats as settings rather than interpolation variables.
    private val settings = setOf("interpolationDefaults", "defaultVariables")

    private fun options(
        fields: JsonObject,
        initial: CallState,
    ): Pair<TranslationOptions, CallState> {
        var options = TranslationOptions()
        var state = initial
        val variables = LinkedHashMap<String, JsonElement>()
        val forms = HashMap<PluralCategory, String>()
        val ordinalForms = HashMap<PluralCategory, String>()

        for ((name, value) in fields) {
            val primitive = value as? JsonPrimitive
            when (name) {
                "lng" -> {
                    options = options.copy(lng = value.text)
                }

                "lngs" -> {
                    options = options.copy(lngs = strings(value))
                }

                "fallbackLng" -> {
                    options = options.copy(fallbackLng = fallbacks(value))
                }

                "keySeparator" -> {
                    options = options.copy(keySeparator = separatorSetting(value))
                }

                "nsSeparator" -> {
                    options = options.copy(nsSeparator = separatorSetting(value))
                }

                "ignoreJSONStructure" -> {
                    options = options.copy(ignoreJSONStructure = value.flag)
                }

                "returnObjects" -> {
                    options = options.copy(returnObjects = value.flag)
                }

                "joinArrays" -> {
                    if (primitive?.isString == true) options = options.copy(joinArrays = value.text)
                    if (value == JsonPrimitive(false)) state = state.copy(joinArraysDisabled = true)
                }

                "returnDetails" -> {
                    Unit
                }

                "keyPrefix" -> {
                    options = options.copy(keyPrefix = value.text)
                }

                "missingInterpolationHandler" -> {
                    options = options.copy(missingInterpolationHandler = missingHandler(value.text))
                }

                "missingKeyNoValueFallbackToKey" -> {
                    options = options.copy(missingKeyNoValueFallbackToKey = value.flag)
                }

                "skipInterpolation" -> {
                    options = options.copy(skipInterpolation = value.flag)
                }

                // `''` is falsy in i18next, so it falls back to the instance's list.
                "postProcess" -> {
                    if (value != JsonPrimitive("")) options = options.copy(postProcess = strings(value))
                }

                "ns" -> {
                    options = options.copy(ns = strings(value))
                }

                // Only a number picks a plural; a text is just a variable.
                "count" -> {
                    if (primitive != null && !primitive.isString) {
                        options = options.copy(count = primitive.double)
                    } else {
                        variables[name] = value
                    }
                }

                "ordinal" -> {
                    options = options.copy(ordinal = value.flag)
                }

                "context" -> {
                    options = options.copy(context = value.interpolationString())
                }

                "defaultValue" -> {
                    options = options.copy(defaultValue = value.stringOrNull)
                }

                "replace" -> {
                    variables.putAll(value.jsonObject)
                }

                "interpolation" -> {
                    for ((key, flag) in value.jsonObject) {
                        check(key == "escapeValue") { "unsupported call interpolation option $key" }
                        options = options.copy(escapeValue = flag.flag)
                    }
                }

                else -> {
                    check(name !in settings) { "unsupported option $name" }
                    if (name.startsWith("defaultValue_") && primitive?.isString == true) {
                        val form = name.removePrefix("defaultValue_")
                        val category = PluralCategory.valueOf(form.removePrefix("ordinal_").uppercase())
                        (if (form.startsWith("ordinal_")) ordinalForms else forms)[category] = primitive.content
                    } else {
                        variables[name] = value
                    }
                }
            }
        }
        return options.copy(variables = variables, defaultValues = forms, ordinalDefaultValues = ordinalForms) to state
    }

    private val postProcessors =
        mapOf(
            "uppercase" to PostProcessor { value, _ -> value.uppercase() },
            "wrap" to PostProcessor { value, _ -> "[$value]" },
            "bang" to PostProcessor { value, _ -> "$value!" },
            "keyed" to PostProcessor { value, context -> value + "@" + context.keys.joinToString("|") },
            "noop" to PostProcessor { _, _ -> null },
            "times" to
                PostProcessor { value, context ->
                    val times = (context.options.variables["times"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 1
                    List(maxOf(times, 1)) { value }.joinToString("-")
                },
        )

    private fun missingHandler(name: String): MissingInterpolationHandler =
        when (name) {
            "bracket" -> MissingInterpolationHandler { "[${it.expression.trim()}]" }
            "html" -> MissingInterpolationHandler { "<b>${it.expression.trim()}</b>" }
            "nothing", "number" -> MissingInterpolationHandler { null }
            "placeholder" -> MissingInterpolationHandler { it.placeholder }
            else -> error("unsupported missingInterpolationHandler $name")
        }

    private fun objectHandler(name: String): ReturnedObjectHandler =
        when (name) {
            "describe" -> {
                ReturnedObjectHandler { key, value, options ->
                    val count = (value as? JsonArray)?.size ?: (value as JsonObject).size
                    JsonPrimitive("object:$key:$count:${options.ns.orEmpty().joinToString(",")}")
                }
            }

            "passthrough" -> {
                ReturnedObjectHandler { _, value, _ -> value }
            }

            "firstOfArray" -> {
                ReturnedObjectHandler { _, value, _ -> (value as? JsonArray)?.firstOrNull() ?: JsonNull }
            }

            else -> {
                error("unsupported returnedObjectHandler $name")
            }
        }

    fun fallbacks(value: JsonElement): FallbackLanguages =
        when (value) {
            JsonNull -> {
                FallbackLanguages.None
            }

            is JsonArray -> {
                FallbackLanguages.Languages(value.texts)
            }

            is JsonObject -> {
                FallbackLanguages.PerLanguage(value.mapValues { strings(it.value) })
            }

            is JsonPrimitive -> {
                if (value.isString) {
                    FallbackLanguages.of(value.content)
                } else {
                    FallbackLanguages.None.also { check(!value.boolean) }
                }
            }
        }

    private fun separator(value: JsonElement): String? = if (value == JsonPrimitive(false)) null else value.text

    private fun separatorSetting(value: JsonElement): SeparatorSetting =
        separator(value)?.let(SeparatorSetting::Custom) ?: SeparatorSetting.Disabled

    private fun strings(value: JsonElement): List<String> =
        if (value is JsonArray) value.jsonArray.map { it.text } else listOf(value.text)

    private val JsonElement.stringValue: String?
        get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private val JsonElement.flag: Boolean
        get() = jsonPrimitive.boolean
}
