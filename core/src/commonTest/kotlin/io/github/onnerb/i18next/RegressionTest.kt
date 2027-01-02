// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** Defects found in review. */
class RegressionTest {
    private class Detector(
        val found: List<String> = emptyList(),
        val failing: Boolean = false,
    ) : LanguageDetector {
        override suspend fun detect(): List<String> = if (failing) error("no system") else found

        override suspend fun cacheUserLanguage(language: String) {
            if (failing) error("disk full")
        }
    }

    private val bundles = InMemoryBackend(mapOf("en" to mapOf("translation" to ResourceJson.parse("""{"k":"v"}"""))))

    @Test
    fun `a detector that fails does not keep the translations from loading`() =
        runBlocking {
            val i18n =
                I18next {
                    lng = "en"
                    backend = bundles
                    languageDetector = Detector(failing = true)
                }

            i18n.initialize()
            i18n.changeLanguage("en")
            i18n.changeLanguage(null)

            assertEquals("v", i18n.t("k"))
        }

    @Test
    fun `a detector that finds nothing keeps the language`() =
        runBlocking {
            val i18n =
                I18next {
                    lng = "en"
                    fallbackLng = FallbackLanguages.None
                    languageDetector = Detector()
                }

            i18n.changeLanguage(null)

            assertEquals("en", i18n.language)
        }

    @Test
    fun `an unsupported language gives way to a supported one`() =
        runBlocking {
            val i18n =
                I18next {
                    lng = "en"
                    fallbackLng = FallbackLanguages.of("en")
                    supportedLngs = listOf("en", "de")
                }

            i18n.changeLanguage("de-AT")
            assertEquals("de-AT", i18n.language)
            i18n.changeLanguage("fr")
            assertEquals("en", i18n.language)
        }

    @Test
    fun `portuguese of Portugal keeps its plural rules however it is written`() {
        val resolver = PluralResolver()
        for (code in listOf("pt-PT", "pt-pt", "pt_PT")) {
            assertEquals(resolver.categories("pt-PT"), resolver.categories(code))
            assertEquals("_other", resolver.suffix(0.0, code))
        }
    }

    @Test
    fun `inline values of Kotlin types read as their values`() {
        val i18n =
            I18next {
                lng = "en"
                resources =
                    mapOf(
                        "en" to
                            mapOf(
                                "translation" to
                                    ResourceJson.parse("""{"v":"{{v}}","n_one":"one","n_other":"many"}"""),
                            ),
                    )
            }

        assertEquals("1.1", i18n.t("v", "v" to 1.1f))
        assertEquals("1,2", i18n.t("v", "v" to intArrayOf(1, 2)))
        assertEquals("one", i18n.t("n", "count" to 1u))
    }
}
