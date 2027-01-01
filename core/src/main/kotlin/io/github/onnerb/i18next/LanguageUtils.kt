// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/** Fallback language configuration (`fallbackLng`). */
public sealed class FallbackLanguages {
    /** `fallbackLng: false`. */
    public data object None : FallbackLanguages()

    /** The same [codes] for every language, tried in order. */
    public data class Languages(
        /** The fallback languages. */
        val codes: List<String>,
    ) : FallbackLanguages()

    /** Per-language fallbacks. The `"default"` entry applies when nothing else matches. */
    public data class PerLanguage(
        /** The fallback languages of each language. */
        val codes: Map<String, List<String>>,
    ) : FallbackLanguages()

    /** Shorthands to build a [FallbackLanguages]. */
    public companion object {
        /** [Languages] with the given [codes]. */
        public fun of(vararg codes: String): FallbackLanguages = Languages(codes.toList())
    }
}

/** Which variants of the active language are resolved and loaded (`load`). */
public enum class LoadStrategy {
    /** `pt-BR` and `pt`. */
    ALL,

    /** `pt-BR` only. */
    CURRENT_ONLY,

    /** `pt` only. */
    LANGUAGE_ONLY,
}

/** The direction a language is written in. */
public enum class LanguageDirection {
    LTR,
    RTL,
}

/**
 * Language code handling, following i18next's `LanguageUtils`.
 *
 * @property fallbackLng the languages tried when a translation is missing.
 * @property load which variants of the active language are resolved and loaded.
 * @property lowerCaseLng formats language codes in lower case.
 * @property cleanCode null is i18next's "unset", which behaves like true when a code is canonicalized.
 * @property supportedLngs restricts the languages that are resolved and loaded. Null or empty allows everything.
 * @property nonExplicitSupportedLngs with [supportedLngs], accept `de-AT` when `de` is supported.
 */
public class LanguageUtils(
    public val fallbackLng: FallbackLanguages = FallbackLanguages.None,
    public val load: LoadStrategy = LoadStrategy.ALL,
    public val lowerCaseLng: Boolean = false,
    public val cleanCode: Boolean? = null,
    public val supportedLngs: List<String>? = null,
    public val nonExplicitSupportedLngs: Boolean = false,
) {
    /**
     * `pt-br` to `pt-BR`, `zh-hant` to `zh-Hant`. A code that isn't a well-formed BCP 47 tag is returned as it is
     * (`pt_BR` stays `pt_BR`).
     */
    public fun format(code: String): String {
        val hasSubtags = '-' in code
        if (hasSubtags || cleanCode != false) {
            val canonical = Bcp47.canonical(code)
            if (canonical != null) {
                if (!hasSubtags && canonical.lowercase() != code.lowercase()) return code.lowercase()
                return if (lowerCaseLng) canonical.lowercase() else canonical
            }
        }
        return if (lowerCaseLng || (cleanCode == true && !hasSubtags)) code.lowercase() else code
    }

    /** `pt-BR` to `pt`. Underscores count as hyphens. */
    public fun languagePart(code: String): String {
        val cleaned = code.replace('_', '-')
        val dash = cleaned.indexOf('-')
        return if (dash < 0) cleaned else format(cleaned.substring(0, dash))
    }

    /** `zh-Hant-TW` to `zh-Hant`; null without a script or region to drop, or when it ends in a private use tag. */
    public fun scriptPart(code: String): String? {
        val parts = code.replace('_', '-').split('-')
        if (parts.size <= 2) return null
        val kept = parts.dropLast(1)
        if (kept.last().lowercase() == "x") return null
        return format(kept.joinToString("-"))
    }

    /** Whether [code] may be resolved and loaded under [supportedLngs]. */
    public fun isSupported(code: String?): Boolean {
        val supported = supportedLngs
        if (code == null) return supported.isNullOrEmpty()
        val checked = if (load == LoadStrategy.LANGUAGE_ONLY || nonExplicitSupportedLngs) languagePart(code) else code
        if (supported.isNullOrEmpty()) return true
        val formatted = format(checked)
        return supported.any { format(it) == formatted }
    }

    /**
     * The first of [codes] that is supported, else the closest supported language (script, then language part, then a
     * regional variant of it), else the first fallback. i18next's `getBestMatchFromCodes`.
     */
    public fun bestMatch(codes: List<String>): String? {
        val supported = supportedLngs
        val exact = codes.asSequence().map(::format).firstOrNull { supported == null || isSupported(it) }
        if (exact != null) return exact
        val close = if (supported == null) null else codes.firstNotNullOfOrNull { closeMatch(it, supported) }
        return close ?: fallbackCodes(fallbackLng, null).firstOrNull()
    }

    private fun closeMatch(
        code: String,
        supported: List<String>,
    ): String? {
        val script = scriptPart(code)
        if (script != null && isSupported(script)) return script
        val language = languagePart(code)
        if (isSupported(language)) return language
        return supported.asSequence().map(::format).firstOrNull { candidate ->
            candidate == language || ('-' !in language && candidate.startsWith("$language-"))
        }
    }

    /**
     * The fallback languages for [code]. For per-language maps: the exact code, its script part, its formatted form,
     * its language part, then `default`.
     */
    public fun fallbackCodes(
        fallbacks: FallbackLanguages,
        code: String?,
    ): List<String> =
        when (fallbacks) {
            FallbackLanguages.None -> {
                emptyList()
            }

            is FallbackLanguages.Languages -> {
                fallbacks.codes
            }

            is FallbackLanguages.PerLanguage -> {
                val candidates =
                    if (code == null) {
                        sequenceOf("default")
                    } else {
                        sequence {
                            yield(code)
                            scriptPart(code)?.let { yield(it) }
                            yield(format(code))
                            yield(languagePart(code))
                            yield("default")
                        }
                    }
                candidates.mapNotNull { fallbacks.codes[it] }.firstOrNull { it.isNotEmpty() }.orEmpty()
            }
        }

    /**
     * Ordered, de-duplicated languages to try for [code]: the code, its script part, its language part, then the
     * fallbacks. [fallback] overrides [fallbackLng] for this call.
     */
    public fun hierarchy(
        code: String?,
        fallback: FallbackLanguages = fallbackLng,
    ): List<String> {
        val codes = mutableListOf<String>()

        fun add(candidate: String?) {
            if (!candidate.isNullOrEmpty() && isSupported(candidate)) codes.add(candidate)
        }

        if (code != null) {
            if ('-' in code || '_' in code) {
                if (load != LoadStrategy.LANGUAGE_ONLY) add(format(code))
                if (load == LoadStrategy.ALL) add(scriptPart(code))
                if (load != LoadStrategy.CURRENT_ONLY) add(languagePart(code))
            } else {
                add(format(code))
            }
        }
        for (fallbackCode in fallbackCodes(fallback, code)) {
            val formatted = format(fallbackCode)
            if (formatted !in codes) add(formatted)
        }
        return codes
    }

    /**
     * The direction of [code], as i18next's `dir()` answers when the runtime can't tell: a language in i18next's list
     * of right-to-left languages (or with an `Arab` script) is right to left; one with a `Latn` script, or no language
     * at all, is left to right.
     */
    public fun direction(code: String?): LanguageDirection {
        if (code == null) return LanguageDirection.LTR
        val lowered = code.lowercase()
        // i18next requires the script to start at index 2 or later.
        if (lowered.indexOf("-latn") >= 2) return LanguageDirection.LTR
        if (languagePart(code) in rightToLeftLanguages) return LanguageDirection.RTL
        return if (lowered.indexOf("-arab") >= 2) LanguageDirection.RTL else LanguageDirection.LTR
    }

    private companion object {
        /** From i18next 27.2.2. */
        val rightToLeftLanguages: Set<String> =
            (
                "ar shu sqr ssh xaa yhd yud aao abh abv acm acq acw acx acy adf ads aeb aec afb ajp apc apd arb arq " +
                    "ars ary arz auz avl ayh ayl ayn ayp bbz pga he iw ps pbt pbu pst prp prd ug ur ydd yds yih ji " +
                    "yi hbo men xmn fa jpr peo pes prs dv sam ckb"
            ).split(' ').toSet()
    }
}
