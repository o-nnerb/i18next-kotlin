// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.formatters

import platform.Foundation.NSFormattingUnitStyleLong
import platform.Foundation.NSFormattingUnitStyleMedium
import platform.Foundation.NSFormattingUnitStyleShort
import platform.Foundation.NSMeasurement
import platform.Foundation.NSMeasurementFormatter
import platform.Foundation.NSMeasurementFormatterUnitOptionsProvidedUnit
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSUnit
import platform.Foundation.NSUnitAngle
import platform.Foundation.NSUnitArea
import platform.Foundation.NSUnitDuration
import platform.Foundation.NSUnitInformationStorage
import platform.Foundation.NSUnitLength
import platform.Foundation.NSUnitMass
import platform.Foundation.NSUnitSpeed
import platform.Foundation.NSUnitTemperature
import platform.Foundation.NSUnitVolume

/** [value] with its unit, its number written by [numbers]. */
internal fun measured(
    value: Double,
    numbers: NSNumberFormatter,
    request: NumberRequest,
): String {
    val name = request.unit.orEmpty()
    val unit = unit(name) ?: fail("Foundation has no unit for $name")
    val formatter = NSMeasurementFormatter()
    formatter.locale = numbers.locale
    formatter.numberFormatter = numbers
    formatter.unitOptions = NSMeasurementFormatterUnitOptionsProvidedUnit
    // `Intl`'s short is Foundation's medium ("3 km"), and its narrow Foundation's short ("3km").
    formatter.unitStyle =
        when (request.unitDisplay) {
            "long" -> NSFormattingUnitStyleLong
            "narrow" -> NSFormattingUnitStyleShort
            else -> NSFormattingUnitStyleMedium
        }
    val text = formatter.stringFromMeasurement(NSMeasurement(doubleValue = value, unit = unit))
    // A number too large for its unit comes out empty.
    return text.ifEmpty { fail("can't measure $value") }
}

/** The units of `Intl.NumberFormat` that Foundation has too. */
private fun unit(name: String): NSUnit? =
    when (name) {
        "acre" -> NSUnitArea.acres()
        "bit" -> NSUnitInformationStorage.bits()
        "byte" -> NSUnitInformationStorage.bytes()
        "celsius" -> NSUnitTemperature.celsius()
        "centimeter" -> NSUnitLength.centimeters()
        "degree" -> NSUnitAngle.degrees()
        "fahrenheit" -> NSUnitTemperature.fahrenheit()
        "fluid-ounce" -> NSUnitVolume.fluidOunces()
        "foot" -> NSUnitLength.feet()
        "gallon" -> NSUnitVolume.gallons()
        "gigabit" -> NSUnitInformationStorage.gigabits()
        "gigabyte" -> NSUnitInformationStorage.gigabytes()
        "gram" -> NSUnitMass.grams()
        "hectare" -> NSUnitArea.hectares()
        "hour" -> NSUnitDuration.hours()
        "inch" -> NSUnitLength.inches()
        "kilobit" -> NSUnitInformationStorage.kilobits()
        "kilobyte" -> NSUnitInformationStorage.kilobytes()
        "kilogram" -> NSUnitMass.kilograms()
        "kilometer" -> NSUnitLength.kilometers()
        "kilometer-per-hour" -> NSUnitSpeed.kilometersPerHour()
        "liter" -> NSUnitVolume.liters()
        "megabit" -> NSUnitInformationStorage.megabits()
        "megabyte" -> NSUnitInformationStorage.megabytes()
        "meter" -> NSUnitLength.meters()
        "microsecond" -> NSUnitDuration.microseconds()
        "mile" -> NSUnitLength.miles()
        "mile-per-hour" -> NSUnitSpeed.milesPerHour()
        "mile-scandinavian" -> NSUnitLength.scandinavianMiles()
        "milliliter" -> NSUnitVolume.milliliters()
        "millimeter" -> NSUnitLength.millimeters()
        "millisecond" -> NSUnitDuration.milliseconds()
        "minute" -> NSUnitDuration.minutes()
        "nanosecond" -> NSUnitDuration.nanoseconds()
        "ounce" -> NSUnitMass.ounces()
        "petabyte" -> NSUnitInformationStorage.petabytes()
        "pound" -> NSUnitMass.poundsMass()
        "second" -> NSUnitDuration.seconds()
        "stone" -> NSUnitMass.stones()
        "terabit" -> NSUnitInformationStorage.terabits()
        "terabyte" -> NSUnitInformationStorage.terabytes()
        "yard" -> NSUnitLength.yards()
        else -> null
    }
