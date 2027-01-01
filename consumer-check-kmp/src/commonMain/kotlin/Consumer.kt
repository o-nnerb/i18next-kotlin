// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.http.httpBackend
import io.github.onnerb.i18next.icu.IcuMessageFormat

fun greet(name: String): String {
    val i18n =
        I18next {
            lng = "pt"
            resources = mapOf("pt" to mapOf("translation" to ResourceJson.parse("""{"hi":"Oi, {{name}}"}""")))
        }
    return i18n.t("hi", "name" to name)
}

fun count(files: Int): String {
    val i18n =
        I18next {
            lng = "en"
            messageFormat = IcuMessageFormat()
            val bundle = ResourceJson.parse("""{"f":"{n, plural, one {# file} other {# files}}"}""")
            resources = mapOf("en" to mapOf("translation" to bundle))
        }
    return i18n.t("f", "n" to files)
}

fun cdn(): Backend = httpBackend("https://cdn.example.com/app")
