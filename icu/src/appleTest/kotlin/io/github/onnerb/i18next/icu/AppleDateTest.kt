// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import kotlin.test.Test
import kotlin.test.assertEquals

/** Foundation composes any set of fields, which the JVM can't. */
class AppleDateTest {
    @Test
    fun formatsAnyFields() {
        val day = mapOf("day" to json("numeric"), "month" to json("long"), "timeZone" to json("UTC"))
        val icu = IcuMessageFormat(styles = IcuStyles(date = mapOf("day" to day)))
        assertEquals("November 14", format("{d, date, day}", "d" to 1_700_000_000_000, icu = icu))
        assertEquals("November 2023", format("{d, date, ::yMMMM}", "d" to 1_700_000_000_000))
    }
}
