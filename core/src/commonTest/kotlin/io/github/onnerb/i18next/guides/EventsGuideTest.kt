// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.I18nextEvent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

class EventsGuideTest {
    private val logged = mutableListOf<String>()

    private fun log(line: String) {
        logged.add(line)
    }

    @Test
    fun `events`() =
        suspending {
            val i18n = I18next { lng = "en" }
            val scope = this

            val collector =
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    i18n.events.collect { event ->
                        when (event) {
                            is I18nextEvent.LanguageChanged -> log("language: ${event.language}")
                            is I18nextEvent.FailedLoading -> log("failed: ${event.failure.key}")
                            is I18nextEvent.Missing -> log("missing: ${event.missing.key}")
                            else -> Unit
                        }
                    }
                }

            i18n.changeLanguage("pt")
            yield()
            collector.cancelAndJoin()
            assertEquals(listOf("language: pt"), logged)
        }

    @Test
    fun `missing keys`() {
        val i18n =
            I18next {
                lng = "en"
                saveMissing = true
                missingKeyHandler = { missing -> log("${missing.namespace}:${missing.key}=${missing.fallbackValue}") }
            }
        assertEquals("Welcome", i18n.t("title", "defaultValue" to "Welcome"))
        assertEquals(listOf("translation:title=Welcome"), logged)
    }

    @Test
    fun `what a missing key returns`() {
        val i18n =
            I18next {
                lng = "en"
                parseMissingKeyHandler = { key, defaultValue, _ -> defaultValue ?: "?$key?" }
            }
        assertEquals("?title?", i18n.t("title"))
    }
}
