// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

// Fields the JDK can't put together into a pattern.
private val unsupportedSkeletons = Regex("""::(MMMMd|yyMMM|EEEdMMM|yMMMMM|GGGGy|hhmmss)}""")

private val number = Regex("""#|, number""")
private val dateOrTime = Regex(""", (date|time)""")

internal actual fun platformUnsupported(scenario: IcuCase): Boolean =
    unsupportedSkeletons.containsMatchIn(scenario.message)

internal actual fun platformDifference(scenario: IcuCase): String? =
    when {
        platformUnsupported(scenario) -> {
            null
        }

        scenario.language in setOf("pl-PL", "hi-IN") && number.containsMatchIn(scenario.message) -> {
            "the JDK has no minimum grouping (pl) nor groups of two digits (hi)"
        }

        // The JDK has its own copy of the CLDR patterns, and keeps Latin digits in Arabic dates.
        scenario.language in setOf("ar-EG", "cy", "de-DE", "hi-IN", "ja-JP") &&
            dateOrTime.containsMatchIn(scenario.message) -> {
            "the JDK's dates differ from ICU's"
        }

        else -> {
            null
        }
    }
