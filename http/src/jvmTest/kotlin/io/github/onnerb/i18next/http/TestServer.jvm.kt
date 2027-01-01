// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import java.nio.file.Files
import java.util.concurrent.TimeUnit

internal actual class TestServer {
    private val server = MockWebServer().also { it.start() }

    actual fun url(path: String): String = server.url(path).toString()

    actual fun answer(
        status: Int,
        body: String,
        headers: Map<String, String>,
    ) {
        val response = MockResponse.Builder().code(status).body(body)
        headers.forEach { (name, value) -> response.addHeader(name, value) }
        server.enqueue(response.build())
    }

    actual fun takeRequest(): TestRequest {
        val request = checkNotNull(server.takeRequest(10, TimeUnit.SECONDS)) { "no request" }
        return TestRequest(
            method = request.method,
            target = request.target,
            headers = request.headers.names().associate { it.lowercase() to request.headers[it].orEmpty() },
            body = request.body?.utf8().orEmpty(),
        )
    }

    actual val requestCount: Int
        get() = server.requestCount

    actual fun close() = server.close()
}

internal actual fun temporaryDirectory(): String = Files.createTempDirectory("i18n").toString()
