// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

/** Helpers for CLDR date patterns, whose quoted text is not made of fields. */
internal fun patternFields(pattern: String): List<Char> {
    var quoted = false
    return pattern
        .filter { character ->
            if (character == '\'') quoted = !quoted
            !quoted && (character in 'a'..'z' || character in 'A'..'Z')
        }.toList()
}

/** Writes every hour field of [pattern] with [symbol]. */
internal fun replacingHour(
    pattern: String,
    symbol: Char,
): String {
    var quoted = false
    return buildString {
        for (character in pattern) {
            if (character == '\'') quoted = !quoted
            append(if (!quoted && character in "hHkK") symbol else character)
        }
    }
}

/** Gives an hour written with one digit two, which `2-digit` asks for and locales may not keep. */
internal fun paddingHour(pattern: String): String {
    var quoted = false
    for ((index, character) in pattern.withIndex()) {
        if (character == '\'') quoted = !quoted
        if (!quoted && character in "hHkK") {
            val single = pattern.getOrNull(index - 1) != character && pattern.getOrNull(index + 1) != character
            return if (single) pattern.substring(0, index) + character + pattern.substring(index) else pattern
        }
    }
    return pattern
}

/**
 * Rewrites the hour of a `timeStyle` [pattern] to 12 or 24 hours, written with [symbol] when given. [timeOnly] is the
 * locale's pattern of the same style without a date, and [bestPattern] its pattern for a skeleton, where the platform
 * can tell. Going between 12 and 24 hours takes the locale's own time, put where the old one was, so the words around
 * it stay.
 */
internal fun withHourCycle(
    pattern: String,
    timeOnly: String,
    hour12: Boolean,
    symbol: Char?,
    bestPattern: (String) -> String?,
): String {
    var result = pattern
    val fields = patternFields(timeOnly)
    if (fields.any { it == 'h' || it == 'K' } != hour12) {
        val skeleton =
            buildString {
                append(if (hour12) "h" else "H")
                if ('m' in fields) append("m")
                if ('s' in fields) append("s")
                if (fields.any { it == 'z' || it == 'v' }) append("z")
            }
        var replacement = bestPattern(skeleton)
        // The locale may give the hour its own width, where `Intl` keeps the one the pattern had.
        if (fields.count { it in "hHkK" } == 2) replacement = replacement?.let(::paddingHour)
        result =
            if (replacement != null && timeOnly in pattern) {
                pattern.replace(timeOnly, replacement)
            } else {
                rewritingHour(pattern, hour12)
            }
    }
    return if (symbol != null) replacingHour(result, symbol) else result
}

private val dayPeriod = Regex("[\\s\u00A0\u202F]*[abB]+[\\s\u00A0\u202F]*")

private val lastTimeField = Regex("([hK](?::mm)?(?::ss)?|[hK][.]mm(?:[.]ss)?)")

/** Without skeletons: the letters are changed, and AM and PM added or taken away. */
private fun rewritingHour(
    pattern: String,
    hour12: Boolean,
): String {
    val replaced = replacingHour(pattern, if (hour12) 'h' else 'H')
    val hasPeriod = patternFields(replaced).any { it == 'a' || it == 'b' || it == 'B' }
    if (!hour12) return replaced.replace(dayPeriod, " ").trim()
    if (hasPeriod) return replaced
    val time = lastTimeField.findAll(replaced).lastOrNull() ?: return replaced
    val end = time.range.last + 1
    return replaced.substring(0, end) + " a" + replaced.substring(end)
}

/**
 * Writes the year, month, weekday and day of [pattern] with the widths [skeleton] asks for, as ICU does and the JDK
 * doesn't. A number stays a number and a name a name.
 */
internal fun adjustingWidths(
    pattern: String,
    skeleton: String,
): String {
    var quoted = false
    var index = 0
    return buildString {
        while (index < pattern.length) {
            val character = pattern[index]
            var end = index + 1
            while (end < pattern.length && pattern[end] == character) end++
            var length = end - index
            if (character == '\'') {
                // Each quote of a run opens or closes.
                if (length % 2 == 1) quoted = !quoted
            } else if (!quoted) {
                val field =
                    when (character) {
                        'L' -> 'M'
                        'c' -> 'E'
                        else -> character
                    }
                val asked = skeleton.count { it == field }
                // Up to two letters of a month or day are digits; a weekday is always a name.
                val sameKind = field == 'E' || (asked <= 2) == (length <= 2)
                if (field in "yMEd" && asked > 0 && sameKind) length = asked
            }
            repeat(length) { append(character) }
            index = end
        }
    }
}

/** Days from 1970-01-01 in the proleptic Gregorian calendar. */
internal fun daysFromEpoch(
    year: Int,
    month: Int,
    day: Int,
): Long {
    // Counted in years that start in March, so that the leap day is the last one.
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = y.floorDiv(400)
    val yearOfEra = y - era * 400
    val dayOfYear = (153 * ((month + 9) % 12) + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era * 146_097 + dayOfEra - 719_468
}
