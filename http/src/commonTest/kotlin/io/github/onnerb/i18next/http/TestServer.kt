// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

/** A request a [TestServer] received. */
internal class TestRequest(
    val method: String,
    /** The path and query, as sent. */
    val target: String,
    /** By lower-case name. */
    val headers: Map<String, String>,
    val body: String,
)

/** A local server that gives the answers queued on it, in order. */
internal expect class TestServer() {
    fun url(path: String): String

    fun answer(
        status: Int = 200,
        body: String = "",
        headers: Map<String, String> = emptyMap(),
    )

    /** The next request received, waiting for it. */
    fun takeRequest(): TestRequest

    val requestCount: Int

    fun close()
}

/** A new directory, removed by the system in time. */
internal expect fun temporaryDirectory(): String
