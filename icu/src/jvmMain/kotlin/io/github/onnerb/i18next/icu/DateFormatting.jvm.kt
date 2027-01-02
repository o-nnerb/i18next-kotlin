// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

private fun zoneId(zone: Zone?): ZoneId =
    when (zone) {
        null -> {
            ZoneId.systemDefault()
        }

        is Zone.Offset -> {
            ZoneOffset.ofTotalSeconds(zone.seconds)
        }

        is Zone.Named -> {
            val isUtc = zone.name.lowercase() in setOf("utc", "gmt", "etc/utc", "etc/gmt")
            // `Intl` reads the names of zones in any case, and the short ones Java keeps apart, such as `EST`.
            val name = ZoneId.getAvailableZoneIds().firstOrNull { it.equals(zone.name, ignoreCase = true) }
            ZoneId.of(if (isUtc) "UTC" else name ?: zone.name, ZoneId.SHORT_IDS)
        }
    }

internal actual fun epochMilliseconds(
    time: CivilTime,
    zone: Zone?,
): Long =
    LocalDateTime
        .of(time.year, time.month, time.day, time.hour, time.minute, time.second, time.millisecond * 1_000_000)
        .atZone(zoneId(zone))
        .toInstant()
        .toEpochMilli()

internal actual fun formatDate(
    milliseconds: Long,
    spec: DateSpec,
    zone: Zone?,
    language: String?,
): String {
    val locale = localeOf(language)
    return DateTimeFormatter
        .ofPattern(pattern(spec, locale), locale)
        .format(Instant.ofEpochMilli(milliseconds).atZone(zoneId(zone)))
}

private fun localized(
    date: FormatStyle?,
    time: FormatStyle?,
    locale: Locale,
): String = DateTimeFormatterBuilder.getLocalizedDateTimePattern(date, time, IsoChronology.INSTANCE, locale)

// Java before 19 can't compose a pattern from fields: only those of the locale's own styles, and the simple ones.
private fun pattern(
    spec: DateSpec,
    locale: Locale,
): String {
    if (spec.dateStyle != null || spec.timeStyle != null) {
        val date = spec.dateStyle?.let { FormatStyle.valueOf(it.uppercase()) }
        // The long and full time styles of Java name the zone, and are spelled out here to be alike on Android.
        val time = spec.timeStyle?.let { if (it == "short") FormatStyle.SHORT else FormatStyle.MEDIUM }
        val zone =
            when (spec.timeStyle) {
                "long" -> " z"
                "full" -> " zzzz"
                else -> ""
            }
        var pattern = localized(date, time, locale)
        if (time != null) {
            val own = localized(null, time, locale)
            pattern = withCycle(pattern, own, spec, if (time == FormatStyle.SHORT) "" else ":ss", locale)
        }
        return pattern + zone
    }

    val dateFields = listOfNotNull(spec.weekday, spec.era, spec.year, spec.month, spec.day)
    val hasTime = spec.hour != null || spec.minute != null || spec.second != null
    val dateStyle = if (dateFields.isEmpty()) null else dateStyle(spec)
    val zone =
        when (spec.timeZoneName) {
            "short" -> " z"
            "long" -> " zzzz"
            else -> ""
        }

    if (!hasTime) {
        if (dateStyle != null) return adjusted(localized(dateStyle, null, locale), spec) + zone
        require(dateFields.size == 1) { "this combination of date fields is not supported on the JVM" }
        return singleField(spec) + zone
    }

    require(spec.hour != null && spec.minute != null) { "a time needs an hour and a minute on the JVM" }
    require(dateFields.isEmpty() || dateStyle != null) { "this combination of date fields is not supported on the JVM" }
    require(spec.hour != "2-digit" || spec.hourCycle == "h23") { "2-digit hours are not supported on the JVM" }
    val timeStyle = if (spec.second == null) FormatStyle.SHORT else FormatStyle.MEDIUM
    var pattern = localized(dateStyle, timeStyle, locale)
    val seconds = if (spec.second == null) "" else ":ss"
    pattern = withCycle(pattern, localized(null, timeStyle, locale), spec, seconds, locale)
    val date = if (dateStyle != null) adjusted(localized(dateStyle, null, locale), spec) else null
    if (date != null) pattern = pattern.replace(localized(dateStyle, null, locale), date)
    return pattern + zone
}

// [pattern] with its time, [own] as the locale writes it, counting the hours as `hour12` or `hourCycle` ask.
private fun withCycle(
    pattern: String,
    own: String,
    spec: DateSpec,
    seconds: String,
    locale: Locale,
): String {
    val cycle = spec.hour12?.let { if (it) "h12" else "h23" } ?: spec.hourCycle ?: return pattern
    val wanted =
        when (cycle) {
            "h23" -> "HH:mm$seconds"
            "h24" -> "kk:mm$seconds"
            "h11" -> "K:mm$seconds a"
            else -> twelveHours(locale, seconds)
        }
    // The locale's own pattern is kept when it already counts the hours that way. Quoted words don't count: the `h`
    // of `HH 'h' mm` in `fr-CA` is one.
    val symbol = mapOf("h11" to 'K', "h12" to 'h', "h23" to 'H', "h24" to 'k').getValue(cycle)
    return if (symbol in patternFields(own)) pattern else pattern.replace(own, wanted)
}

// Japanese, Chinese and Korean say the part of the day before the time.
private fun twelveHours(
    locale: Locale,
    seconds: String,
): String =
    when (locale.language) {
        "ja", "zh" -> "ah:mm$seconds"
        "ko" -> "a h:mm$seconds"
        else -> "h:mm$seconds a"
    }

private fun dateStyle(spec: DateSpec): FormatStyle? {
    if (spec.era != null || spec.year == null || spec.month == null || spec.day == null) return null
    return when {
        spec.weekday == "long" && spec.month == "long" -> FormatStyle.FULL
        spec.weekday != null -> null
        spec.month == "long" -> FormatStyle.LONG
        spec.month == "short" -> FormatStyle.MEDIUM
        spec.month == "numeric" || spec.month == "2-digit" -> FormatStyle.SHORT
        else -> null
    }
}

// The patterns of a locale write the year, and pad, as their style does, not as the fields ask.
private fun adjusted(
    pattern: String,
    spec: DateSpec,
): String {
    val isNumeric = spec.month == "numeric" || spec.month == "2-digit"
    if (!isNumeric && spec.year != "2-digit") return pattern
    var result = pattern.replace(Regex("y+"), if (spec.year == "2-digit") "yy" else "y")
    if (!isNumeric) return result
    if (spec.month == "2-digit") result = result.replace(Regex("M+"), "MM")
    if (spec.day == "2-digit") result = result.replace(Regex("d+"), "dd")
    return result
}

private fun singleField(spec: DateSpec): String {
    fun width(
        value: String,
        symbol: String,
    ): String =
        when (value) {
            "long" -> symbol.repeat(4)
            "short" -> symbol.repeat(3)
            "narrow" -> symbol.repeat(5)
            "2-digit" -> symbol.repeat(2)
            else -> symbol
        }
    spec.weekday?.let { return width(it, "E") }
    spec.month?.let { return width(it, "L") }
    spec.day?.let { return width(it, "d") }
    spec.year?.let { return if (it == "2-digit") "yy" else "y" }
    return width(requireNotNull(spec.era), "G")
}
