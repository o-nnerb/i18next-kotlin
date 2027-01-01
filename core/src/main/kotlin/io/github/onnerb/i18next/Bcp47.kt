// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/**
 * Canonicalization of language tags, as `Intl.getCanonicalLocales` does it: the structure (case, order of variants and
 * extensions) and the aliases of the Unicode CLDR (`iw` to `he`, `UK` to `GB`, `sgn-US` to `ase`). Keywords of the
 * `-u-` extension are left as written, and so is the tag of a language this doesn't know.
 *
 * `java.util.Locale` isn't used: what it knows differs from one device to another.
 */
internal object Bcp47 {
    /** Tags whose three subtags were registered as one: the sign languages of Belgium and Switzerland. */
    private val combinedTags = mapOf("sgn-be-fr" to "sfb", "sgn-be-nl" to "vgt", "sgn-ch-de" to "sgg")

    /** A variant that, with this language, stands for a language of its own (`zh-hakka` to `hak`). */
    private val languageOfVariant =
        mapOf(
            "zh-guoyu" to "zh",
            "zh-hakka" to "hak",
            "zh-xiang" to "hsn",
            "art-lojban" to "jbo",
            "cel-gaulish" to "xtg",
            "no-bokmal" to "nb",
            "no-nynorsk" to "nn",
            "aa-saaho" to "ssy",
            "hy-arevela" to "hy",
            "hy-arevmda" to "hyw",
        )

    /** Variants that are left out of the tag, whatever the language. */
    private val retiredVariants =
        setOf("lojban", "hakka", "xiang", "bokmal", "nynorsk", "saaho", "arevela", "arevmda", "aaland")
    private val renamedVariants = mapOf("heploc" to "alalc97", "polytoni" to "polyton")

    private class Aliases {
        val tables = HashMap<String, HashMap<String, String>>()
        val regionByLanguage = HashMap<String, HashMap<String, String>>()

        init {
            val stream = checkNotNull(Bcp47::class.java.getResourceAsStream("$RESOURCES/bcp47-aliases.tsv"))
            stream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.startsWith("#")) continue
                    val fields = line.split('\t')
                    if (fields[0] == "regionByLanguage") {
                        regionByLanguage.getOrPut(fields[1]) { HashMap() }[fields[2]] = fields[3]
                    } else {
                        tables.getOrPut(fields[0]) { HashMap() }[fields[1]] = fields[2]
                    }
                }
            }
        }

        fun alias(
            table: String,
            code: String,
        ): String? = tables[table]?.get(code)
    }

    private val aliases by lazy { Aliases() }

    private class Tag(
        var language: String,
        var script: String? = null,
        var region: String? = null,
        val variants: MutableList<String> = mutableListOf(),
        val extensions: MutableList<Pair<String, List<String>>> = mutableListOf(),
        var privateUse: List<String> = emptyList(),
    )

    /** The canonical form of [tag], or null when it isn't well formed. */
    fun canonical(tag: String): String? {
        combinedTags[tag.lowercase()]?.let { return it }
        val parsed = parse(tag.split('-')) ?: return null
        applyAliases(parsed)
        return format(parsed)
    }

    private fun isAsciiLetter(character: Char): Boolean = character in 'a'..'z' || character in 'A'..'Z'

    private fun isDigit(character: Char): Boolean = character in '0'..'9'

    private fun isVariant(subtag: String): Boolean = subtag.length in 5..8 || (subtag.length == 4 && isDigit(subtag[0]))

    private fun parse(subtags: List<String>): Tag? {
        val wellFormed =
            subtags.all { subtag ->
                subtag.length in 1..8 && subtag.all { isAsciiLetter(it) || isDigit(it) }
            }
        val language = subtags[0]
        if (!wellFormed || !language.all(::isAsciiLetter) || (language.length !in 2..3 && language.length !in 5..8)) {
            return null
        }

        val tag = Tag(language.lowercase())
        var index = 1
        subtags.getOrNull(index)?.takeIf { it.length == 4 && it.all(::isAsciiLetter) }?.let {
            tag.script = it.lowercase().replaceFirstChar(Char::uppercaseChar)
            index++
        }
        subtags.getOrNull(index)?.let {
            if ((it.length == 2 && it.all(::isAsciiLetter)) || (it.length == 3 && it.all(::isDigit))) {
                tag.region = it.uppercase()
                index++
            }
        }
        while (index < subtags.size && isVariant(subtags[index])) {
            tag.variants.add(subtags[index++].lowercase())
        }
        while (index < subtags.size && subtags[index].length == 1 && subtags[index].lowercase() != "x") {
            val singleton = subtags[index++].lowercase()
            val body = mutableListOf<String>()
            while (index < subtags.size && subtags[index].length in 2..8) {
                body.add(subtags[index++].lowercase())
            }
            if (body.isEmpty()) return null
            tag.extensions.add(singleton to body)
        }
        if (index < subtags.size) {
            if (subtags[index].lowercase() != "x" || index + 1 >= subtags.size) return null
            tag.privateUse = subtags.subList(index, subtags.size).map { it.lowercase() }
        }
        return tag
    }

    // A variant may stand for the language (`zh-hakka`); then the language's own alias, the script's, the region's
    // (which may depend on the language) and the sign language of the region.
    private fun applyAliases(tag: Tag) {
        applyVariantAliases(tag)
        aliases.alias("languages", tag.language)?.let { alias ->
            val parts = alias.split('-')
            tag.language = parts[0]
            for (part in parts.drop(1)) {
                if (part.length == 4) tag.script = tag.script ?: part else tag.region = tag.region ?: part
            }
        }
        tag.script = tag.script?.let { aliases.alias("scripts", it) ?: it }
        tag.region =
            tag.region?.let {
                aliases.regionByLanguage[it]?.get(tag.language) ?: aliases.alias("regions", it) ?: it
            }
        val region = tag.region
        if (tag.language == "sgn" && region != null) {
            aliases.alias("signLanguages", region)?.let {
                tag.language = it
                tag.region = null
            }
        }
    }

    private fun applyVariantAliases(tag: Tag) {
        val variants = tag.variants
        for (variant in variants.toList()) {
            languageOfVariant["${tag.language}-$variant"]?.let { replacement ->
                tag.language = replacement
                variants.removeAll { it == variant }
            }
        }
        if ("aaland" in variants && tag.region == null) tag.region = "AX"
        if ("hepburn" in variants && "heploc" in variants) variants.removeAll { it == "hepburn" }
        variants.removeAll { it in retiredVariants }
        variants.replaceAll { renamedVariants[it] ?: it }
    }

    private fun format(tag: Tag): String {
        val result = mutableListOf(tag.language)
        tag.script?.let(result::add)
        tag.region?.let(result::add)
        result.addAll(tag.variants.sorted())
        for ((singleton, body) in tag.extensions.sortedBy { it.first }) {
            result.add(singleton)
            result.addAll(body)
        }
        result.addAll(tag.privateUse)
        return result.joinToString("-")
    }
}
