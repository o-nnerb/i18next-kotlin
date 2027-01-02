// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/**
 * Chooses the language when none is configured ([I18nextOptions.lng] unset, or `changeLanguage(null)`).
 *
 * [detect] returns candidates in priority order. The first one `supportedLngs` allows wins; if none is allowed, the
 * closest supported language is used, then the first fallback.
 */
public interface LanguageDetector {
    /** Candidate languages, the most wanted first. A failure counts as none. */
    public suspend fun detect(): List<String>

    /** Called with every language that becomes active, so a detector can remember it. A failure is ignored. */
    public suspend fun cacheUserLanguage(language: String) {
    }
}

/**
 * The language the system is set to: the default locale on the JVM and Android, the user's preferred languages on
 * Apple platforms. An Android app that follows the user's whole list can implement [LanguageDetector] over
 * `LocaleList`.
 */
public class SystemLanguageDetector : LanguageDetector {
    /** The languages of the system, the most wanted first. */
    override suspend fun detect(): List<String> =
        // Regional preferences, such as `-u-mu-celsius`, aren't part of the language.
        systemLanguageTags().map { it.substringBefore("-u-") }
}
