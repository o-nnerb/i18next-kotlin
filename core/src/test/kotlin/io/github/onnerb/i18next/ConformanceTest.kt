// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ConformanceTest {
    @Test
    fun `every scenario is there`() {
        assertEquals(Conformance.COUNTS, Conformance.scenarios.groupingBy { it.kind }.eachCount())
    }

    @TestFactory
    fun `matches i18next`(): List<DynamicTest> =
        Conformance.scenarios.map { scenario ->
            DynamicTest.dynamicTest("${scenario.id} ${scenario.key}") {
                val reason = Conformance.knownDifferences[scenario.id]
                if (reason == null) {
                    assertEquals(scenario.expected, Conformance.run(scenario))
                } else {
                    assertNotEquals(scenario.expected, Conformance.run(scenario), "no longer differs: $reason")
                }
            }
        }
}
