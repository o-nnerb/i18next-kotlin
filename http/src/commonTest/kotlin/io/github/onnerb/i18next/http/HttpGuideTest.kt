// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.I18next
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The examples of `docs/http.md`. */
class HttpGuideTest {
    private val server = TestServer()
    private val baseUrl = server.url("/app")
    private val apiKey = "secret"
    private val cachePath = temporaryDirectory()

    @AfterTest
    fun stop() = server.close()

    @Test
    fun `loading and caching`() =
        runBlocking<Unit> {
            withTimeout(30_000) {
                server.answer(body = """{"k":"v"}""")
                val i18n =
                    I18next {
                        lng = "pt"
                        backend = httpBackend(baseUrl, headers = mapOf("X-Api-Key" to apiKey))
                    }
                i18n.initialize()

                assertEquals("v", i18n.t("k"))
                assertEquals("/app/locales/pt/translation.json", server.takeRequest().target)

                I18next {
                    backend = httpBackend(baseUrl, cacheDirectory = cachePath)
                }
            }
        }

    @Test
    fun `a missing key is posted with its default value`() =
        runBlocking<Unit> {
            withTimeout(30_000) {
                server.answer(body = "{}")
                server.answer()
                val i18n =
                    I18next {
                        lng = "pt"
                        saveMissing = true
                        backend = httpBackend(baseUrl)
                    }
                i18n.initialize()
                server.takeRequest()

                i18n.t("new.key", "defaultValue" to "Default text")

                val request = server.takeRequest()
                assertEquals("POST", request.method)
                assertEquals("/app/locales/add/pt/translation", request.target)
                assertEquals("""{"new.key":"Default text"}""", request.body)
            }
        }
}
