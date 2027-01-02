// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.guides

import io.github.onnerb.i18next.FallbackLanguages
import io.github.onnerb.i18next.FileSystemBackend
import io.github.onnerb.i18next.I18next
import io.github.onnerb.i18next.LanguageDetector
import io.github.onnerb.i18next.LanguageDirection
import io.github.onnerb.i18next.SystemLanguageDetector
import kotlin.test.Test
import kotlin.test.assertEquals

class SavedLanguage(
    private var saved: String?,
) : LanguageDetector {
    override suspend fun detect(): List<String> = listOfNotNull(saved)

    override suspend fun cacheUserLanguage(language: String) {
        saved = language
    }
}

class LanguagesGuideTest {
    @Test
    fun `detection and changes`() =
        suspending {
            val i18n =
                I18next {
                    fallbackLng = FallbackLanguages.of("en")
                    supportedLngs = listOf("en", "pt")
                    languageDetector = SystemLanguageDetector()
                    backend = FileSystemBackend(localesPath)
                }
            i18n.initialize()

            i18n.changeLanguage("pt-BR")
            assertEquals("pt-BR", i18n.language)
            assertEquals("Hello", i18n.t("hello", "lng" to "en"))
            assertEquals("pt", i18n.resolvedLanguage)
            assertEquals(LanguageDirection.LTR, i18n.dir())
            assertEquals(LanguageDirection.RTL, i18n.dir("ar-EG"))
        }

    @Test
    fun `a saved language is detected again`() =
        suspending {
            val detector = SavedLanguage("pt")
            val i18n = I18next { languageDetector = detector }
            i18n.initialize()
            i18n.changeLanguage("fr")

            assertEquals(listOf("fr"), detector.detect())
        }
}
