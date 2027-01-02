// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import io.github.onnerb.i18next.Format
import io.github.onnerb.i18next.FormatContext
import io.github.onnerb.i18next.interpolationString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

/** A time zone: an offset written as one (`+05:30`), or else a name. */
internal sealed interface Zone {
    data class Named(
        val name: String,
    ) : Zone

    data class Offset(
        val seconds: Int,
    ) : Zone
}

/** The `Intl.DateTimeFormat` options, validated. */
internal data class DateSpec(
    val dateStyle: String? = null,
    val timeStyle: String? = null,
    val weekday: String? = null,
    val era: String? = null,
    val year: String? = null,
    val month: String? = null,
    val day: String? = null,
    val hour: String? = null,
    val minute: String? = null,
    val second: String? = null,
    val timeZoneName: String? = null,
    val hourCycle: String? = null,
    val hour12: Boolean? = null,
)

/** A date and time with no zone of its own. */
internal data class CivilTime(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val millisecond: Int,
)

/** The instant, in milliseconds since 1970, of [time] on the clocks of [zone] (the system's when null). */
internal expect fun epochMilliseconds(
    time: CivilTime,
    zone: Zone?,
): Long

/** Throws for a zone or a combination of fields that can't be shown. */
internal expect fun formatDate(
    milliseconds: Long,
    spec: DateSpec,
    zone: Zone?,
    language: String?,
): String

// `Intl` refuses what a JavaScript `Date` can't hold: a hundred million days to either side of 1970.
private const val MAXIMUM_MILLISECONDS = 8.64e15

private val isoDate =
    Regex(
        """(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?(Z|[+-]\d{2}(?::?\d{2})?)?)?""",
    )
private val offsetZone = Regex("""([+-])(\d{2})(?::?(\d{2}))?""")

/** `{x, date, …}` and `{x, time, …}` with the platform's formatter. */
internal object PlatformDateFormat : Format {
    override fun format(
        value: JsonElement,
        context: FormatContext,
    ): JsonElement {
        val options = context.options

        fun text(name: String): String? = options[name]?.interpolationString()

        fun choice(
            name: String,
            vararg allowed: String,
        ): String? {
            val given = text(name) ?: return null
            require(given in allowed) { "$name: $given is not supported" }
            return given
        }

        for (name in listOf("dayPeriod", "fractionalSecondDigits")) {
            require(text(name) == null) { "$name is not supported" }
        }
        val styles = arrayOf("full", "long", "medium", "short")
        val widths = arrayOf("long", "short", "narrow")
        val numeric = arrayOf("numeric", "2-digit")
        var spec =
            DateSpec(
                dateStyle = choice("dateStyle", *styles),
                timeStyle = choice("timeStyle", *styles),
                weekday = choice("weekday", *widths),
                era = choice("era", *widths),
                year = choice("year", *numeric),
                month = choice("month", *numeric, *widths),
                day = choice("day", *numeric),
                hour = choice("hour", *numeric),
                minute = choice("minute", *numeric),
                second = choice("second", *numeric),
                timeZoneName = choice("timeZoneName", "short", "long"),
                hourCycle = choice("hourCycle", "h11", "h12", "h23", "h24"),
                hour12 = text("hour12")?.toBooleanStrictOrNull(),
            )
        val fields =
            listOf(spec.weekday, spec.era, spec.year, spec.month, spec.day, spec.hour, spec.minute, spec.second)
        if (spec.dateStyle != null || spec.timeStyle != null) {
            require(fields.all { it == null } && spec.timeZoneName == null) {
                "dateStyle and timeStyle can't be mixed with components"
            }
        } else if (fields.all { it == null }) {
            // `Intl` shows the date when no date or time field is asked for, a zone name being no field.
            spec = spec.copy(year = "numeric", month = "numeric", day = "numeric")
        }

        val zone = text("timeZone")?.let(::zone)
        return JsonPrimitive(formatDate(milliseconds(value, zone), spec, zone, context.language))
    }

    private fun zone(name: String): Zone {
        val offset = offsetZone.matchEntire(name) ?: return Zone.Named(name)
        val (sign, hours, minutes) = offset.destructured
        val seconds = hours.toInt() * 3600 + (minutes.toIntOrNull() ?: 0) * 60
        return Zone.Offset(if (sign == "-") -seconds else seconds)
    }

    // JavaScript reads a number (or numeric text, or a boolean) as milliseconds since the epoch. Beyond what `Intl`
    // accepts, text is also read as an ISO 8601 date, since JSON has no date type. One that names no zone, a date on its
    // own included, is a time of the zone it is going to be shown in.
    private fun milliseconds(
        value: JsonElement,
        zone: Zone?,
    ): Long {
        val number = javaScriptToNumber(value)
        if (!number.isNaN()) {
            require(abs(number) <= MAXIMUM_MILLISECONDS) { "date out of range" }
            return number.toLong()
        }
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
        val match = requireNotNull(text?.let(isoDate::matchEntire)) { "not a date" }
        val parts = match.groupValues

        fun part(
            index: Int,
            range: IntRange,
        ): Int {
            val given = parts[index].ifEmpty { "0" }.toInt()
            require(given in range) { "not a date" }
            return given
        }

        val year = parts[1].toInt()
        val month = part(2, 1..12)
        val leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
        val days = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        val time =
            CivilTime(
                year = year,
                month = month,
                day = part(3, 1..days[month - 1]),
                hour = part(4, 0..23),
                minute = part(5, 0..59),
                second = part(6, 0..59),
                millisecond = parts[7].padEnd(3, '0').take(3).toInt(),
            )
        val written = parts[8]
        return when {
            written.isEmpty() -> epochMilliseconds(time, zone)
            written == "Z" -> epochMilliseconds(time, Zone.Offset(0))
            else -> epochMilliseconds(time, zone(written))
        }
    }
}
