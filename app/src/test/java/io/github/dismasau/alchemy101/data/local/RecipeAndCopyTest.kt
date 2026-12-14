package io.github.dismasau.alchemy101.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.dismasau.alchemy101.data.repo.DiaryRepository
import io.github.dismasau.alchemy101.data.repo.Portion
import io.github.dismasau.alchemy101.data.repo.SavedMealRepository
import io.github.dismasau.alchemy101.domain.MealSlot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Recipes, saved meals and copying, against an in-memory database. */
@RunWith(RobolectricTestRunner::class)
class RecipeAndCopyTest {
    private lateinit var db: AppDatabase
    private lateinit var foods: FoodDao
    private lateinit var recipes: RecipeDao
    private lateinit var diary: DiaryRepository
    private lateinit var meals: SavedMealRepository

    private val monday = LocalDate.of(2026, 12, 14)
    private val tuesday = monday.plusDays(1)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        foods = db.foodDao()
        recipes = db.recipeDao()
        diary = DiaryRepository(db.diaryDao(), foods, recipes)
        meals = SavedMealRepository(db.savedMealDao(), foods, recipes, diary)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun food(name: String, energyKj: Double, protein: Double, carbs: Double = 0.0, fat: Double = 0.0) =
        foods.getById(
            foods.insert(FoodEntity(name = name, energyKj = energyKj, protein = protein, carbs = carbs, fat = fat, createdAt = 0)),
        )!!

    private fun ingredient(food: FoodEntity, grams: Double, serving: ServingEntity? = null, quantity: Double = grams) =
        RecipeIngredientEntity(recipeId = 0, foodId = food.id, servingId = serving?.id, quantity = quantity, grams = grams)

    /** 500 g chicken (700 kJ, 30 g protein per 100 g) and 200 g rice (1500 kJ, 7 g protein). */
    private suspend fun chickenAndRice(servings: Double = 4.0, cookedWeight: Double? = null): Long {
        val chicken = food("Chicken breast", 700.0, 30.0, fat = 5.0)
        val rice = food("Rice", 1500.0, 7.0, carbs = 80.0)
        return recipes.save(
            RecipeEntity(name = "Chicken and rice", servingsYield = servings, cookedWeightGrams = cookedWeight, createdAt = 0),
            listOf(ingredient(chicken, 500.0), ingredient(rice, 200.0)),
        )
    }

    @Test
    fun `recipe totals come from its ingredients and split per serving`() = runTest {
        val summary = recipes.summary(chickenAndRice(servings = 4.0))!!

        assertEquals(2, summary.ingredientCount)
        assertEquals(6500.0, summary.totalEnergyKj, 1e-6) // 3500 + 3000
        assertEquals(164.0, summary.totalProtein, 1e-6) // 150 + 14
        assertEquals(160.0, summary.totalCarbs, 1e-6)
        assertEquals(25.0, summary.totalFat, 1e-6)
        assertEquals(1625.0, summary.perServing().energyKj, 1e-6)
        assertEquals(41.0, summary.perServing().protein, 1e-6)
        assertNull(summary.servingGrams())
    }

    @Test
    fun `saving a recipe again replaces its ingredients and keeps their order`() = runTest {
        val id = chickenAndRice()
        val oil = food("Olive oil", 3700.0, 0.0, fat = 100.0)
        val kept = recipes.ingredients(id).first()

        recipes.save(
            recipes.getById(id)!!.copy(servingsYield = 2.0),
            listOf(ingredient(oil, 10.0), kept.ingredient),
        )

        val after = recipes.ingredients(id)
        assertEquals(listOf("Olive oil", "Chicken breast"), after.map { it.food.name })
        assertEquals(3870.0, recipes.summary(id)!!.totalEnergyKj, 1e-6) // 370 + 3500
        assertEquals(1, recipes.observeSummaries().first().size)
    }

    @Test
    fun `an ingredient keeps the label of the serving it was measured in`() = runTest {
        val egg = food("Egg", 600.0, 13.0)
        val servingId = foods.insertServing(ServingEntity(foodId = egg.id, label = "1 egg", grams = 50.0))
        val serving = foods.servingById(servingId)!!
        val id = recipes.save(
            RecipeEntity(name = "Omelette", servingsYield = 1.0, createdAt = 0),
            listOf(ingredient(egg, grams = 150.0, serving = serving, quantity = 3.0)),
        )

        val detail = recipes.ingredients(id).single()
        assertEquals("1 egg", detail.servingLabel)
        assertEquals(3.0, detail.ingredient.quantity, 1e-6)
        assertEquals(900.0, recipes.summary(id)!!.totalEnergyKj, 1e-6)
    }

    @Test
    fun `a recipe is logged by the serving`() = runTest {
        val id = chickenAndRice(servings = 4.0)

        diary.logRecipe(monday, MealSlot.DINNER, id, byWeight = false, quantity = 1.5)

        val entry = diary.day(monday).single()
        assertEquals("Chicken and rice", entry.nameSnapshot)
        assertEquals(id, entry.recipeId)
        assertNull(entry.foodId)
        assertEquals(Portion.RECIPE_SERVING, entry.servingLabel)
        assertEquals(1.5, entry.quantity, 1e-6)
        assertNull(entry.grams)
        assertEquals(2437.5, entry.energyKj, 1e-6)
        assertEquals(61.5, entry.protein, 1e-6)
    }

    @Test
    fun `a recipe with a cooked weight is logged by grams, and servings get a weight`() = runTest {
        val id = chickenAndRice(servings = 4.0, cookedWeight = 1000.0)

        diary.logRecipe(monday, MealSlot.DINNER, id, byWeight = true, quantity = 300.0)
        diary.logRecipe(monday, MealSlot.DINNER, id, byWeight = false, quantity = 2.0)

        val (weighed, served) = diary.day(monday)
        assertNull(weighed.servingLabel)
        assertEquals(300.0, weighed.grams!!, 1e-6)
        assertEquals(1950.0, weighed.energyKj, 1e-6) // 650 kJ per 100 g
        assertEquals(49.2, weighed.protein, 1e-6)
        assertEquals(500.0, served.grams!!, 1e-6) // 250 g a serving
        assertEquals(3250.0, served.energyKj, 1e-6)
    }

    @Test
    fun `a recipe without a cooked weight cannot be logged by grams`() = runTest {
        val id = chickenAndRice()

        assertNull(diary.logRecipe(monday, MealSlot.DINNER, id, byWeight = true, quantity = 300.0))
        assertTrue(diary.day(monday).isEmpty())
    }

    @Test
    fun `a deleted recipe leaves the list but stays in the diary`() = runTest {
        val id = chickenAndRice()
        diary.logRecipe(monday, MealSlot.DINNER, id, byWeight = false, quantity = 1.0)

        recipes.archive(id)

        assertTrue(recipes.observeSummaries().first().isEmpty())
        assertEquals(1625.0, diary.day(monday).single().energyKj, 1e-6)
    }

    @Test
    fun `copying a meal uses the food as it is now`() = runTest {
        val yoghurt = food("Yoghurt", 400.0, 5.0)
        diary.logFood(monday, MealSlot.BREAKFAST, yoghurt, null, 200.0)
        // The label was wrong and is corrected after Monday's breakfast was logged.
        foods.update(yoghurt.copy(energyKj = 300.0, protein = 9.0))

        val ids = diary.copyMeal(monday, MealSlot.BREAKFAST, tuesday, MealSlot.SNACKS)

        assertEquals(1, ids.size)
        val copy = diary.day(tuesday).single()
        assertEquals(MealSlot.SNACKS, copy.mealSlot)
        assertEquals(600.0, copy.energyKj, 1e-6)
        assertEquals(18.0, copy.protein, 1e-6)
        // Monday's entry is history and does not change.
        assertEquals(800.0, diary.day(monday).single().energyKj, 1e-6)
    }

    @Test
    fun `a copied serving falls back to its weight once the serving is deleted`() = runTest {
        val bread = food("Bread", 1000.0, 9.0)
        val servingId = foods.insertServing(ServingEntity(foodId = bread.id, label = "1 slice", grams = 40.0))
        diary.logFood(monday, MealSlot.LUNCH, bread, foods.servingById(servingId), 2.0)
        foods.deleteServing(servingId)

        diary.copyMeal(monday, MealSlot.LUNCH, tuesday, MealSlot.LUNCH)

        val copy = diary.day(tuesday).single()
        assertNull(copy.servingLabel)
        assertEquals(80.0, copy.grams!!, 1e-6)
        assertEquals(80.0, copy.quantity, 1e-6)
        assertEquals(800.0, copy.energyKj, 1e-6)
    }

    @Test
    fun `copying a day keeps each entry in its meal, and copies can be undone`() = runTest {
        val oats = food("Oats", 1600.0, 13.0)
        val id = chickenAndRice()
        diary.logFood(monday, MealSlot.BREAKFAST, oats, null, 50.0)
        diary.logRecipe(monday, MealSlot.DINNER, id, byWeight = false, quantity = 1.0)
        diary.logFood(tuesday, MealSlot.SNACKS, oats, null, 10.0)

        val ids = diary.copyDay(monday, tuesday)

        val day = diary.day(tuesday)
        assertEquals(3, day.size)
        assertEquals(800.0, day.single { it.mealSlot == MealSlot.BREAKFAST }.energyKj, 1e-6)
        assertEquals(1625.0, day.single { it.mealSlot == MealSlot.DINNER }.energyKj, 1e-6)

        diary.deleteAll(ids)
        assertEquals(listOf(MealSlot.SNACKS), diary.day(tuesday).map { it.mealSlot })
    }

    @Test
    fun `copying from an empty meal adds nothing`() = runTest {
        assertTrue(diary.copyMeal(monday, MealSlot.LUNCH, tuesday, MealSlot.LUNCH).isEmpty())
        assertTrue(diary.copyDay(monday, tuesday).isEmpty())
    }

    @Test
    fun `recent meals are listed newest first without the meal being filled`() = runTest {
        val oats = food("Oats", 1600.0, 13.0)
        val milk = food("Milk", 270.0, 3.5)
        diary.logFood(monday, MealSlot.BREAKFAST, oats, null, 50.0)
        diary.logFood(monday, MealSlot.BREAKFAST, milk, null, 200.0)
        diary.logFood(monday, MealSlot.DINNER, oats, null, 100.0)
        diary.logFood(tuesday, MealSlot.BREAKFAST, oats, null, 30.0)

        val recent = diary.recentMeals(tuesday, MealSlot.BREAKFAST)

        assertEquals(listOf(MealSlot.DINNER, MealSlot.BREAKFAST), recent.map { it.mealSlot })
        assertTrue(recent.all { it.date == monday })
        val breakfast = recent.last()
        assertEquals(2, breakfast.items)
        assertEquals(1340.0, breakfast.energyKj, 1e-6)
        assertTrue(breakfast.names.contains("Oats") && breakfast.names.contains("Milk"))
    }

    @Test
    fun `a meal saved from the diary is logged again in one go`() = runTest {
        val bread = food("Bread", 1000.0, 9.0)
        val servingId = foods.insertServing(ServingEntity(foodId = bread.id, label = "1 slice", grams = 40.0))
        val recipeId = chickenAndRice(servings = 4.0)
        diary.logFood(monday, MealSlot.LUNCH, bread, foods.servingById(servingId), 2.0)
        diary.logRecipe(monday, MealSlot.LUNCH, recipeId, byWeight = false, quantity = 1.0)

        val mealId = meals.saveFromEntries("Usual lunch", diary.day(monday))
        assertNotNull(mealId)

        val summary = meals.observeMeals().first().single()
        assertEquals("Usual lunch", summary.meal.name)
        assertEquals(2, summary.itemCount)
        assertEquals(2425.0, summary.total.energyKj, 1e-6) // 800 + 1625

        val ids = meals.log(mealId!!, tuesday, MealSlot.DINNER)

        assertEquals(2, ids.size)
        val logged = diary.day(tuesday)
        assertTrue(logged.all { it.mealSlot == MealSlot.DINNER })
        assertEquals("1 slice", logged[0].servingLabel)
        assertEquals(80.0, logged[0].grams!!, 1e-6)
        assertEquals(Portion.RECIPE_SERVING, logged[1].servingLabel)
        assertEquals(2425.0, logged.sumOf { it.energyKj }, 1e-6)
    }

    @Test
    fun `a saved meal follows later changes to its recipe`() = runTest {
        val recipeId = chickenAndRice(servings = 4.0)
        diary.logRecipe(monday, MealSlot.DINNER, recipeId, byWeight = false, quantity = 2.0)
        val mealId = meals.saveFromEntries("Dinner", diary.day(monday))!!

        // The recipe now makes 5 servings instead of 4.
        recipes.update(recipes.getById(recipeId)!!.copy(servingsYield = 5.0))

        assertEquals(2600.0, meals.lines(mealId).single().portion!!.nutrients.energyKj, 1e-6)
    }

    @Test
    fun `a saved meal keeps a recipe weighed in grams as grams`() = runTest {
        val recipeId = chickenAndRice(servings = 4.0, cookedWeight = 1000.0)
        diary.logRecipe(monday, MealSlot.DINNER, recipeId, byWeight = true, quantity = 300.0)
        val mealId = meals.saveFromEntries("Dinner", diary.day(monday))!!

        val portion = meals.lines(mealId).single().portion!!

        assertNull(portion.servingLabel)
        assertEquals(300.0, portion.grams!!, 1e-6)
        assertEquals(1950.0, portion.nutrients.energyKj, 1e-6)
    }

    @Test
    fun `nothing is saved from an empty meal, and deleting a meal removes its items`() = runTest {
        assertNull(meals.saveFromEntries("Empty", emptyList()))

        val oats = food("Oats", 1600.0, 13.0)
        diary.logFood(monday, MealSlot.BREAKFAST, oats, null, 50.0)
        val mealId = meals.saveFromEntries("Oats", diary.day(monday))!!
        meals.delete(mealId)

        assertTrue(meals.observeMeals().first().isEmpty())
        assertTrue(db.savedMealDao().items(mealId).isEmpty())
    }
}
