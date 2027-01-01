// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

import kotlin.test.Test
import kotlin.test.assertEquals

class ConsumerTest {
    @Test
    fun translates() {
        assertEquals("Oi, Ana", greet("Ana"))
    }

    @Test
    fun formatsIcuMessages() {
        assertEquals("1,500 files", count(1500))
    }
}
