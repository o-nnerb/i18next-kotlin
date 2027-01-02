// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import io.github.onnerb.i18next.Format
import io.github.onnerb.i18next.I18next

/**
 * The formatters i18next ships: `number`, `currency`, `datetime`, `relativetime` and `list`. Numbers and dates are
 * written by each platform: `java.text` and `java.time` on the JVM and Android, Foundation on iOS and macOS. Relative
 * times and lists come from Unicode CLDR tables in the library, so they read the same everywhere.
 *
 * Use them in a template as `{{value, number(minimumFractionDigits: 2)}}`, `{{price, currency(EUR)}}`,
 * `{{when, datetime(dateStyle: long)}}`, `{{days, relativetime(day)}}` or `{{names, list}}`. Options come from the
 * template, from the variables of the call and from a per-variable `formatParams` entry, the last winning.
 *
 * A formatter that can't do what it is asked, because the value or an option is invalid or the platform has no way
 * to do it, leaves the value as it was. Numbers and dates come from each system's locale data, so they can differ a
 * little between platforms and versions (spaces, symbols, punctuation); so can the number inside a relative time.
 * The JVM and Android write every date in the Gregorian calendar, which Foundation doesn't for locales such as
 * `th-TH`, and on JDK 19 and newer some sets of fields (`dayPeriod`, `fractionalSecondDigits`) have no pattern.
 *
 * | | JVM and Android | iOS and macOS |
 * | --- | --- | --- |
 * | `number`, `currency` | yes | yes |
 * | `notation: scientific` and `engineering` | plain numbers | plain numbers |
 * | `notation: compact`, `currencyDisplay: narrowSymbol` | no | no |
 * | `style: unit`, `currencyDisplay: name`, `currencySign: accounting` | no | yes |
 * | `datetime` with `dateStyle` and `timeStyle` | yes | yes |
 * | `datetime` with fields (`month: long`, `hour: numeric`, …) | Android, or JDK 19 and newer | yes |
 * | `relativetime`, `list` | yes | yes |
 *
 * ```kotlin
 * val i18n = I18next { formats = BuiltInFormats.all }
 * ```
 */
public object BuiltInFormats {
    /** Every formatter, by the name templates call it by. */
    public val all: Map<String, Format> =
        mapOf(
            "number" to Format { value, context -> formatNumber(value, context, currency = false) },
            "currency" to Format { value, context -> formatNumber(value, context, currency = true) },
            "datetime" to Format(::formatDateTime),
            "relativetime" to Format(::formatRelativeTime),
            "list" to Format(::formatList),
        )
}

/** Registers [BuiltInFormats] on an existing instance. */
public fun I18next.addBuiltInFormats() {
    BuiltInFormats.all.forEach { (name, format) -> addFormat(name, format) }
}
