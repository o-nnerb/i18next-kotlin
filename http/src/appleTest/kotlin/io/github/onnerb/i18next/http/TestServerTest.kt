// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class TestServerTest {
    // A closed server used to keep answering on the socket number the next one got.
    @Test
    fun aClosedServerLeavesTheNextOneAlone() {
        repeat(50) {
            TestServer().close()
            val server = TestServer()
            server.answer(body = "{}")
            runBlocking { httpBackend(server.url("/app")).read("pt", "ns") }
            assertEquals(1, server.requestCount)
            server.close()
        }
    }
}
