// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the conformance scenarios can't see: tags JavaScriptCore's ICU rejects but the CLDR defines. */
class Bcp47Test {
    @Test
    fun `applies the CLDR aliases`() {
        val expected =
            mapOf(
                "sgn-BE-FR" to "sfb",
                "sgn-be-nl" to "vgt",
                "sgn-CH-DE" to "sgg",
                "sgn-US" to "ase",
                "sgn-GB" to "bfi",
                "sgn-UK" to "bfi",
                "sgn-Latn-US" to "ase-Latn",
                "iw-IL" to "he-IL",
                "tl" to "fil",
                "eng-GB" to "en-GB",
                "sh-BA" to "sr-Latn-BA",
                "cnr" to "sr-ME",
                "ru-SU" to "ru-RU",
                "ka-SU" to "ka-GE",
                "en-840" to "en-US",
                "en-Qaai" to "en-Zinh",
                "zh-hakka" to "hak",
                "zh-guoyu" to "zh",
                "ja-Latn-hepburn-heploc" to "ja-Latn-alalc97",
                "de-x-custom" to "de-x-custom",
                "en-u-nu-latn" to "en-u-nu-latn",
                "tlh" to "tlh",
            )
        assertEquals(expected, expected.mapValues { Bcp47.canonical(it.key) })
    }

    @Test
    fun `rejects tags that are not well formed`() {
        for (tag in listOf("", "x", "e", "en-", "en--US", "abcdefghi", "en-u", "en-x", "ñu", "en-US-US")) {
            assertNull(Bcp47.canonical(tag), tag)
        }
    }

    @Test
    fun `formats with the aliases`() {
        val utils = LanguageUtils()
        assertEquals("he-IL", utils.format("iw-il"))
        assertEquals("fil-PH", utils.format("TL-ph"))
        assertEquals("sr-latn-rs", LanguageUtils(lowerCaseLng = true).format("sr-latn-yu"))
        // A code without subtags only changes case, as in i18next.
        assertEquals("tl", utils.format("tl"))
        assertEquals("tl", utils.languagePart("tl-PH"))
    }
}
