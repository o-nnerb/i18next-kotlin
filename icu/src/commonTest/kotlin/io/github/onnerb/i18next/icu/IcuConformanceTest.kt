// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.TranslationOptions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A scenario of `icu-fixtures.json`: a call to `t`, and what i18next with the i18next-icu plugin answers. */
internal class IcuCase(
    private val record: JsonObject,
) {
    val id = record.getValue("id").jsonPrimitive.content
    private val init = record.getValue("init").jsonObject
    private val plugin = record.getValue("plugin").jsonObject
    val language = init.getValue("lng").jsonPrimitive.content
    val key = record.getValue("key").jsonPrimitive.content
    val call = record.getValue("options").jsonObject
    val expected: JsonElement = record.getValue("expected")

    private val resources =
        init.getValue("resources").jsonObject.mapValues { (_, namespaces) -> namespaces.jsonObject.toMap() }

    val message: String =
        ((resources[language]?.get("translation") as? JsonObject)?.get(key) as? JsonPrimitive)?.content ?: key

    private val messageFormat: IcuMessageFormat
        get() {
            val formats = plugin["formats"] as? JsonObject

            fun group(name: String): Map<String, Map<String, JsonElement>> =
                (formats?.get(name) as? JsonObject)?.mapValues { it.value.jsonObject }.orEmpty()

            val describes = plugin["parseErrorHandler"] == JsonPrimitive("describe")
            return IcuMessageFormat(
                styles = IcuStyles(group("number"), group("date"), group("time")),
                escapeVariables = plugin["escapeVariables"] == JsonPrimitive(true),
                requiresOtherClause = plugin["requiresOtherClause"] != JsonPrimitive(false),
                errorHandler =
                    if (describes) IcuErrorHandler { _, message, context -> "error:${context.key}:$message" } else null,
            )
        }

    /** What the port answers a message it can't format with. */
    val failure: String
        get() = if (plugin["parseErrorHandler"] == JsonPrimitive("describe")) "error:$key:$message" else message

    // `translate`, so that objects and arrays can be told from text.
    fun run(): JsonElement {
        val i18n =
            I18next {
                lng = language
                resources = this@IcuCase.resources
                messageFormat = this@IcuCase.messageFormat
                (init["interpolation"] as? JsonObject)?.get("defaultVariables")?.let {
                    interpolation { defaultVariables = it.jsonObject }
                }
            }
        val values = LinkedHashMap<String, JsonElement>(call)
        (values.remove("replace") as? JsonObject)?.let(values::putAll)

        // `count` picks a plural only when it is a number, as inline options do.
        val count = (values["count"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
        if (count != null) values.remove("count")
        val options =
            TranslationOptions(
                count = count,
                context = (values.remove("context") as? JsonPrimitive)?.content,
                defaultValue = (values.remove("defaultValue") as? JsonPrimitive)?.content,
                joinArrays = (values.remove("joinArrays") as? JsonPrimitive)?.content,
                variables = values,
            )
        values.remove("returnObjects")
        return i18n.translate(key, options)
    }
}

// Newer ICU releases put a narrow no-break space before `PM`, older ones a plain space. A lone argument that is a
// boolean comes out of the plugin as a boolean, which `t` prints the same.
private fun normalized(value: JsonElement): JsonElement =
    if (value is JsonPrimitive && value !is JsonNull) {
        JsonPrimitive(value.content.replace('\u202F', ' ').replace('\u00A0', ' '))
    } else {
        value
    }

// Number options the platforms' formatters don't have: units, compact, scientific and engineering notation, and
// currency names and narrow symbols.
private val unsupported =
    Regex(
        """::[^}]*(measure-unit|unit/|compact-|\bKK?\b|scientific|engineering|\bEE?[+?!]*0|unit-width-narrow|""" +
            """unit-width-full-name)""",
    )

/** Where the port answers differently on purpose, or can't do what `Intl` does. */
private fun knownDifference(scenario: IcuCase): String? =
    when {
        scenario.expected is JsonArray && scenario.key == "k" -> {
            "the plugin hands back a list of pieces for a boolean; the port prints the text"
        }

        ", date" in scenario.message && scenario.call["d"] == JsonPrimitive("2023-11-14") -> {
            "the built-in date formatter also reads ISO 8601"
        }

        else -> {
            platformDifference(scenario)
        }
    }

/** What the platform's formatters write differently from Apple's ICU, which recorded the scenarios. */
internal expect fun platformDifference(scenario: IcuCase): String?

/** The messages whose options the platform's formatters don't have. */
internal expect fun platformUnsupported(scenario: IcuCase): Boolean

private val cases: List<IcuCase> by lazy {
    Json.parseToJsonElement(fixture("icu-fixtures.json")).jsonArray.map { IcuCase(it.jsonObject) }
}

class IcuConformanceTest {
    // A listed difference that starts matching must come off the list, or the list rots.
    @Test
    fun knownDifferencesStillDiffer() {
        val stale =
            cases.filter { scenario ->
                knownDifference(scenario) != null && platformDifference(scenario) == null &&
                    normalized(scenario.run()) == normalized(scenario.expected)
            }
        assertEquals(emptyList(), stale.map { it.id })
    }

    @Test
    fun matchesI18nextIcu() {
        assertTrue(cases.size > 4000)
        val different =
            cases.filter { scenario ->
                val wanted =
                    if (unsupported.containsMatchIn(scenario.message) || platformUnsupported(scenario)) {
                        JsonPrimitive(scenario.failure)
                    } else {
                        scenario.expected
                    }
                knownDifference(scenario) == null && normalized(scenario.run()) != normalized(wanted)
            }
        val report =
            different.take(40).joinToString("\n") {
                "${it.id} ${it.message}\n   i18next: ${it.expected}\n   port:    ${it.run()}"
            }
        assertEquals(0, different.size, "${different.size} of ${cases.size}\n$report")
    }
}
