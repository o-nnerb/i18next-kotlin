// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.BackendNotFoundException
import io.github.onnerb.i18next.BackendOptions
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.InvalidBackendKeyException
import io.github.onnerb.i18next.ResourceJson
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

private const val BUNDLE = """{"k":"from the server"}"""

/** What the backend of every platform does. */
class HttpContractTest {
    private val server = TestServer()
    private val parsed = ResourceJson.parse(BUNDLE)

    @AfterTest
    fun stop() = server.close()

    private fun test(body: suspend () -> Unit) {
        runBlocking { withTimeout(30_000) { body() } }
    }

    @Test
    fun `loads bundles and translates`() =
        test {
            server.answer(body = BUNDLE)
            val i18n =
                I18next {
                    lng = "pt"
                    backend = httpBackend(server.url("/app"), headers = mapOf("X-Api-Key" to "secret"))
                }

            i18n.initialize()

            assertEquals("from the server", i18n.t("k"))
            val request = server.takeRequest()
            assertEquals("/app/locales/pt/translation.json", request.target)
            assertEquals("application/json", request.headers["accept"])
            assertEquals("secret", request.headers["x-api-key"])
        }

    @Test
    fun `language and namespace stay where they are put`() =
        test {
            server.answer(body = BUNDLE)
            val backend = httpBackend(server.url("/app/"), loadPath = "{{ns}}.json?lng={{lng}}&v=1")

            backend.read("pt&x=1", "a b?#%")

            assertEquals("/app/a%20b%3F%23%25.json?lng=pt%26x%3D1&v=1", server.takeRequest().target)
            for (component in listOf("..", ".", "a/b", "")) {
                assertFailsWith<InvalidBackendKeyException> { backend.read(component, "translation") }
            }
        }

    @Test
    fun `statuses are final or transient`() =
        test {
            val backend = httpBackend(server.url("/app"))
            server.answer(404)
            assertFailsWith<BackendNotFoundException> { backend.read("pt", "ns") }
            for (status in listOf(429, 503)) {
                server.answer(status)
                assertEquals(status, assertFailsWith<HttpTransientException> { backend.read("pt", "ns") }.statusCode)
            }
            server.answer(403)
            assertEquals(403, assertFailsWith<HttpStatusException> { backend.read("pt", "ns") }.statusCode)
        }

    @Test
    fun `transient errors are retried until one succeeds`() =
        test {
            server.answer(500)
            server.answer(body = BUNDLE)
            val i18n =
                I18next {
                    lng = "pt"
                    backend = httpBackend(server.url("/app"))
                    backendOptions = BackendOptions(retryDelayMillis = 1)
                }

            assertEquals(true, i18n.initialize().isComplete)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `a response that is too large or not JSON is refused`() =
        test {
            val small = httpBackend(server.url("/app"), maximumResponseBytes = 8)
            server.answer(body = BUNDLE)
            assertFailsWith<HttpResponseTooLargeException> { small.read("pt", "ns") }
            server.answer(body = "<html>")
            assertFailsWith<HttpInvalidResponseException> { httpBackend(server.url("/app")).read("pt", "ns") }
        }

    @Test
    fun `a redirect to another origin does not take the custom headers`() =
        test {
            val other = TestServer()
            try {
                other.answer(body = BUNDLE)
                server.answer(302, headers = mapOf("Location" to other.url("/moved")))
                val backend = httpBackend(server.url("/app"), headers = mapOf("X-Api-Key" to "secret"))

                assertEquals(parsed, backend.read("pt", "translation"))

                assertEquals("secret", server.takeRequest().headers["x-api-key"])
                assertNull(other.takeRequest().headers["x-api-key"])
            } finally {
                other.close()
            }
        }

    @Test
    fun `a fresh response is not asked for again`() =
        test {
            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "max-age=300"))
            val backend = httpBackend(server.url("/app"), cacheDirectory = temporaryDirectory())

            repeat(2) { assertEquals(parsed, backend.read("pt", "translation")) }

            assertEquals(1, server.requestCount)
        }

    @Test
    fun `a stale response is revalidated with its ETag`() =
        test {
            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "max-age=0", "ETag" to "\"v1\""))
            server.answer(304)
            val backend = httpBackend(server.url("/app"), cacheDirectory = temporaryDirectory())

            repeat(2) { assertEquals(parsed, backend.read("pt", "translation")) }

            server.takeRequest()
            assertEquals("\"v1\"", server.takeRequest().headers["if-none-match"])
        }

    @Test
    fun `the copy kept is used when the server fails or is gone`() =
        test {
            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "max-age=0"))
            server.answer(503)
            val backend = httpBackend(server.url("/app"), cacheDirectory = temporaryDirectory())
            backend.read("pt", "translation")

            assertEquals(parsed, backend.read("pt", "translation"))
            server.close()
            assertEquals(parsed, backend.read("pt", "translation"))
            assertFailsWith<HttpTransientException> { backend.read("es", "translation") }
        }

    @Test
    fun `the copy kept is used even when the response asks to revalidate it`() =
        test {
            for (cacheControl in listOf("no-cache", "max-age=0, must-revalidate")) {
                server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to cacheControl))
                server.answer(503)
                val backend = httpBackend(server.url("/app"), cacheDirectory = temporaryDirectory())

                repeat(2) { assertEquals(parsed, backend.read("pt", "translation")) }
            }
        }

    @Test
    fun `a response that cannot be read does not replace the copy kept`() =
        test {
            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "max-age=0"))
            server.answer(body = "<html>", headers = mapOf("Cache-Control" to "max-age=300"))
            server.answer(503)
            val backend = httpBackend(server.url("/app"), cacheDirectory = temporaryDirectory())
            backend.read("pt", "translation")

            assertFailsWith<HttpInvalidResponseException> { backend.read("pt", "translation") }
            assertEquals(parsed, backend.read("pt", "translation"))
        }

    @Test
    fun `a response that must not be stored or is gone leaves no copy`() =
        test {
            val backend = httpBackend(server.url("/app"), cacheDirectory = temporaryDirectory())
            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "no-store"))
            server.answer(503)
            backend.read("pt", "translation")
            assertFailsWith<HttpTransientException> { backend.read("pt", "translation") }

            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "max-age=0"))
            server.answer(404)
            server.answer(503)
            backend.read("es", "translation")
            assertFailsWith<BackendNotFoundException> { backend.read("es", "translation") }
            assertFailsWith<HttpTransientException> { backend.read("es", "translation") }
        }

    @Test
    fun `a response that varies on a header of the backend is still cached`() =
        test {
            server.answer(body = BUNDLE, headers = mapOf("Cache-Control" to "max-age=300", "Vary" to "X-Api-Key"))
            val backend =
                httpBackend(
                    server.url("/app"),
                    headers = mapOf("X-Api-Key" to "secret"),
                    cacheDirectory = temporaryDirectory(),
                )

            repeat(2) { assertEquals(parsed, backend.read("pt", "translation")) }

            assertEquals(1, server.requestCount)
        }

    @Test
    fun `the size limit does not hide the status of an error`() =
        test {
            val backend = httpBackend(server.url("/app"), maximumResponseBytes = 8)
            server.answer(404, body = BUNDLE)
            assertFailsWith<BackendNotFoundException> { backend.read("pt", "ns") }
            server.answer(503, body = BUNDLE)
            assertEquals(503, assertFailsWith<HttpTransientException> { backend.read("pt", "ns") }.statusCode)
            server.answer(body = BUNDLE)
            backend.create(listOf("pt"), "app", "a.key", null, false)
        }

    @Test
    fun `the largest limit and a byte order mark are accepted`() =
        test {
            server.answer(body = "\uFEFF$BUNDLE")
            val backend = httpBackend(server.url("/app"), maximumResponseBytes = Long.MAX_VALUE)

            assertEquals(parsed, backend.read("pt", "translation"))
        }

    @Test
    fun `cookies are neither kept nor sent`() =
        test {
            server.answer(body = BUNDLE, headers = mapOf("Set-Cookie" to "session=a; Path=/"))
            server.answer(body = BUNDLE)

            repeat(2) { httpBackend(server.url("/app")).read("pt", "translation") }

            server.takeRequest()
            assertNull(server.takeRequest().headers["cookie"])
        }

    @Test
    fun `a header that cannot be sent is refused without quoting its value`() {
        for (value in listOf("secret\n", "sécret")) {
            val error =
                assertFailsWith<IllegalArgumentException> {
                    httpBackend("https://example.com", headers = mapOf("X-Api-Key" to value))
                }
            assertFalse("cret" in error.message.orEmpty())
        }
        assertFailsWith<IllegalArgumentException> {
            httpBackend("https://example.com", headers = mapOf("X Key" to "v"))
        }
    }

    @Test
    fun `a missing key is posted for each language`() =
        test {
            server.answer()
            server.answer(500)
            val backend = httpBackend(server.url("/app"))

            assertFailsWith<HttpTransientException> { backend.create(listOf("pt", "en"), "app", "a.key", null, false) }

            val requests = List(2) { server.takeRequest() }
            assertEquals(
                setOf("/app/locales/add/pt/app", "/app/locales/add/en/app"),
                requests.map { it.target }.toSet(),
            )
            assertEquals("POST", requests.first().method)
            assertEquals("""{"a.key":""}""", requests.first().body)
        }

    @Test
    fun `only http and https base URLs are accepted`() {
        for (url in listOf("ftp://example.com", "example.com", "https://example.com/?token=1")) {
            assertFailsWith<IllegalArgumentException> { httpBackend(url) }
        }
    }
}
