// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.InMemoryBackend
import io.github.onnerb.i18next.LanguageUtils
import io.github.onnerb.i18next.Library
import io.github.onnerb.i18next.PluralResolver
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.ResourceStore
import io.github.onnerb.i18next.TranslationOptions
import io.github.onnerb.i18next.http.HttpModule

fun names(): List<String> = listOf(Library.NAME, HttpModule.NAME)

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
