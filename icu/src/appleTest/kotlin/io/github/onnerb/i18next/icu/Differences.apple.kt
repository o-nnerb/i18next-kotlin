// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

// The scenarios were recorded with a newer ICU than some of the systems the tests run on.
internal actual fun platformDifference(scenario: IcuCase): String? =
    if (scenario.language == "hi-IN" && ", time" in scenario.message) {
        "the day period of a Hindi time depends on the release of ICU"
    } else {
        null
    }

internal actual fun platformUnsupported(scenario: IcuCase): Boolean = false
