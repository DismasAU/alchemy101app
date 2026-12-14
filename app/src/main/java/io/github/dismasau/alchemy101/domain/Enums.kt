package io.github.dismasau.alchemy101.domain

import java.time.LocalTime

enum class MealSlot(val label: String) {
    BREAKFAST("Breakfast"),
    LUNCH("Lunch"),
    DINNER("Dinner"),
    SNACKS("Snacks");

    companion object {
        /** Best guess for the meal being logged at [time], used by the quick-add button. */
        fun forTime(time: LocalTime): MealSlot = when {
            time.hour < 5 -> SNACKS
            time.hour < 11 -> BREAKFAST
            time.hour < 15 -> LUNCH
            time.hour in 17..20 -> DINNER
            else -> SNACKS
        }
    }
}

enum class FoodSource { OFF, AFCD, USDA, CUSTOM }

/** Display unit for energy. Storage is always kJ. */
enum class EnergyUnit(val label: String) {
    KJ("kJ"),
    KCAL("Cal");

    fun fromKj(kj: Double): Double = if (this == KJ) kj else NutritionMath.kjToKcal(kj)

    fun toKj(value: Double): Double = if (this == KJ) value else NutritionMath.kcalToKj(value)
}
