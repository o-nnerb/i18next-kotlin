// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

private typealias Options = Map<String, JsonElement>

private fun options(vararg entries: Pair<String, Any>): Options =
    entries.associate { (name, value) ->
        name to
            when (value) {
                is Number -> JsonPrimitive(value)
                is Boolean -> JsonPrimitive(value)
                else -> JsonPrimitive(value.toString())
            }
    }

internal class NumberSkeleton(
    val options: Options,
    val scale: Double,
)

/** The `Intl` options behind `{x, number, …}`, `{x, date, …}` and `{x, time, …}`. */
internal object Styles {
    val number: Map<String, Options> =
        mapOf(
            "integer" to options("maximumFractionDigits" to 0),
            "currency" to options("style" to "currency"),
            "percent" to options("style" to "percent"),
        )

    val date: Map<String, Options> =
        mapOf(
            "short" to options("month" to "numeric", "day" to "numeric", "year" to "2-digit"),
            "medium" to options("month" to "short", "day" to "numeric", "year" to "numeric"),
            "long" to options("month" to "long", "day" to "numeric", "year" to "numeric"),
            "full" to options("weekday" to "long", "month" to "long", "day" to "numeric", "year" to "numeric"),
        )

    val time: Map<String, Options> =
        mapOf(
            "short" to options("hour" to "numeric", "minute" to "numeric"),
            "medium" to options("hour" to "numeric", "minute" to "numeric", "second" to "numeric"),
            "long" to
                options("hour" to "numeric", "minute" to "numeric", "second" to "numeric", "timeZoneName" to "short"),
            "full" to
                options("hour" to "numeric", "minute" to "numeric", "second" to "numeric", "timeZoneName" to "short"),
        )

    /**
     * A number skeleton (`::currency/EUR .00`) as `Intl` options. A token with no equivalent among them is an error, and
     * one that `intl-messageformat` doesn't know is ignored, as it does.
     */
    fun numberSkeleton(skeleton: String): NumberSkeleton {
        val result = LinkedHashMap<String, JsonElement>()
        var scale = 1.0

        fun set(vararg entries: Pair<String, Any>) {
            result.putAll(options(*entries))
        }

        for (token in skeleton.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val stem = token.substringBefore('/')
            val argument = if ('/' in token) token.substringAfter('/') else null

            fun unsupported(): Nothing = throw IcuMessageError("unsupported number skeleton token $token")

            when (stem) {
                "currency" -> {
                    if (argument.isNullOrEmpty()) unsupported()
                    set("style" to "currency", "currency" to argument)
                }

                "scale" -> {
                    argument?.toDoubleOrNull()?.let { scale = it }
                }

                "integer-width" -> {
                    val valid =
                        argument != null && argument.length > 1 && argument[0] in "*+" &&
                            argument.drop(1).all { it == '0' }
                    if (!valid) unsupported()
                    set("minimumIntegerDigits" to argument.length - 1)
                }

                "percent", "%" -> {
                    set("style" to "percent")
                }

                "group-off", ",_" -> {
                    set("useGrouping" to false)
                }

                "compact-short", "K" -> {
                    set("notation" to "compact")
                }

                "compact-long", "KK" -> {
                    set("notation" to "compact", "compactDisplay" to "long")
                }

                "scientific", "engineering" -> {
                    set("notation" to stem)
                    argument?.let(::sign)?.let(result::putAll)
                }

                "notation-simple" -> {
                    set("notation" to "standard")
                }

                "%x100" -> {
                    set("style" to "percent")
                    scale = 100.0
                }

                "measure-unit", "unit" -> {
                    if (argument == null || '-' !in argument) unsupported()
                    // `length-meter` is `meter` to `Intl`.
                    set("style" to "unit", "unit" to argument.substringAfter('-'))
                }

                // As `intl-messageformat` reads them: `short` shows the code of a currency, and `iso-code` its symbol.
                "unit-width-narrow" -> {
                    set("currencyDisplay" to "narrowSymbol", "unitDisplay" to "narrow")
                }

                "unit-width-short" -> {
                    set("currencyDisplay" to "code", "unitDisplay" to "short")
                }

                "unit-width-full-name" -> {
                    set("currencyDisplay" to "name", "unitDisplay" to "long")
                }

                "unit-width-iso-code" -> {
                    set("currencyDisplay" to "symbol")
                }

                "rounding-mode-floor" -> {
                    set("roundingMode" to "floor")
                }

                "rounding-mode-ceiling" -> {
                    set("roundingMode" to "ceil")
                }

                "rounding-mode-down" -> {
                    set("roundingMode" to "trunc")
                }

                "rounding-mode-up" -> {
                    set("roundingMode" to "expand")
                }

                "rounding-mode-half-even" -> {
                    set("roundingMode" to "halfEven")
                }

                "rounding-mode-half-down" -> {
                    set("roundingMode" to "halfTrunc")
                }

                "rounding-mode-half-up" -> {
                    set("roundingMode" to "halfExpand")
                }

                "precision-integer" -> {
                    set("maximumFractionDigits" to 0)
                }

                else -> {
                    val other = sign(stem)
                    if (other != null) {
                        result.putAll(other)
                    } else if (stem.startsWith('E')) {
                        result.putAll(concise(stem) ?: unsupported())
                    } else if (stem.startsWith('.') && stem.length > 1) {
                        // `.00##`: at least two decimals, at most four. `.00*`: at least two.
                        var digits = stem.drop(1)
                        val open = digits.endsWith('*')
                        if (open) digits = digits.dropLast(1)
                        val zeros = digits.takeWhile { it == '0' }.length
                        if (digits.drop(zeros).any { it != '#' } || (open && zeros != digits.length)) continue
                        if (argument != null) unsupported()
                        set("minimumFractionDigits" to zeros)
                        if (!open) set("maximumFractionDigits" to digits.length)
                    } else if (stem.startsWith('@')) {
                        // `@@#`: two or three significant digits. `@@+`: at least two.
                        val minimum = stem.takeWhile { it == '@' }.length
                        val rest = stem.drop(minimum)
                        if (rest != "+" && rest.any { it != '#' }) continue
                        if (argument != null) unsupported()
                        set("minimumSignificantDigits" to minimum)
                        if (rest != "+") set("maximumSignificantDigits" to minimum + rest.length)
                    } else if (stem.all { it == '0' }) {
                        set("minimumIntegerDigits" to stem.length)
                    }
                }
            }
        }
        return NumberSkeleton(result, scale)
    }

    private fun sign(stem: String): Options? =
        when (stem) {
            "sign-auto" -> {
                options("signDisplay" to "auto")
            }

            "sign-always", "+!" -> {
                options("signDisplay" to "always")
            }

            "sign-never", "+_" -> {
                options("signDisplay" to "never")
            }

            "sign-except-zero", "+?" -> {
                options("signDisplay" to "exceptZero")
            }

            "sign-accounting", "()" -> {
                options("currencySign" to "accounting")
            }

            "sign-accounting-always", "()!" -> {
                options("signDisplay" to "always", "currencySign" to "accounting")
            }

            "sign-accounting-except-zero", "()?" -> {
                options("signDisplay" to "exceptZero", "currencySign" to "accounting")
            }

            else -> {
                null
            }
        }

    // `E0`, `EE+!00`: scientific or engineering notation written short. Null for a malformed one.
    private fun concise(stem: String): Options? {
        var rest = stem.drop(1)
        val result = LinkedHashMap(options("notation" to "scientific"))
        if (rest.startsWith('E')) {
            result.putAll(options("notation" to "engineering"))
            rest = rest.drop(1)
        }
        for ((mark, display) in listOf("+!" to "always", "+?" to "exceptZero")) {
            if (rest.startsWith(mark)) {
                result.putAll(options("signDisplay" to display))
                rest = rest.drop(2)
            }
        }
        if (rest.isEmpty() || rest.any { it != '0' }) return null
        result.putAll(options("minimumIntegerDigits" to rest.length))
        return result
    }

    /** A date skeleton (`yMMMd`, `Hm`) as `Intl.DateTimeFormat` options. */
    fun dateSkeleton(skeleton: String): Options {
        val result = LinkedHashMap<String, JsonElement>()

        fun set(
            name: String,
            value: String,
        ) {
            result[name] = JsonPrimitive(value)
        }

        var index = 0
        while (index < skeleton.length) {
            val symbol = skeleton[index]
            // As `i18next-icu`, only the letters of fields count: separators and quoted words are left out.
            if (symbol == '\'') {
                val end = skeleton.indexOf('\'', index + 1)
                index = if (end < 0) skeleton.length else end + 1
                continue
            }
            if (symbol !in 'a'..'z' && symbol !in 'A'..'Z') {
                index++
                continue
            }
            var length = 0
            while (index < skeleton.length && skeleton[index] == symbol) {
                length++
                index++
            }
            val numeric = if (length == 2) "2-digit" else "numeric"
            val name =
                when (length) {
                    4 -> "long"
                    5 -> "narrow"
                    else -> "short"
                }
            when (symbol) {
                'G' -> {
                    set("era", name)
                }

                'y' -> {
                    set("year", numeric)
                }

                'M', 'L' -> {
                    set("month", if (length < 3) numeric else name)
                }

                'E' -> {
                    set("weekday", name)
                }

                'c', 'e' -> {
                    if (length < 4) throw IcuMessageError("unsupported date skeleton field $symbol")
                    set("weekday", name)
                }

                'd' -> {
                    set("day", numeric)
                }

                'h', 'H', 'K', 'k' -> {
                    set("hourCycle", mapOf('h' to "h12", 'H' to "h23", 'K' to "h11", 'k' to "h24").getValue(symbol))
                    set("hour", numeric)
                }

                'j' -> {
                    set("hour", numeric)
                }

                'J' -> {
                    set("hourCycle", "h23")
                    set("hour", numeric)
                }

                'm' -> {
                    set("minute", numeric)
                }

                's' -> {
                    set("second", numeric)
                }

                'z' -> {
                    set("timeZoneName", if (length < 4) "short" else "long")
                }

                'a', 'b', 'B' -> {
                    result["hour12"] = JsonPrimitive(true)
                }

                else -> {
                    throw IcuMessageError("unsupported date skeleton field $symbol")
                }
            }
        }
        return result
    }
}
