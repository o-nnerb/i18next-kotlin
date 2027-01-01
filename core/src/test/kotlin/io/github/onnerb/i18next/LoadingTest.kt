// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A backend whose bundles hold `k` = `language/namespace`, which a test can hold back or make fail. */
private class FakeBackend : Backend {
    val reads = CopyOnWriteArrayList<String>()
    val created = CopyOnWriteArrayList<String>()
    val gates = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    val failures = ConcurrentHashMap<String, Throwable>()
    var suffix = ""

    fun hold(key: String) {
        gates[key] = CompletableDeferred()
    }

    fun release(key: String) {
        gates.getValue(key).complete(Unit)
    }

    suspend fun waitForRead(key: String) {
        while (key !in reads) delay(1)
    }

    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        val key = "$language/$namespace"
        reads.add(key)
        val answer = key + suffix
        gates[key]?.await()
        failures[key]?.let { throw it }
        return JsonObject(mapOf("k" to JsonPrimitive(answer)))
    }

    override suspend fun create(
        languages: List<String>,
        namespace: String,
        key: String,
        fallbackValue: String?,
        isUpdate: Boolean,
    ) {
        created.add("${languages.joinToString()}/$namespace/$key=$fallbackValue")
    }
}

private class Transient :
    IOException("try again"),
    RetryableBackendError

@Timeout(value = 30, unit = TimeUnit.SECONDS)
class LoadingTest {
    private fun instance(
        backend: Backend,
        language: String = "en",
        configure: I18nextOptions.() -> Unit = {},
    ): I18next =
        I18next {
            lng = language
            this.backend = backend
            configure()
        }

    @Test
    fun `initialize loads the language, its fallbacks and namespaces`() =
        runBlocking {
            val backend = FakeBackend()
            val i18n =
                instance(backend, "pt-BR") {
                    fallbackLng = FallbackLanguages.of("en")
                    ns = listOf("common")
                }
            assertTrue(!i18n.hasLoadedNamespace("common"))

            val report = i18n.initialize()

            assertTrue(report.isComplete)
            assertEquals(6, report.loaded.size)
            assertEquals("pt-BR/translation", i18n.t("k"))
            assertTrue(i18n.hasLoadedNamespace("common"))
        }

    @Test
    fun `concurrent loads share one read`() =
        runBlocking {
            val backend = FakeBackend().apply { hold("en/translation") }
            val i18n = instance(backend)
            val loads = List(5) { async { i18n.initialize() } }
            backend.waitForRead("en/translation")
            backend.release("en/translation")

            loads.awaitAll()

            assertEquals(listOf("en/translation"), backend.reads.filter { it == "en/translation" })
        }

    @Test
    fun `a failed bundle is reported and not read again until reloaded`() =
        runBlocking {
            val backend = FakeBackend()
            backend.failures["en/translation"] = IOException("gone")
            val i18n = instance(backend)

            assertEquals(1, i18n.initialize().failures.size)
            assertEquals(1, i18n.loadLanguages("en").failures.size)
            assertEquals(1, backend.reads.size)

            backend.failures.clear()
            assertTrue(i18n.reloadResources().isComplete)
            assertEquals("en/translation", i18n.t("k"))
        }

    @Test
    fun `transient errors are retried, up to the limit`() =
        runBlocking {
            val attempts = AtomicInteger()
            val backend =
                object : Backend {
                    override suspend fun read(
                        language: String,
                        namespace: String,
                    ): JsonElement {
                        attempts.incrementAndGet()
                        throw Transient()
                    }
                }
            val i18n = instance(backend) { backendOptions = BackendOptions(maxRetries = 2, retryDelayMillis = 1) }

            assertEquals(1, i18n.initialize().failures.size)
            assertEquals(3, attempts.get())
        }

    @Test
    fun `a read that does not answer is given up`() =
        runBlocking {
            val backend = FakeBackend().apply { hold("en/translation") }
            val i18n = instance(backend) { backendOptions = BackendOptions(readTimeoutMillis = 20) }

            val failure = i18n.initialize().failures.single()

            assertIs<BackendTimeoutException>(failure.error)
            Unit
        }

    @Test
    fun `the latest requested language wins`() =
        runBlocking {
            val backend = FakeBackend().apply { hold("pt/translation") }
            val i18n = instance(backend)
            val first = launch { i18n.changeLanguage("pt") }
            backend.waitForRead("pt/translation")

            i18n.changeLanguage("de")
            backend.release("pt/translation")
            first.join()

            assertEquals("de", i18n.language)
            assertEquals("de/translation", i18n.t("k"))
        }

    @Test
    fun `a cancelled change returns while the read goes on`() =
        runBlocking {
            val backend = FakeBackend().apply { hold("pt/translation") }
            val i18n = instance(backend)
            val change = launch { i18n.changeLanguage("pt") }
            backend.waitForRead("pt/translation")

            change.cancelAndJoin()
            assertEquals("en", i18n.language)

            backend.release("pt/translation")
            while (!i18n.hasResourceBundle("pt", "translation")) delay(1)
            assertEquals("en", i18n.language)
        }

    @Test
    fun `cancelling the later change keeps the earlier one`() =
        runBlocking {
            val backend = FakeBackend()
            backend.hold("pt/translation")
            backend.hold("de/translation")
            val i18n = instance(backend)
            val first = launch { i18n.changeLanguage("pt") }
            backend.waitForRead("pt/translation")
            val second = launch { i18n.changeLanguage("de") }
            backend.waitForRead("de/translation")
            backend.release("pt/translation")
            first.join()
            assertEquals("en", i18n.language)

            second.cancelAndJoin()

            assertEquals("pt", i18n.language)
        }

    @Test
    fun `a forced reload does not take a read that had started`() =
        runBlocking {
            val backend = FakeBackend().apply { hold("en/translation") }
            val i18n = instance(backend)
            val first = async { i18n.initialize() }
            backend.waitForRead("en/translation")
            backend.suffix = " new"
            val reload = async(start = CoroutineStart.UNDISPATCHED) { i18n.reloadResources() }
            yield()
            backend.release("en/translation")

            awaitAll(first, reload)

            assertEquals("en/translation new", i18n.t("k"))
        }

    @Test
    fun `events report loading and language changes`() =
        runBlocking {
            val i18n = instance(FakeBackend())
            val events = CopyOnWriteArrayList<I18nextEvent>()
            val collector = launch(start = CoroutineStart.UNDISPATCHED) { i18n.events.collect(events::add) }

            i18n.initialize()
            i18n.changeLanguage("pt")
            while (events.none { it is I18nextEvent.LanguageChanged }) delay(1)
            collector.cancel()

            assertEquals(
                listOf("Added", "Loaded", "Initialized", "LanguageChanging", "Added", "Loaded", "LanguageChanged"),
                events.map { it.javaClass.simpleName },
            )
        }

    @Test
    fun `a missing key is created once and kept`() =
        runBlocking {
            val backend = FakeBackend()
            val i18n = instance(backend) { saveMissing = true }
            i18n.initialize()

            assertEquals("new.key", i18n.t("new.key"))
            while (backend.created.isEmpty()) delay(1)
            i18n.t("new.key")

            assertEquals(listOf("en/translation/new.key=new.key"), backend.created.toList())
        }

    @Test
    fun `a clone shares the store and the loading but not the language`() =
        runBlocking {
            val backend = FakeBackend()
            val i18n = instance(backend)
            i18n.initialize()
            val clone = i18n.cloneInstance()

            clone.changeLanguage("pt")

            assertTrue(clone.isClone)
            assertEquals("en", i18n.language)
            assertEquals("pt/translation", clone.t("k"))
            assertTrue(i18n.hasResourceBundle("pt", "translation"))
            assertEquals(2, backend.reads.size)
        }

    @Test
    fun `reads JSON files and refuses paths that climb out`(
        @TempDir directory: File,
    ) = runBlocking {
        File(directory, "en").mkdirs()
        File(directory, "en/translation.json").writeText("""{"k":"from a file"}""")
        val backend = FileSystemBackend(directory)
        val i18n = instance(backend)

        i18n.initialize()

        assertEquals("from a file", i18n.t("k"))
        assertFailsWith<BackendNotFoundException> { backend.read("de", "translation") }
        assertFailsWith<InvalidBackendKeyException> { backend.read("..", "translation") }
        Unit
    }
}
