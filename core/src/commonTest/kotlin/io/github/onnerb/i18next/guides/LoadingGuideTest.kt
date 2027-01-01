// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.BackendNotFoundException
import io.github.onnerb.i18next.BackendOptions
import io.github.onnerb.i18next.FallbackLanguages
import io.github.onnerb.i18next.FileSystemBackend
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.ResourceJson
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals

class TextBackend(
    private val readText: suspend (String) -> String?,
) : Backend {
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        val text = readText("$language/$namespace.json") ?: throw BackendNotFoundException(language, namespace)
        return ResourceJson.parse(text)
    }
}

class LoadingGuideTest {
    @Test
    fun `loading from a directory`() =
        suspending {
            val i18n =
                I18next {
                    lng = "pt-BR"
                    fallbackLng = FallbackLanguages.of("en")
                    ns = listOf("translation", "common")
                    backend = FileSystemBackend(localesPath)
                }
            val report = i18n.initialize()
            assertEquals("OK", i18n.t("common:ok"))

            assertEquals(false, report.isComplete)
            assertEquals("pt-BR/common", report.failures.map { it.key.toString() }.first())
        }

    @Test
    fun `limits`() {
        I18next {
            backendOptions = BackendOptions(maxParallelReads = 4, maxRetries = 2, readTimeoutMillis = 10_000)
        }
    }

    @Test
    fun `a backend of your own`() =
        suspending {
            val files = mapOf("en/translation.json" to """{ "k": "v" }""")
            val i18n =
                I18next {
                    lng = "en"
                    backend = TextBackend { files[it] }
                }
            i18n.initialize()

            assertEquals("v", i18n.t("k"))
        }
}
