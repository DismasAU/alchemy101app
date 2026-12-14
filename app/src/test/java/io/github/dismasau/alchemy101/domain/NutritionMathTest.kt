package io.github.dismasau.alchemy101.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalTime

class NutritionMathTest {
    private val eps = 1e-9

    private fun assertNutrients(expected: Nutrients, actual: Nutrients) {
        assertEquals(expected.energyKj, actual.energyKj, eps)
        assertEquals(expected.protein, actual.protein, eps)
        assertEquals(expected.carbs, actual.carbs, eps)
        assertEquals(expected.fat, actual.fat, eps)
    }

    @Test
    fun `kJ and kcal convert both ways`() {
        assertEquals(2079.349904, NutritionMath.kjToKcal(8700.0), 1e-6)
        assertEquals(8368.0, NutritionMath.kcalToKj(2000.0), eps)
        assertEquals(1234.5, NutritionMath.kcalToKj(NutritionMath.kjToKcal(1234.5)), eps)
    }

    @Test
    fun `energy unit converts from and to kJ`() {
        assertEquals(418.4, EnergyUnit.KJ.fromKj(418.4), eps)
        assertEquals(100.0, EnergyUnit.KCAL.fromKj(418.4), eps)
        assertEquals(418.4, EnergyUnit.KCAL.toKj(100.0), eps)
    }

    @Test
    fun `serving quantity converts to grams`() {
        assertEquals(75.0, NutritionMath.servingGrams(gramsPerServing = 30.0, quantity = 2.5), eps)
        // Weighed entries use a 1 g "serving".
        assertEquals(180.0, NutritionMath.servingGrams(gramsPerServing = 1.0, quantity = 180.0), eps)
    }

    @Test
    fun `nutrients scale from per 100 g to the weight eaten`() {
        val per100 = Nutrients(energyKj = 1500.0, protein = 10.0, carbs = 50.0, fat = 5.0)
        assertNutrients(Nutrients(3750.0, 25.0, 125.0, 12.5), NutritionMath.forGrams(per100, 250.0))
        assertNutrients(Nutrients.ZERO, NutritionMath.forGrams(per100, 0.0))
    }

    @Test
    fun `recipe totals and per serving values`() {
        val chicken = Nutrients(energyKj = 440.0, protein = 22.0, carbs = 0.0, fat = 1.5)
        val rice = Nutrients(energyKj = 1500.0, protein = 7.0, carbs = 79.0, fat = 0.5)
        val oil = Nutrients(energyKj = 3700.0, protein = 0.0, carbs = 0.0, fat = 100.0)

        val total = NutritionMath.recipeTotal(listOf(chicken to 500.0, rice to 200.0, oil to 10.0))
        assertNutrients(Nutrients(5570.0, 124.0, 158.0, 18.5), total)

        assertNutrients(Nutrients(1392.5, 31.0, 39.5, 4.625), NutritionMath.recipePerServing(total, 4.0))
    }

    @Test
    fun `recipe per 100 g uses the cooked weight`() {
        val total = Nutrients(energyKj = 5570.0, protein = 124.0, carbs = 158.0, fat = 18.5)
        assertNutrients(Nutrients(557.0, 12.4, 15.8, 1.85), NutritionMath.recipePer100g(total, 1000.0))
    }

    @Test
    fun `recipe maths rejects a zero yield or weight`() {
        assertThrows(IllegalArgumentException::class.java) { NutritionMath.recipePerServing(Nutrients.ZERO, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { NutritionMath.recipePer100g(Nutrients.ZERO, 0.0) }
    }

    @Test
    fun `daily total sums every entry`() {
        val entries = listOf(
            Nutrients(1000.0, 20.0, 30.0, 5.0),
            Nutrients(2500.5, 35.5, 60.0, 20.0),
            Nutrients(300.0, 1.0, 15.0, 0.5),
        )
        assertNutrients(Nutrients(3800.5, 56.5, 105.0, 25.5), NutritionMath.dailyTotal(entries))
        assertNutrients(Nutrients.ZERO, NutritionMath.dailyTotal(emptyList()))
    }

    @Test
    fun `remaining goes negative when over target`() {
        assertEquals(40.0, NutritionMath.remaining(target = 160.0, eaten = 120.0), eps)
        assertEquals(-25.0, NutritionMath.remaining(target = 160.0, eaten = 185.0), eps)
    }

    @Test
    fun `progress is clamped between 0 and 1`() {
        assertEquals(0.5f, NutritionMath.progress(eaten = 80.0, target = 160.0), 1e-6f)
        assertEquals(1f, NutritionMath.progress(eaten = 200.0, target = 160.0), 1e-6f)
        assertEquals(0f, NutritionMath.progress(eaten = 50.0, target = 0.0), 1e-6f)
    }

    @Test
    fun `rescale changes a snapshot in proportion to its quantity`() {
        val snapshot = Nutrients(800.0, 12.0, 20.0, 6.0)
        assertNutrients(Nutrients(1200.0, 18.0, 30.0, 9.0), NutritionMath.rescale(snapshot, 2.0, 3.0))
    }

    @Test
    fun `quick add guesses the meal from the time of day`() {
        assertEquals(MealSlot.BREAKFAST, MealSlot.forTime(LocalTime.of(7, 30)))
        assertEquals(MealSlot.LUNCH, MealSlot.forTime(LocalTime.of(12, 45)))
        assertEquals(MealSlot.SNACKS, MealSlot.forTime(LocalTime.of(15, 30)))
        assertEquals(MealSlot.DINNER, MealSlot.forTime(LocalTime.of(18, 30)))
        assertEquals(MealSlot.SNACKS, MealSlot.forTime(LocalTime.of(22, 0)))
    }
}
