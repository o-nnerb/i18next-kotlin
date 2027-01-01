// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryTest {
    @Test
    fun `is named after the repository`() {
        assertEquals("i18next-kotlin", Library.NAME)
    }
}
