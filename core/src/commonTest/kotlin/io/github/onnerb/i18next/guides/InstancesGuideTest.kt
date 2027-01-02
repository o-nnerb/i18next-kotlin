// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import kotlin.test.Test
import kotlin.test.assertEquals

class InstancesGuideTest {
    @Test
    fun `seeding and cloning`() {
        val snapshot =
            mapOf(
                "en" to mapOf("translation" to ResourceJson.parse("""{ "hello": "Hello" }""")),
                "pt" to mapOf("translation" to ResourceJson.parse("""{ "hello": "Olá" }""")),
            )

        val i18n = I18next { lng = "en" }
        i18n.hydrate(snapshot, lng = "pt")
        assertEquals("Olá", i18n.t("hello"))

        val german = i18n.cloneInstance { lng = "de" }
        assertEquals("de", german.language)
        assertEquals("pt", i18n.language)

        val sandbox = i18n.cloneInstance(forkResourceStore = true)
        sandbox.addResourceBundle("pt", "translation", ResourceJson.parse("""{ "only": "here" }"""))
        assertEquals("here", sandbox.t("only"))
        assertEquals(false, i18n.exists("only"))
    }
}
