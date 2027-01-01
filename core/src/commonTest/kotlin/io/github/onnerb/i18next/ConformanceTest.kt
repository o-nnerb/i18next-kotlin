// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals

class ConformanceTest {
    @Test
    fun `every scenario is there`() {
        assertEquals(Conformance.COUNTS, Conformance.scenarios.groupingBy { it.kind }.eachCount())
    }

    @Test
    fun `matches i18next`() {
        val failed =
            Conformance.scenarios.mapNotNull { scenario ->
                val differs = scenario.id in Conformance.knownDifferences
                val actual = runCatching { Conformance.run(scenario) }
                val matches = actual.getOrNull() == scenario.expected
                if (matches != differs) null else "${scenario.id} ${scenario.key}: ${scenario.expected} / $actual"
            }

        assertEquals(emptyList(), failed.take(10), "${failed.size} scenarios")
    }
}
