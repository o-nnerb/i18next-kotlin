// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package check.app

import io.github.onnerb.i18next.FallbackLanguages
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.SystemLanguageDetector
import io.github.onnerb.i18next.TranslationOptions
import io.github.onnerb.i18next.formatters.BuiltInFormats
import io.github.onnerb.i18next.http.HttpBackend
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** What an app does with the library, answering with texts that the test can compare. */
object Smoke {
    /** Plurals and language aliases come from tables packaged with the library. */
    fun translate(): List<String> {
        val bundle =
            ResourceJson.parse(
                """{"item_one":"{{count}} artículo","item_many":"{{count}} de artículos","item_other":"{{count}} artículos",
                    "hi":"Hola, {{name}}","nested":"${'$'}t(hi) :)"}""",
            )
        val i18n =
            I18next {
                lng = "es-AR"
                fallbackLng = FallbackLanguages.of("es")
                resources = mapOf("es" to mapOf("translation" to bundle))
            }
        val name = TranslationOptions(variables = mapOf("name" to JsonPrimitive("Ana")))
        return listOf(
            i18n.t("item", TranslationOptions(count = 1)),
            i18n.t("item", TranslationOptions(count = 3)),
            i18n.t("item", TranslationOptions(count = 1_000_000)),
            i18n.t("nested", name),
            i18n.languageUtils.format("iw-IL"),
        )
    }

    /** The formatters use Android's own locale data, and look up its date patterns at run time. */
    fun format(): List<String> {
        val templates =
            listOf(
                "{{v, number(maximumFractionDigits: 1)}}",
                "{{v, currency(EUR)}}",
                "{{v, number(style: percent)}}",
                "{{when, datetime(dateStyle: long; timeZone: UTC)}}",
                "{{when, datetime(year: numeric; month: long; day: numeric; timeZone: UTC)}}",
                "{{when, datetime(hour: 2-digit; minute: 2-digit; hourCycle: h23; timeZone: UTC)}}",
                "{{v, relativetime(day)}}",
                "{{names, list}}",
            )
        val i18n =
            I18next {
                lng = "en-US"
                formats = BuiltInFormats.all
            }
        val values =
            mapOf(
                "v" to JsonPrimitive(1234.56),
                "when" to JsonPrimitive(1_700_000_000_000),
                "names" to JsonArray(listOf(JsonPrimitive("Ana"), JsonPrimitive("Bia"))),
            )
        return templates.map { i18n.t("missing", TranslationOptions(variables = values, defaultValue = it)) }
    }

    /** Loads from [url], then again once [stop] has taken the server away, from the copy kept in [cache]. */
    fun load(
        url: String,
        cache: File,
        stop: () -> Unit,
    ): List<String> =
        runBlocking {
            val i18n =
                I18next {
                    lng = "pt-BR"
                    backend = HttpBackend(url, cacheDirectory = cache)
                }
            i18n.initialize()
            val first = i18n.t("k")
            stop()
            val report = i18n.reloadResources()
            listOf(first, i18n.t("k"), report.isComplete.toString())
        }

    fun systemLanguage(): List<String> = runBlocking { SystemLanguageDetector().detect() }
}
