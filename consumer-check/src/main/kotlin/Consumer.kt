// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

import io.github.onnerb.i18next.LanguageUtils
import io.github.onnerb.i18next.Library
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.ResourceStore
import io.github.onnerb.i18next.http.HttpModule

fun names(): List<String> = listOf(Library.NAME, HttpModule.NAME)

fun lookUp(): Any? {
    val store = ResourceStore()
    store.addResourceBundle("pt", "app", ResourceJson.parse("""{"ok":"OK"}"""))
    return LanguageUtils().hierarchy("pt-BR").firstNotNullOfOrNull { store.getResource(it, "app", "ok") }
}
