// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.http.httpBackend

fun greet(name: String): String {
    val i18n =
        I18next {
            lng = "pt"
            resources = mapOf("pt" to mapOf("translation" to ResourceJson.parse("""{"hi":"Oi, {{name}}"}""")))
        }
    return i18n.t("hi", "name" to name)
}

fun cdn(): Backend = httpBackend("https://cdn.example.com/app")
