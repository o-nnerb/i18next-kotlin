// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertFailsWith

class ResourceJsonTest {
    private fun nested(depth: Int) = "[".repeat(depth) + "]".repeat(depth)

    @Test
    fun `accepts JSON`() {
        ResourceJson.parse("""{"a":[1,-2.5e+3,true,false,null,"{[\"x"]}""")
        ResourceJson.parse(nested(ResourceJson.MAXIMUM_DEPTH))
    }

    @Test
    fun `rejects what is not JSON`() {
        for (text in listOf("", "{", "{\"a\":word}", "{\"a\":01}", "{\"a\":1,}", "{a:1}", "NaN")) {
            assertFailsWith<InvalidResourceJsonException>(text) { ResourceJson.parse(text) }
        }
    }

    @Test
    fun `rejects a document nested too deeply`() {
        assertFailsWith<InvalidResourceJsonException> { ResourceJson.parse(nested(ResourceJson.MAXIMUM_DEPTH + 1)) }
        assertFailsWith<InvalidResourceJsonException> { ResourceJson.parse(nested(100_000)) }
    }
}
