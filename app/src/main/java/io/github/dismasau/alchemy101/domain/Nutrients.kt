package io.github.dismasau.alchemy101.domain

/** Energy in kJ and macros in grams. Used both for per-100 g values and for absolute amounts. */
data class Nutrients(
    val energyKj: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
) {
    operator fun plus(other: Nutrients) = Nutrients(
        energyKj + other.energyKj,
        protein + other.protein,
        carbs + other.carbs,
        fat + other.fat,
    )

    operator fun minus(other: Nutrients) = Nutrients(
        energyKj - other.energyKj,
        protein - other.protein,
        carbs - other.carbs,
        fat - other.fat,
    )

    operator fun times(factor: Double) = Nutrients(
        energyKj * factor,
        protein * factor,
        carbs * factor,
        fat * factor,
    )

    operator fun div(divisor: Double) = times(1.0 / divisor)

    companion object {
        val ZERO = Nutrients(0.0, 0.0, 0.0, 0.0)
    }
}

fun Iterable<Nutrients>.sum(): Nutrients = fold(Nutrients.ZERO, Nutrients::plus)
