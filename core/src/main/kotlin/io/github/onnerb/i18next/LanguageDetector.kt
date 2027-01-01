// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import java.util.Locale

/**
 * Chooses the language when none is configured ([I18nextOptions.lng] unset, or `changeLanguage(null)`).
 *
 * [detect] returns candidates in priority order. The first one `supportedLngs` allows wins; if none is allowed, the
 * closest supported language is used, then the first fallback.
 */
public interface LanguageDetector {
    /** Candidate languages, the most wanted first. */
    public suspend fun detect(): List<String>

    /** Called with every language that becomes active, so a detector can remember it. */
    public suspend fun cacheUserLanguage(language: String) {
    }
}

/**
 * The language of the default [Locale]. An Android app that follows the user's whole list of languages can implement
 * [LanguageDetector] over `LocaleList`.
 */
public class SystemLanguageDetector : LanguageDetector {
    /** The language of the default locale. */
    override suspend fun detect(): List<String> = listOf(Locale.getDefault().toLanguageTag()).filter { it != "und" }
}
