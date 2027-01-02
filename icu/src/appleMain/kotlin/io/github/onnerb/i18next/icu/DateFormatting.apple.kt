// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterFullStyle
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSDateFormatterStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.distantPast
import platform.Foundation.knownTimeZoneNames
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.Foundation.timeZoneWithName
import kotlin.math.roundToLong

private fun timeZone(zone: Zone?): NSTimeZone =
    when (zone) {
        null -> {
            NSTimeZone.localTimeZone
        }

        is Zone.Offset -> {
            NSTimeZone.timeZoneForSecondsFromGMT(zone.seconds.toLong())
        }

        is Zone.Named -> {
            // `Intl` treats UTC and GMT as one zone, "UTC"; Foundation's "UTC" is the Greenwich zone instead.
            val isUtc = zone.name.lowercase() in setOf("utc", "gmt", "etc/utc", "etc/gmt")
            // `Intl` reads the names of zones in any case.
            val name =
                NSTimeZone.knownTimeZoneNames.firstOrNull { (it as String).equals(zone.name, ignoreCase = true) }
            requireNotNull(NSTimeZone.timeZoneWithName(if (isUtc) "Etc/UTC" else name as String? ?: zone.name)) {
                "invalid time zone ${zone.name}"
            }
        }
    }

internal actual fun epochMilliseconds(
    time: CivilTime,
    zone: Zone?,
): Long {
    // `NSCalendar` is Julian before 1582: the days are counted here, and the zone takes its offset away.
    if (time.year < 1583) {
        val seconds =
            daysFromEpoch(time.year, time.month, time.day) * 86_400 +
                time.hour * 3_600 + time.minute * 60 + time.second
        val utc = NSDate.dateWithTimeIntervalSince1970(seconds.toDouble())
        return (seconds - timeZone(zone).secondsFromGMTForDate(utc)) * 1_000 + time.millisecond
    }
    val calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian)
    calendar.timeZone = timeZone(zone)
    val components = NSDateComponents()
    components.year = time.year.toLong()
    components.month = time.month.toLong()
    components.day = time.day.toLong()
    components.hour = time.hour.toLong()
    components.minute = time.minute.toLong()
    components.second = time.second.toLong()
    val date = requireNotNull(calendar.dateFromComponents(components)) { "not a date" }
    return date.timeIntervalSince1970.roundToLong() * 1000 + time.millisecond
}

private fun style(name: String?): NSDateFormatterStyle =
    when (name) {
        "full" -> NSDateFormatterFullStyle
        "long" -> NSDateFormatterLongStyle
        "medium" -> NSDateFormatterMediumStyle
        "short" -> NSDateFormatterShortStyle
        else -> NSDateFormatterNoStyle
    }

internal actual fun formatDate(
    milliseconds: Long,
    spec: DateSpec,
    zone: Zone?,
    language: String?,
): String {
    val format = NSDateFormatter()
    format.locale = localeOf(language)
    format.timeZone = timeZone(zone)
    // `Intl` counts every date in the Gregorian calendar; Foundation turns to the Julian one before 1582.
    format.gregorianStartDate = NSDate.distantPast
    val cycle = if (spec.hour12 == null) spec.hourCycle else null
    val symbol = mapOf("h11" to 'K', "h12" to 'h', "h23" to 'H', "h24" to 'k')[cycle]

    if (spec.dateStyle != null || spec.timeStyle != null) {
        format.dateStyle = style(spec.dateStyle)
        format.timeStyle = style(spec.timeStyle)
        val hour12 = spec.hour12 ?: symbol?.let { it == 'K' || it == 'h' }
        if (spec.timeStyle != null && hour12 != null) {
            val timeOnly = NSDateFormatter()
            timeOnly.locale = format.locale
            timeOnly.dateStyle = NSDateFormatterNoStyle
            timeOnly.timeStyle = style(spec.timeStyle)
            format.dateFormat =
                withHourCycle(format.dateFormat, timeOnly.dateFormat, hour12, symbol) {
                    NSDateFormatter.dateFormatFromTemplate(it, options = 0u, locale = format.locale)
                }
        }
    } else {
        format.setLocalizedDateFormatFromTemplate(template(spec, symbol))
        if (spec.hour == "2-digit") format.dateFormat = paddingHour(format.dateFormat)
        if (symbol != null) format.dateFormat = replacingHour(format.dateFormat, symbol)
    }
    return format.stringFromDate(NSDate.dateWithTimeIntervalSince1970(milliseconds / 1000.0))
}

// The ICU skeleton of the fields.
private fun template(
    spec: DateSpec,
    cycle: Char?,
): String {
    fun width(
        value: String?,
        symbol: String,
    ): String =
        when (value) {
            null -> ""
            "long" -> symbol.repeat(4)
            "short" -> symbol.repeat(3)
            "narrow" -> symbol.repeat(5)
            "2-digit" -> symbol.repeat(2)
            else -> symbol
        }

    val hour =
        when {
            spec.hour12 != null -> if (spec.hour12) "h" else "H"

            // The pattern for 12 or 24 hours; the letter itself is put in afterwards.
            cycle != null -> if (cycle == 'h' || cycle == 'K') "h" else "H"

            else -> "j"
        }
    return width(spec.weekday, "E") +
        width(spec.era, "G").let { if (spec.era == "short") "G" else it } +
        (spec.year?.let { if (it == "2-digit") "yy" else "y" } ?: "") +
        width(spec.month, "M") +
        width(spec.day, "d") +
        width(spec.hour, hour) +
        width(spec.minute, "m") +
        width(spec.second, "s") +
        when (spec.timeZoneName) {
            "short" -> "z"
            "long" -> "zzzz"
            else -> ""
        }
}
