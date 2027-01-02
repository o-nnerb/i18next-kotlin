// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.InMemoryBackend
import io.github.onnerb.i18next.LanguageUtils
import io.github.onnerb.i18next.PluralResolver
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.ResourceStore
import io.github.onnerb.i18next.TranslationOptions
import io.github.onnerb.i18next.formatters.BuiltInFormats
import io.github.onnerb.i18next.http.HttpBackend
import io.github.onnerb.i18next.icu.IcuMessageFormat

fun http(): I18next = I18next { backend = HttpBackend("https://example.com/i18n") }

fun lookUp(): Any? {
    val store = ResourceStore()
    store.addResourceBundle("pt", "app", ResourceJson.parse("""{"ok":"OK"}"""))
    return LanguageUtils().hierarchy("pt-BR").firstNotNullOfOrNull { store.getResource(it, "app", "ok") }
}

fun pluralKey(count: Double): String = "item" + PluralResolver().suffix(count, "pt-BR")

fun translate(): String = I18next { lng = "pt" }.t("bag:items", TranslationOptions(count = 3))

suspend fun load(): String {
    val i18n = I18next { backend = InMemoryBackend(emptyMap()) }
    i18n.initialize()
    i18n.changeLanguage("pt")
    return i18n.t("hi")
}

fun greet(): String = I18next { lng = "pt" }.t("hi", "name" to "Ana")

fun icu(): I18next = I18next { messageFormat = IcuMessageFormat() }

fun formatted(): String =
    I18next {
        lng = "en-US"
        formats = BuiltInFormats.all
    }.t("total", "amount" to 5, "defaultValue" to "{{amount, currency(USD)}}")
