package io.github.dismasau.alchemy101.ui.common

import io.github.dismasau.alchemy101.domain.EnergyUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/** "1,234" */
fun Double.whole(): String = String.format(Locale.getDefault(), "%,d", roundToLong())

/** One decimal place at most, without a trailing ".0": 2, 2.5, 120. */
fun Double.trimmed(): String {
    val rounded = (this * 10).roundToLong() / 10.0
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

fun energyText(kj: Double, unit: EnergyUnit): String = "${unit.fromKj(kj).whole()} ${unit.label}"

/** Parses user input, accepting a comma as the decimal separator. Null if not a number >= 0. */
fun parseAmount(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

fun weightUnit(isLiquid: Boolean): String = if (isLiquid) "ml" else "g"

/** "150 g" for a weighed entry, "2 × 1 slice (60 g)" for servings. */
fun amountText(servingLabel: String?, quantity: Double, grams: Double?, isLiquid: Boolean): String {
    val unit = weightUnit(isLiquid)
    return if (servingLabel == null) {
        "${(grams ?: quantity).trimmed()} $unit"
    } else {
        val weight = grams?.let { " (${it.trimmed()} $unit)" }.orEmpty()
        "${quantity.trimmed()} × $servingLabel$weight"
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

fun dayTitle(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    today.plusDays(1) -> "Tomorrow"
    else -> date.format(dayFormat)
}

private val weekdayFormat = DateTimeFormatter.ofPattern("EEEE")
private val dateFormat = DateTimeFormatter.ofPattern("EEE d MMMM")
private val dateWithYearFormat = DateTimeFormatter.ofPattern("d MMMM yyyy")

/** The diary's two-line heading: "Today" over "Mon 14 December", or "Saturday" over "12 December 2026". */
fun dayHeading(date: LocalDate, today: LocalDate): Pair<String, String> {
    val relative = dayTitle(date, today)
    return if (relative == date.format(dayFormat)) {
        date.format(weekdayFormat) to date.format(dateWithYearFormat)
    } else {
        relative to date.format(dateFormat)
    }
}
