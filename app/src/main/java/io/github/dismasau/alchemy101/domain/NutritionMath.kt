package io.github.dismasau.alchemy101.domain

/**
 * All nutrition arithmetic lives here as pure functions so it can be unit tested
 * without Android. Foods store nutrients per 100 g (or 100 ml for liquids).
 */
object NutritionMath {
    const val KJ_PER_KCAL = 4.184

    fun kjToKcal(kj: Double): Double = kj / KJ_PER_KCAL

    fun kcalToKj(kcal: Double): Double = kcal * KJ_PER_KCAL

    /** Grams (or ml) for [quantity] of a serving weighing [gramsPerServing]. */
    fun servingGrams(gramsPerServing: Double, quantity: Double): Double = gramsPerServing * quantity

    /** Absolute nutrients in [grams] of a food with the given per-100 g values. */
    fun forGrams(per100: Nutrients, grams: Double): Nutrients = per100 * (grams / 100.0)

    /** Whole-recipe totals from each ingredient's per-100 g values and its weight in grams. */
    fun recipeTotal(ingredients: List<Pair<Nutrients, Double>>): Nutrients =
        ingredients.map { (per100, grams) -> forGrams(per100, grams) }.sum()

    fun recipePerServing(total: Nutrients, servingsYield: Double): Nutrients {
        require(servingsYield > 0) { "servingsYield must be positive" }
        return total / servingsYield
    }

    /** Per-100 g values for a recipe whose finished dish weighs [cookedWeightGrams]. */
    fun recipePer100g(total: Nutrients, cookedWeightGrams: Double): Nutrients {
        require(cookedWeightGrams > 0) { "cookedWeightGrams must be positive" }
        return total * (100.0 / cookedWeightGrams)
    }

    fun dailyTotal(entries: Iterable<Nutrients>): Nutrients = entries.sum()

    /** Target minus eaten. Negative values mean the target has been exceeded. */
    fun remaining(target: Double, eaten: Double): Double = target - eaten

    /** Fraction of the target eaten, clamped to 0..1 for progress bars. */
    fun progress(eaten: Double, target: Double): Float =
        if (target <= 0) 0f else (eaten / target).coerceIn(0.0, 1.0).toFloat()

    /** Rescales a logged snapshot when its quantity is edited, without re-reading the food. */
    fun rescale(snapshot: Nutrients, oldQuantity: Double, newQuantity: Double): Nutrients {
        require(oldQuantity > 0) { "oldQuantity must be positive" }
        return snapshot * (newQuantity / oldQuantity)
    }
}
