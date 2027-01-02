// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import io.github.onnerb.i18next.fixtureDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal val localesPath = "$fixtureDirectory/guides/locales"

internal fun suspending(body: suspend CoroutineScope.() -> Unit) {
    runBlocking { withTimeout(30_000) { body() } }
}

/** An instance in English over one `translation` bundle. */
internal fun english(json: String): I18next =
    I18next {
        lng = "en"
        resources = mapOf("en" to mapOf("translation" to ResourceJson.parse(json)))
    }
