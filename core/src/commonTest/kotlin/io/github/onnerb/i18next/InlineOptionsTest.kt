// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals

class InlineOptionsTest {
    private val i18n =
        I18next {
            lng = "en"
            val english =
                """{"hi":"Hi, {{name}}","item_one":"{{count}} item","item_other":"{{count}} items",
                    "friend_female":"her","all":"{{list}}","price":"{{value}}","who":"{{user.name}}"}"""
            resources =
                mapOf(
                    "en" to mapOf("translation" to ResourceJson.parse(english)),
                    "pt" to mapOf("translation" to ResourceJson.parse("""{"hi":"Oi, {{name}}"}""")),
                )
        }

    @Test
    fun `values are variables`() {
        assertEquals("Hi, Ana", i18n.t("hi", "name" to "Ana"))
        assertEquals("a,2,true", i18n.t("all", "list" to listOf("a", 2, true)))
        assertEquals("1.5", i18n.t("price", "value" to 1.5f))
        assertEquals("2", i18n.t("price", "value" to 2.0))
        assertEquals("9007199254740993", i18n.t("price", "value" to 9_007_199_254_740_993))
        assertEquals("Ana", i18n.t("who", "user" to mapOf("name" to "Ana")))
    }

    @Test
    fun `the option names of i18next work inline`() {
        assertEquals("1 item", i18n.t("item", "count" to 1))
        assertEquals("3 items", i18n.t("item", "count" to 3L))
        assertEquals("her", i18n.t("friend", "context" to "female"))
        assertEquals("Oi, Ana", i18n.t("hi", "name" to "Ana", "lng" to "pt"))
        assertEquals("none", i18n.t("missing", "defaultValue" to "none"))
        assertEquals("missing", i18n.t("missing", "ns" to "other"))
    }

    @Test
    fun `a call without values and a bound function work too`() {
        assertEquals("Hi, {{name}}", i18n.t("hi"))
        val portuguese = i18n.getFixedT(lng = "pt")
        assertEquals("Oi, Ana", portuguese("hi", "name" to "Ana"))
        assertEquals("Oi, {{name}}", portuguese("hi"))
    }
}
