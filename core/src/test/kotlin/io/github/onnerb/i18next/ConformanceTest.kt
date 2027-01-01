// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Runs the scenarios of `conformance/core.json` (taken from the i18next test suite, with the answers i18next itself
 * gave) against this port. Only the kinds of the phases ported so far run.
 */
class ConformanceTest {
    private val scenarios: List<Scenario> by lazy {
        val text = checkNotNull(javaClass.getResource("/conformance/core.json")).readText()
        ResourceJson
            .parse(text)
            .jsonArray
            .map { Scenario(it.jsonObject) }
    }

    /** Cases where this port deliberately answers differently. One that starts matching fails the run. */
    private val knownDifferences =
        mapOf(
            "languageUtils/formatCode#11" to
                "JavaScriptCore's ICU rejects the tag and i18next keeps it; the CLDR registers `sgn-BE-FR` as `sfb`",
            "translate/arrayOfKeys#11" to
                "i18next returns undefined for an empty array of keys; here `t` always returns a text",
            "session/clone/after-original-changed-language#0" to
                "i18next starts a clone in the `lng` the original was configured with; here in the language it is in",
            "session/clone/language-options-follow-the-clone#0" to
                "i18next gives a clone the original's language settings; here the clone's options apply",
        )

    @Test
    fun `every scenario is there`() {
        assertEquals(COUNTS, scenarios.groupingBy { it.kind }.eachCount())
    }

    @TestFactory
    fun `matches i18next`(): List<DynamicTest> =
        scenarios.map { scenario ->
            DynamicTest.dynamicTest("${scenario.id} ${scenario.key}") {
                val reason = knownDifferences[scenario.id]
                if (reason == null) {
                    assertEquals(scenario.expected, run(scenario))
                } else {
                    assertNotEquals(scenario.expected, run(scenario), "no longer differs: $reason")
                }
            }
        }

    private fun run(scenario: Scenario): JsonElement {
        val utils by lazy { languageUtils(scenario.init) }
        return when (scenario.kind) {
            "formatCode" -> {
                JsonPrimitive(utils.format(scenario.key.text))
            }

            "languagePart" -> {
                JsonPrimitive(utils.languagePart(scenario.key.text))
            }

            "bestMatch" -> {
                JsonPrimitive(utils.bestMatch(scenario.key.texts))
            }

            "resolveHierarchy" -> {
                expectOnly(scenario.options, "fallbackLng")
                val fallback = scenario.options["fallbackLng"]?.let(InstanceCases::fallbacks) ?: utils.fallbackLng
                JsonArray(utils.hierarchy(scenario.key.text, fallback).map(::JsonPrimitive))
            }

            "dir" -> {
                InstanceCases.dir(scenario)
            }

            "resolvedLanguage" -> {
                InstanceCases.resolvedLanguage(scenario)
            }

            "hasLoadedNamespace" -> {
                InstanceCases.hasLoadedNamespace(scenario)
            }

            "missing" -> {
                InstanceCases.missing(scenario)
            }

            "session" -> {
                InstanceCases.session(scenario)
            }

            "pluralSuffix" -> {
                expectOnly(scenario.options, "count", "ordinal")
                val suffix =
                    PluralResolver().suffix(
                        scenario.options
                            .getValue("count")
                            .jsonPrimitive
                            .double,
                        scenario.key.text,
                        scenario.options["ordinal"]?.jsonPrimitive?.boolean ?: false,
                    )
                JsonPrimitive(suffix)
            }

            "t" -> {
                InstanceCases.translate(scenario)
            }

            "exists" -> {
                InstanceCases.exists(scenario)
            }

            "fixedT" -> {
                InstanceCases.fixedT(scenario)
            }

            "getResource" -> {
                getResource(scenario)
            }

            "getDataByLanguage" -> {
                store(scenario.init).getDataByLanguage(scenario.key.text)?.let(::JsonObject) ?: JsonNull
            }

            else -> {
                error("unsupported kind ${scenario.kind}")
            }
        }
    }

    private fun getResource(scenario: Scenario): JsonElement {
        expectOnly(scenario.options, "keySeparator", "ignoreJSONStructure")
        val store = store(scenario.init)
        val (lng, ns, key) = scenario.key.texts
        val separator = scenario.options["keySeparator"]
        return store.getResource(
            lng,
            ns,
            key,
            keySeparator =
                when {
                    separator == null -> store.keySeparator
                    separator.jsonPrimitive.isString -> separator.text
                    else -> null.also { check(!separator.jsonPrimitive.boolean) }
                },
            ignoreJSONStructure =
                scenario.options["ignoreJSONStructure"]?.jsonPrimitive?.boolean ?: store.ignoreJSONStructure,
        ) ?: JsonNull
    }

    private fun store(init: JsonObject): ResourceStore {
        val resources = init["resources"]?.jsonObject.orEmpty()
        return ResourceStore(resources.mapValues { it.value.jsonObject })
    }

    private fun languageUtils(init: JsonObject): LanguageUtils {
        expectOnly(
            init,
            "fallbackLng",
            "load",
            "lowerCaseLng",
            "cleanCode",
            "supportedLngs",
            "nonExplicitSupportedLngs",
            "resources",
            "lng",
        )
        return LanguageUtils(
            fallbackLng = init["fallbackLng"]?.let(InstanceCases::fallbacks) ?: FallbackLanguages.None,
            load =
                when (val load = init["load"]?.text) {
                    null, "all" -> LoadStrategy.ALL
                    "currentOnly" -> LoadStrategy.CURRENT_ONLY
                    "languageOnly" -> LoadStrategy.LANGUAGE_ONLY
                    else -> error("unsupported load $load")
                },
            lowerCaseLng = init["lowerCaseLng"]?.jsonPrimitive?.boolean ?: false,
            cleanCode = init["cleanCode"]?.jsonPrimitive?.boolean,
            // i18next's instance always supports `cimode`.
            supportedLngs = init["supportedLngs"]?.texts?.let { if ("cimode" in it) it else it + "cimode" },
            nonExplicitSupportedLngs = init["nonExplicitSupportedLngs"]?.jsonPrimitive?.boolean ?: false,
        )
    }

    private fun expectOnly(
        fields: JsonObject,
        vararg names: String,
    ) {
        check(fields.keys.all { it in names }) { "unsupported options ${fields.keys - names.toSet()}" }
    }

    private companion object {
        val COUNTS =
            mapOf(
                "formatCode" to 390,
                "languagePart" to 15,
                "bestMatch" to 46,
                "resolveHierarchy" to 71,
                "dir" to 31,
                "getResource" to 24,
                "getDataByLanguage" to 8,
                "pluralSuffix" to 852,
                "t" to 651,
                "exists" to 19,
                "fixedT" to 24,
                "missing" to 45,
                "resolvedLanguage" to 12,
                "hasLoadedNamespace" to 8,
                "session" to 30,
            )
    }
}

internal class Scenario(
    fields: JsonObject,
) {
    val id = fields.getValue("id").jsonPrimitive.content
    val kind = fields.getValue("kind").jsonPrimitive.content
    val init = fields["init"]?.jsonObject ?: JsonObject(emptyMap())
    val key = fields["key"] ?: JsonNull
    val options = fields["options"]?.jsonObject ?: JsonObject(emptyMap())
    private val recorded = fields["expected"] ?: JsonNull

    /** `t` returns a text here, where JavaScript returns the number or boolean a resource holds. */
    val expected: JsonElement =
        if (kind == "t" && recorded is JsonPrimitive && !recorded.isString && recorded != JsonNull) {
            JsonPrimitive(recorded.content)
        } else {
            recorded
        }
}

internal val JsonElement.text: String
    get() = jsonPrimitive.also { check(it.isString) }.content

internal val JsonElement.texts: List<String>
    get() = jsonArray.map { it.text }
