// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import java.lang.reflect.Method
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.chrono.Chronology
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal actual fun platformDateTime(
    input: DateInput,
    language: String?,
    request: DateRequest,
): String {
    val locale = localeOf(language)
    val zone =
        request.timeZone?.let { given ->
            // `Intl` reads the names of zones in any case.
            val name = ZoneId.getAvailableZoneIds().firstOrNull { it.equals(given, ignoreCase = true) } ?: given
            runCatching { ZoneId.of(name, ZoneId.SHORT_IDS) }.getOrNull() ?: fail("invalid time zone $given")
        } ?: ZoneId.systemDefault()
    val instant =
        when (input) {
            is DateInput.Instant -> {
                Instant.ofEpochMilli(input.epochMilliseconds)
            }

            is DateInput.Local -> {
                LocalDateTime
                    .of(
                        input.year,
                        input.month,
                        input.day,
                        input.hour,
                        input.minute,
                        input.second,
                        input.millisecond * 1_000_000,
                    ).atZone(zone)
                    .toInstant()
            }
        }

    if (request.dateStyle == null && request.timeStyle == null) {
        var pattern =
            Skeletons.pattern(request.skeleton, locale)
                ?: numericDatePattern(locale).takeIf { request.skeleton == "yMd" }
                ?: fail("no pattern for ${request.skeleton}: date and time fields need Android or JDK 19")
        if (request.twoDigitHour) pattern = paddingHour(pattern)
        request.hourSymbol?.let { pattern = replacingHour(pattern, it) }
        // Android's patterns are ICU's, which `SimpleDateFormat` is the one to read there.
        if (Skeletons.isAndroid) {
            val format = SimpleDateFormat(pattern, locale)
            format.timeZone = TimeZone.getTimeZone(zone)
            return format.format(Date.from(instant))
        }
        return format(pattern, locale, instant, zone)
    }

    val date = request.dateStyle?.let(::style)
    val time = request.timeStyle?.let(::style)
    var pattern = stylePattern(date, time, locale)
    val hour12 = request.hour12
    if (time != null && hour12 != null) {
        pattern =
            withHourCycle(pattern, stylePattern(null, time, locale), hour12, request.hourSymbol) {
                Skeletons.pattern(it, locale)
            }
    }
    return format(pattern, locale, instant, zone)
}

private fun format(
    pattern: String,
    locale: Locale,
    instant: Instant,
    zone: ZoneId,
): String =
    DateTimeFormatter
        .ofPattern(pattern, locale)
        .withDecimalStyle(DecimalStyle.of(locale))
        .format(instant.atZone(zone))

private fun style(name: String): FormatStyle = FormatStyle.valueOf(name.uppercase(Locale.ROOT))

private fun stylePattern(
    date: FormatStyle?,
    time: FormatStyle?,
    locale: Locale,
): String {
    val chronology: Chronology = IsoChronology.INSTANCE
    return DateTimeFormatterBuilder.getLocalizedDateTimePattern(date, time, chronology, locale)
}

/** The short date with its year in full, which is what `Intl` shows when nothing is asked for. */
private fun numericDatePattern(locale: Locale): String =
    stylePattern(FormatStyle.SHORT, null, locale).replace(Regex("(?<!y)yy(?!y)"), "y")

/**
 * The locale's pattern for a set of fields. Java 11 has no API for it, so the platform's is looked up: Android's
 * `DateFormat.getBestDateTimePattern`, or the one the JDK has since version 19.
 */
private object Skeletons {
    private val android: Method? =
        runCatching {
            Class
                .forName("android.text.format.DateFormat")
                .getMethod("getBestDateTimePattern", Locale::class.java, String::class.java)
        }.getOrNull()

    private val jdk: Method? =
        runCatching {
            DateTimeFormatterBuilder::class.java.getMethod(
                "getLocalizedDateTimePattern",
                String::class.java,
                Chronology::class.java,
                Locale::class.java,
            )
        }.getOrNull()

    val isAndroid: Boolean get() = android != null

    /** Null when neither platform can tell, and for a skeleton the platform has no pattern for. */
    fun pattern(
        skeleton: String,
        locale: Locale,
    ): String? {
        android?.let { return it.invoke(null, locale, skeleton) as String }
        val method = jdk ?: return null
        // A minute or a second alone is the same everywhere, and no locale data lists it.
        if (skeleton in setOf("m", "mm", "s", "ss")) return skeleton
        fullDate(skeleton, locale)?.let { return it }

        fun lookUp(fields: String): String? =
            runCatching { method.invoke(null, fields, IsoChronology.INSTANCE, locale) as String }.getOrNull()

        // The JDK only finds the skeletons the locale data lists: each field written short, a date or a time.
        val date = skeleton.filter { it in "GyMEd" }
        val time = skeleton.filter { it in "BjhHms" }
        val zone = skeleton.filter { it in "zvO" }
        if (skeleton.any { it == 'S' } || 'O' in zone) return null
        val shortDate =
            date
                .toList()
                .distinct()
                .joinToString("") { if (it == 'M' && date.count { other -> other == 'M' } > 2) "MMM" else "$it" }
        val datePattern = if (date.isEmpty()) null else lookUp(shortDate) ?: return null
        var timePattern = if (time.isEmpty()) null else lookUp(time.toList().distinct().joinToString("")) ?: return null
        if (zone.isNotEmpty()) timePattern = listOfNotNull(timePattern, zone).joinToString(" ")
        val pattern =
            if (datePattern != null && timePattern != null) {
                joined(datePattern, timePattern, locale)
            } else {
                datePattern ?: timePattern ?: return null
            }
        return adjustingWidths(pattern, skeleton)
    }

    /**
     * The locale's long, medium or full date for a month written in words. The JDK's lookup answers some of these with
     * a numeric month (`pt-PT`, `bg`, `lt`) or without the words around it (`es-ES`).
     */
    private fun fullDate(
        skeleton: String,
        locale: Locale,
    ): String? {
        val style =
            when (skeleton) {
                "yMMMMd" -> FormatStyle.LONG
                "yMMMMEEEEd" -> FormatStyle.FULL
                "yMMMd" -> FormatStyle.MEDIUM
                else -> return null
            }
        return stylePattern(style, null, locale).takeIf { "MMM" in it }
    }

    /** [date] and [time] put together as the locale does it for its styles. */
    private fun joined(
        date: String,
        time: String,
        locale: Locale,
    ): String {
        val both = stylePattern(FormatStyle.MEDIUM, FormatStyle.SHORT, locale)
        val styleDate = stylePattern(FormatStyle.MEDIUM, null, locale)
        val styleTime = stylePattern(null, FormatStyle.SHORT, locale)
        if (styleDate !in both || styleTime !in both) return "$date, $time"
        return both.replace(styleTime, "\u0000").replace(styleDate, date).replace("\u0000", time)
    }
}
