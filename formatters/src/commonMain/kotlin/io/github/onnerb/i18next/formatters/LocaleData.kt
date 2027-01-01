// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

/**
 * The tags to look a locale up under in the tables, most specific first: `pt-br` is tried as `pt-BR`, then `pt`.
 * Unicode extensions (`-u-nu-latn`) and POSIX suffixes are not part of the lookup. CLDR's parent locales are followed
 * where they aren't the plain truncation: `es-MX` inherits from `es-419`, `pt-AO` from `pt-PT`, and Chinese without a
 * script is `zh-Hant` in Taiwan, Hong Kong and Macao, `zh-Hans` elsewhere.
 */
internal fun lookupTags(language: String): List<String> {
    val text = language.replace('_', '-').substringBefore('@').substringBefore('.')
    val parts = mutableListOf<String>()
    for ((index, part) in text.split('-').withIndex()) {
        // "u", "x", …: an extension starts here.
        if (index > 0 && part.length == 1) break
        parts.add(
            when {
                index == 0 -> part.lowercase().let { formerLanguageCodes[it] ?: it }
                part.length == 4 -> part.take(1).uppercase() + part.drop(1).lowercase()
                part.length == 2 || part.length == 3 -> part.uppercase()
                else -> part
            },
        )
    }
    val code = parts.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    val hasScript = parts.getOrNull(1)?.length == 4
    val region = parts.drop(1).firstOrNull { it.length == 2 || (it.length == 3 && it.all(Char::isDigit)) }
    if (code == "zh" && !hasScript) parts.add(1, if (region in setOf("TW", "HK", "MO")) "Hant" else "Hans")

    val tags = (parts.size downTo 1).map { parts.take(it).joinToString("-") }.toMutableList()
    if (code == "es" && region in latinAmerica) tags.add(tags.size - 1, "es-419")
    if (code == "pt" && region != null && region != "BR" && region != "PT") tags.add(tags.size - 1, "pt-PT")
    return tags
}

/** What the JVM may still call Hebrew, Indonesian, Yiddish and Filipino. */
private val formerLanguageCodes = mapOf("iw" to "he", "in" to "id", "ji" to "yi", "tl" to "fil")

private val latinAmerica =
    "AR BO BR BZ CL CO CR CU DO EC GT HN MX NI PA PE PR PY SV US UY VE".split(' ').toSet()

/**
 * The rows `language` reads in [table], by their first two fields: its own and, for the ones it has none of, those of
 * the locales it inherits from. Empty when there is no data for it.
 */
internal fun localeRows(
    language: String?,
    table: (String) -> String?,
): Map<String, List<String>> {
    if (language == null) return emptyMap()
    val rows = HashMap<String, List<String>>()
    for (tag in lookupTags(language).asReversed()) {
        val text = table(tag) ?: continue
        for (line in text.split('\n')) {
            val fields = line.split('|')
            rows[fields[0] + "|" + fields[1]] = fields
        }
    }
    return rows
}
