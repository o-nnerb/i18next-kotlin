// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import kotlin.test.Test
import kotlin.test.assertEquals

class HttpModuleTest {
    @Test
    fun `builds on the core module`() {
        assertEquals("i18next-kotlin-http", HttpModule.NAME)
    }
}
