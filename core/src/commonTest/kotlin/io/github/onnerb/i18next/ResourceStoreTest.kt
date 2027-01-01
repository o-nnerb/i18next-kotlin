// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ResourceStoreTest {
    private fun json(text: String): JsonElement = ResourceJson.parse(text)

    private fun ResourceStore.bundle(): JsonElement? = getResourceBundle("en", "app")

    @Test
    fun `adds a resource keeping what a path can't go through`() {
        val store = ResourceStore()
        store.addResource("en", "app", "a.b", JsonPrimitive("x"))
        store.addResource("en", "app", "a.b.c", JsonPrimitive("y"))
        store.addResource("en", "app", "list", json("""[0]"""))
        store.addResource("en", "app", "list.1.name", JsonPrimitive("z"))

        assertEquals(json("""{"a":{"b":"x","b.c":"y"},"list":[0,{"name":"z"}]}"""), store.bundle())
        assertEquals(JsonPrimitive("y"), store.getResource("en", "app", "a.b.c"))
    }

    @Test
    fun `adds many resources at once`() {
        val store = ResourceStore()
        val given = json("""{"kept":{"one":"1"}}""")
        store.setResourceBundle("en", "app", given)
        val before = store.data

        store.addResources("en", "app", (0 until 5_000).associate { "kept.key$it" to JsonPrimitive(it) })

        assertEquals(JsonPrimitive(4_999), store.getResource("en", "app", "kept.key4999"))
        assertEquals(json("""{"kept":{"one":"1"}}"""), given)
        assertEquals(given, before.getValue("en").getValue("app"))
    }

    @Test
    fun `merges bundles`() {
        val store = ResourceStore()
        store.addResourceBundle("en", "app", json("""{"a":{"b":"1"},"d":"1"}"""))
        store.addResourceBundle("en", "app", json("""{"a":{"c":"2"},"d":"2"}"""))
        assertEquals(json("""{"a":{"c":"2"},"d":"2"}"""), store.bundle())

        store.addResourceBundle("en", "app", json("""{"a":{"b":"3","c":"3"}}"""), deep = true)
        assertEquals(json("""{"a":{"c":"2","b":"3"},"d":"2"}"""), store.bundle())

        store.addResourceBundle("en", "app", json("""{"a":{"c":"4"}}"""), deep = true, overwrite = true)
        assertEquals(json("""{"a":{"c":"4","b":"3"},"d":"2"}"""), store.bundle())
    }

    @Test
    fun `removes a bundle and keeps the language`() {
        val store = ResourceStore(mapOf("en" to mapOf("app" to json("""{"a":"1"}"""))))
        store.removeResourceBundle("en", "app")
        store.removeResourceBundle("fr", "app")

        assertNull(store.bundle())
        assertEquals(emptyMap(), store.getDataByLanguage("en"))
        assertNull(store.getDataByLanguage("fr"))
    }

    @Test
    fun `survives a very long key`() {
        val store = ResourceStore()
        val key = List(100_000) { "a" }.joinToString(".")
        store.addResource("en", "app", key, JsonPrimitive("deep"))
        assertNotNull(store.getResource("en", "app", key))
    }

    @Test
    fun `loses no write under concurrency`() {
        val store = ResourceStore()
        runBlocking {
            repeat(8) { writer ->
                launch(Dispatchers.Default) {
                    repeat(200) {
                        store.addResource("en", "app", "w$writer.k$it", JsonPrimitive("v"))
                        store.getResource("en", "app", "w$writer.k$it")
                    }
                }
            }
        }

        for (writer in 0 until 8) {
            for (index in 0 until 200) {
                assertNotNull(store.getResource("en", "app", "w$writer.k$index"))
            }
        }
    }
}
