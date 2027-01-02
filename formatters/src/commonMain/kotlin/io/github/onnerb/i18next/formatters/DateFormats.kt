// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.FormatContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

/** A moment to be shown: either fixed, or a wall clock time of the zone it is shown in. */
internal sealed interface DateInput {
    data class Instant(
        val epochMilliseconds: Long,
    ) : DateInput

    data class Local(
        val year: Int,
        val month: Int,
        val day: Int,
        val hour: Int = 0,
        val minute: Int = 0,
        val second: Int = 0,
        val millisecond: Int = 0,
    ) : DateInput
}

/** `full`, `long`, `medium` or `short` styles, or a CLDR [skeleton] of the fields asked for; never both. */
internal data class DateRequest(
    val dateStyle: String? = null,
    val timeStyle: String? = null,
    val skeleton: String = "",
    /** 12 or 24 hours when asked for; null leaves it to the locale. */
    val hour12: Boolean? = null,
    /** The hour letter `hourCycle` asks for: `K`, `h`, `H` or `k`. */
    val hourSymbol: Char? = null,
    val twoDigitHour: Boolean = false,
    /** An IANA name, `UTC` or an offset as `+05:30`; null is the device's zone. */
    val timeZone: String? = null,
)

internal expect fun platformDateTime(
    input: DateInput,
    language: String?,
    request: DateRequest,
): String

internal fun formatDateTime(
    value: JsonElement,
    context: FormatContext,
): JsonElement {
    val request = dateRequest(FormatOptions(context.options))
    return JsonPrimitive(platformDateTime(dateInput(value), context.language, request))
}

internal fun dateRequest(options: FormatOptions): DateRequest {
    val zone =
        options.string("timeZone")?.let {
            if (it.lowercase() in setOf("utc", "gmt", "etc/utc", "etc/gmt")) "UTC" else offset(it) ?: it
        }
    val styles = arrayOf("full", "long", "medium", "short")
    val dateStyle = options.choice("dateStyle", *styles)
    val timeStyle = options.choice("timeStyle", *styles)
    val hourCycle = options.choice("hourCycle", "h11", "h12", "h23", "h24")
    // `hour12` wins over `hourCycle`, which then says nothing.
    val hour12 = options.bool("hour12")
    val symbol =
        if (hour12 != null) {
            null
        } else {
            mapOf("h11" to 'K', "h12" to 'h', "h23" to 'H', "h24" to 'k')[hourCycle]
        }
    val hours = hour12 ?: symbol?.let { it == 'K' || it == 'h' }
    var skeleton = skeleton(options, hours)

    if (dateStyle != null || timeStyle != null) {
        if (skeleton.isNotEmpty()) fail("dateStyle and timeStyle can't be mixed with fields")
    } else {
        // `Intl` shows the date when no date or time field is asked for, a zone name being no field.
        val fields =
            listOf("weekday", "year", "month", "day", "dayPeriod", "hour", "minute", "second", "fractionalSecondDigits")
        if (fields.none { options.string(it) != null }) skeleton = "yMd$skeleton"
    }
    return DateRequest(
        dateStyle = dateStyle,
        timeStyle = timeStyle,
        skeleton = skeleton,
        hour12 = hours,
        hourSymbol = symbol,
        twoDigitHour = options.string("hour") == "2-digit",
        timeZone = zone,
    )
}

/** The CLDR skeleton for `weekday`, `year`, `month`, `hour`, …, or an empty text when none is given. */
private fun skeleton(
    options: FormatOptions,
    hour12: Boolean?,
): String {
    val text = StringBuilder()

    fun field(
        name: String,
        vararg symbols: Pair<String, String>,
    ) {
        val choice = options.choice(name, *symbols.map { it.first }.toTypedArray()) ?: return
        text.append(symbols.first { it.first == choice }.second)
    }

    field("era", "long" to "GGGG", "short" to "G", "narrow" to "GGGGG")
    field("year", "numeric" to "y", "2-digit" to "yy")
    field("month", "numeric" to "M", "2-digit" to "MM", "long" to "MMMM", "short" to "MMM", "narrow" to "MMMMM")
    field("weekday", "long" to "EEEE", "short" to "EEE", "narrow" to "EEEEE")
    field("day", "numeric" to "d", "2-digit" to "dd")
    field("dayPeriod", "narrow" to "BBBBB", "short" to "B", "long" to "BBBB")
    val hour =
        when (hour12) {
            true -> "h"
            false -> "H"
            null -> "j"
        }
    field("hour", "numeric" to hour, "2-digit" to hour + hour)
    field("minute", "numeric" to "m", "2-digit" to "mm")
    field("second", "numeric" to "s", "2-digit" to "ss")
    options.int("fractionalSecondDigits")?.let {
        if (it !in 1..3) fail("fractionalSecondDigits must be 1..3")
        text.append("S".repeat(it))
    }
    field(
        "timeZoneName",
        "short" to "z",
        "long" to "zzzz",
        "shortOffset" to "O",
        "longOffset" to "OOOO",
        "shortGeneric" to "v",
        "longGeneric" to "vvvv",
    )
    return text.toString()
}

private val offsetText = Regex("([+-])(\\d{2})(?::?(\\d{2}))?")

/** `+03`, `-0330` or `+05:30`, the offsets `Intl` takes as a `timeZone`, as `+05:30`; null for a name. */
private fun offset(text: String): String? {
    if (!text.startsWith('+') && !text.startsWith('-')) return null
    val match = offsetText.matchEntire(text) ?: fail("invalid time zone $text")
    val (sign, hours, minutes) = match.destructured
    if (hours.toInt() >= 24 || minutes.ifEmpty { "0" }.toInt() >= 60) fail("invalid time zone $text")
    return "$sign$hours:${minutes.ifEmpty { "00" }}"
}

/**
 * JavaScript reads a number (or numeric text, or a boolean) as milliseconds since the epoch. Beyond what `Intl`
 * accepts, text is also read as an ISO 8601 date, since JSON has no date type. Text that names no zone, a date on its
 * own included, is a time of the zone it is going to be shown in.
 */
internal fun dateInput(value: JsonElement): DateInput {
    val primitive = (value as? JsonPrimitive)?.takeIf { it != JsonNull } ?: fail("not a date")
    val number = primitive.asNumber()
    if (number != null) {
        // What a JavaScript `Date` can hold: a hundred million days to either side of 1970.
        if (!number.isFinite() || abs(number) > 8.64e15) fail("date out of range")
        return DateInput.Instant(number.toLong())
    }
    return isoDate(primitive.content) ?: fail("not a date: ${primitive.content}")
}

private val isoText =
    Regex("(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.(\\d+))?)?(Z|[+-]\\d{2}:?\\d{2})?)?")

private fun isoDate(text: String): DateInput? {
    val match = isoText.matchEntire(text) ?: return null
    val groups = match.groupValues

    fun number(index: Int): Int = groups[index].ifEmpty { "0" }.toInt()
    val local =
        DateInput.Local(
            year = number(1),
            month = number(2),
            day = number(3),
            hour = number(4),
            minute = number(5),
            second = number(6),
            millisecond = groups[7].padEnd(3, '0').take(3).toInt(),
        )
    val valid =
        local.month in 1..12 && local.day in 1..daysIn(local.year, local.month) &&
            local.hour < 24 && local.minute < 60 && local.second < 60
    if (!valid) return null

    val zone = groups[8]
    if (zone.isEmpty()) return local
    var offsetMinutes = 0
    if (zone != "Z") {
        val digits = zone.drop(1).replace(":", "")
        offsetMinutes = digits.take(2).toInt() * 60 + digits.drop(2).toInt()
        if (zone.startsWith('-')) offsetMinutes = -offsetMinutes
    }
    val seconds =
        daysFromEpoch(local.year, local.month, local.day) * 86_400 +
            local.hour * 3_600 + (local.minute - offsetMinutes) * 60 + local.second
    return DateInput.Instant(seconds * 1_000 + local.millisecond)
}

private fun daysIn(
    year: Int,
    month: Int,
): Int =
    when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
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
