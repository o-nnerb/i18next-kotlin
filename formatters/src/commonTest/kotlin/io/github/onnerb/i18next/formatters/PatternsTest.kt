// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import kotlin.test.Test
import kotlin.test.assertEquals

class PatternsTest {
    @Test
    fun hourCycleWithoutSkeletons() {
        val none: (String) -> String? = { null }
        assertEquals("HH:mm", withHourCycle("h:mm a", "h:mm a", false, 'H', none).let(::paddingHour))
        assertEquals("d.M.y, h:mm a", withHourCycle("d.M.y, HH:mm", "HH:mm", true, null, none).replace("hh", "h"))
        assertEquals("K:mm a", withHourCycle("h:mm a", "h:mm a", true, 'K', none))
    }

    @Test
    fun widthsFollowTheSkeletonButKeepTheirKind() {
        assertEquals("MMMM d, y", adjustingWidths("MMM d, y", "yMMMMd"))
        assertEquals("dd/MM/y", adjustingWidths("d/M/y", "yMMdd"))
        assertEquals("d 'de' MMM", adjustingWidths("d 'de' MMM", "Md"))
        assertEquals("EEEE, d", adjustingWidths("EEE, d", "EEEEd"))
    }
}
