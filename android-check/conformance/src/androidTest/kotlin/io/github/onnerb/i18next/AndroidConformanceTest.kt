// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidConformanceTest {
    @Test
    fun matchesI18next() {
        assertEquals(Conformance.COUNTS, Conformance.scenarios.groupingBy { it.kind }.eachCount())

        val failures =
            Conformance.scenarios.mapNotNull { scenario ->
                val actual = runCatching { Conformance.run(scenario) }
                val matches = actual.getOrNull() == scenario.expected
                // A listed difference that starts matching is a failure too.
                if (matches != (scenario.id in Conformance.knownDifferences)) return@mapNotNull null
                "${scenario.id}: expected ${scenario.expected}, got ${actual.getOrElse { it.toString() }}"
            }

        assertEquals("${failures.size} scenarios differ", emptyList<String>(), failures.take(20))
    }
}
