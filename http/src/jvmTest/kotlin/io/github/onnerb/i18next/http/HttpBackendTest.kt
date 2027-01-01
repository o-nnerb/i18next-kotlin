// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.BackendNotFoundException
import io.github.onnerb.i18next.BackendOptions
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.InvalidBackendKeyException
import io.github.onnerb.i18next.ResourceJson
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private const val BUNDLE = """{"k":"from the server"}"""

@Timeout(value = 30, unit = TimeUnit.SECONDS)
class HttpBackendTest {
    private val server = MockWebServer()
    private val parsed = ResourceJson.parse(BUNDLE)

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun url(path: String = "/app") = server.url(path).toString()

    private fun answer(
        code: Int = 200,
        body: String = BUNDLE,
        vararg headers: Pair<String, String>,
    ) {
        val response = MockResponse.Builder().code(code).body(body)
        headers.forEach { (name, value) -> response.addHeader(name, value) }
        server.enqueue(response.build())
    }

    @Test
    fun `loads bundles and translates`() =
        runBlocking {
            answer()
            val i18n =
                I18next {
                    lng = "pt"
                    backend = HttpBackend(url())
                }

            i18n.initialize()

            assertEquals("from the server", i18n.t("k"))
            val request = server.takeRequest()
            assertEquals("/app/locales/pt/translation.json", request.url.encodedPath)
            assertEquals("application/json", request.headers["Accept"])
        }

    @Test
    fun `language and namespace stay where they are put`() =
        runBlocking {
            answer()
            val backend = HttpBackend(url("/app/"), loadPath = "{{ns}}.json?lng={{lng}}&v=1")

            backend.read("pt&x=1", "a b?#%")

            val requested = server.takeRequest().url
            assertEquals(listOf("app", "a b?#%.json"), requested.pathSegments)
            assertEquals("pt&x=1", requested.queryParameter("lng"))
            assertEquals("1", requested.queryParameter("v"))
            assertNull(requested.queryParameter("x"))
            for (component in listOf("..", ".", "a/b", "")) {
                assertFailsWith<InvalidBackendKeyException> { backend.read(component, "translation") }
            }
        }

    @Test
    fun `not found is final`() =
        runBlocking {
            answer(code = 404)
            val backend = HttpBackend(url())

            assertFailsWith<BackendNotFoundException> { backend.read("pt", "translation") }
            Unit
        }

    @Test
    fun `server errors are transient and other statuses are not`() =
        runBlocking {
            val backend = HttpBackend(url())
            for (code in listOf(429, 503)) {
                answer(code = code)
                assertEquals(code, assertFailsWith<HttpTransientException> { backend.read("pt", "ns") }.statusCode)
            }
            answer(code = 403)
            assertEquals(403, assertFailsWith<HttpStatusException> { backend.read("pt", "ns") }.statusCode)
        }

    @Test
    fun `transient errors are retried until one succeeds`() =
        runBlocking {
            answer(code = 500)
            answer()
            val i18n =
                I18next {
                    lng = "pt"
                    backend = HttpBackend(url())
                    backendOptions = BackendOptions(retryDelayMillis = 1)
                }

            assertEquals(true, i18n.initialize().isComplete)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `a response that is too large or not JSON is refused`() =
        runBlocking {
            val backend = HttpBackend(url(), maximumResponseBytes = 8)
            answer()
            assertFailsWith<HttpResponseTooLargeException> { backend.read("pt", "ns") }
            server.enqueue(MockResponse.Builder().chunkedBody(BUNDLE, 4).build())
            assertFailsWith<HttpResponseTooLargeException> { backend.read("pt", "ns") }
            answer(body = "<html>")
            assertFailsWith<HttpInvalidResponseException> { backend.read("pt", "ns") }
            Unit
        }

    @Test
    fun `a redirect to another origin does not take the custom headers`() =
        runBlocking {
            val other = MockWebServer()
            other.start()
            try {
                other.enqueue(MockResponse.Builder().body(BUNDLE).build())
                answer(302, "", "Location" to other.url("/moved").toString())
                val backend = HttpBackend(url(), headers = mapOf("X-Api-Key" to "secret"))

                assertEquals(parsed, backend.read("pt", "translation"))

                assertEquals("secret", server.takeRequest().headers["X-Api-Key"])
                assertNull(other.takeRequest().headers["X-Api-Key"])
            } finally {
                other.close()
            }
        }

    @Test
    fun `a fresh response is not asked for again`(
        @TempDir directory: File,
    ) = runBlocking {
        answer(200, BUNDLE, "Cache-Control" to "max-age=300")
        val backend = HttpBackend(url(), cacheDirectory = directory)

        repeat(2) { assertEquals(parsed, backend.read("pt", "translation")) }

        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a stale response is revalidated with its ETag`(
        @TempDir directory: File,
    ) = runBlocking {
        answer(200, BUNDLE, "Cache-Control" to "max-age=0", "ETag" to "\"v1\"")
        answer(304, "")
        val backend = HttpBackend(url(), cacheDirectory = directory)

        repeat(2) { assertEquals(parsed, backend.read("pt", "translation")) }

        server.takeRequest()
        assertEquals("\"v1\"", server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun `the copy kept is used when the server fails or is gone`(
        @TempDir directory: File,
    ) = runBlocking {
        answer(200, BUNDLE, "Cache-Control" to "max-age=0")
        answer(code = 503)
        val backend = HttpBackend(url(), cacheDirectory = directory)
        backend.read("pt", "translation")

        assertEquals(parsed, backend.read("pt", "translation"))
        server.close()
        assertEquals(parsed, backend.read("pt", "translation"))
        assertFailsWith<HttpTransientException> { backend.read("es", "translation") }
        Unit
    }

    @Test
    fun `a missing key is posted for each language`() =
        runBlocking {
            answer(body = "")
            answer(code = 500)
            val backend = HttpBackend(url())

            assertFailsWith<HttpTransientException> {
                backend.create(listOf("pt", "en"), "app", "a.key", null, false)
            }

            val requests = List(2) { server.takeRequest() }
            assertEquals(
                setOf("/app/locales/add/pt/app", "/app/locales/add/en/app"),
                requests.map { it.url.encodedPath }.toSet(),
            )
            assertEquals("""{"a.key":""}""", requests.first().body?.utf8())
        }

    @Test
    fun `saveMissing reaches the server`() =
        runBlocking {
            answer()
            answer(body = "")
            val i18n =
                I18next {
                    lng = "pt"
                    saveMissing = true
                    backend = HttpBackend(url())
                }
            i18n.initialize()

            i18n.t("new")
            while (server.requestCount < 2) delay(5)

            server.takeRequest()
            assertEquals("""{"new":"new"}""", server.takeRequest().body?.utf8())
        }

    @Test
    fun `only http and https base URLs are accepted`() {
        for (url in listOf("ftp://example.com", "example.com", "https://example.com/?token=1")) {
            assertFailsWith<IllegalArgumentException> { HttpBackend(url) }
        }
    }
}
