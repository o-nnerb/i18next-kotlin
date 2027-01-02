// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import okhttp3.OkHttpClient
import java.io.File
import kotlin.test.Test

/** The example of `docs/http.md` that only the JVM and Android have. */
class HttpGuideJvmTest {
    @Test
    fun `a client of the app`() {
        val baseUrl = "https://cdn.example.com/app"
        val client = OkHttpClient()
        val cacheDirectory = File(temporaryDirectory())

        val backend = HttpBackend(baseUrl, client = client, cacheDirectory = cacheDirectory)
    }
}
