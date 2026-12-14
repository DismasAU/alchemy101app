package io.github.dismasau.alchemy101.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.dismasau.alchemy101.data.repo.DiaryRepository
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.MealSlot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Room DAO tests, run on the JVM with Robolectric against an in-memory database. */
@RunWith(RobolectricTestRunner::class)
class DaoTest {
    private lateinit var db: AppDatabase
    private lateinit var foods: FoodDao
    private lateinit var diary: DiaryDao
    private lateinit var goals: GoalDao

    private val day = LocalDate.of(2026, 12, 14)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        foods = db.foodDao()
        diary = db.diaryDao()
        goals = db.goalDao()
    }

    @After
    fun tearDown() = db.close()

    private fun food(
        name: String,
        source: FoodSource = FoodSource.CUSTOM,
        verified: Boolean = false,
        barcode: String? = null,
        lastUsedAt: Long? = null,
    ) = FoodEntity(
        name = name,
        barcode = barcode,
        source = source,
        verified = verified,
        energyKj = 1000.0,
        protein = 10.0,
        carbs = 20.0,
        fat = 5.0,
        createdAt = 0,
        lastUsedAt = lastUsedAt,
    )

    private fun entry(date: LocalDate, slot: MealSlot, energyKj: Double, protein: Double, foodId: Long? = null) =
        DiaryEntryEntity(
            date = date,
            mealSlot = slot,
            foodId = foodId,
            quantity = 100.0,
            grams = 100.0,
            nameSnapshot = "Test",
            energyKj = energyKj,
            protein = protein,
            carbs = 1.0,
            fat = 2.0,
            loggedAt = 0,
        )

    @Test
    fun `food is stored with its servings`() = runTest {
        val id = foods.insertWithServings(
            food("Bread"),
            listOf(
                ServingEntity(foodId = 0, label = "1 slice", grams = 38.0),
                ServingEntity(foodId = 0, label = "2 slices", grams = 76.0),
            ),
        )
        assertEquals("Bread", foods.getById(id)?.name)
        assertEquals(listOf("1 slice", "2 slices"), foods.servingsFor(id).map { it.label })
        assertEquals(listOf(38.0, 76.0), foods.servingsFor(id).map { it.grams })
    }

    @Test
    fun `search puts my own and verified foods first and hides archived ones`() = runTest {
        foods.insert(food("Milk cached", source = FoodSource.OFF, lastUsedAt = 900))
        foods.insert(food("Milk verified", source = FoodSource.OFF, verified = true, lastUsedAt = 100))
        foods.insert(food("Milk mine", lastUsedAt = 500))
        val archived = foods.insert(food("Milk old"))
        foods.archive(archived)
        foods.insert(food("Bread"))

        assertEquals(
            listOf("Milk mine", "Milk verified", "Milk cached"),
            foods.search("milk*").first().map { it.name },
        )
        // Words match as prefixes, in any order.
        assertEquals(listOf("Milk verified"), foods.search("ver* mil*").first().map { it.name })
    }

    @Test
    fun `recent list shows foods I created or logged, latest first`() = runTest {
        foods.insert(food("Copied, never logged", source = FoodSource.AFCD))
        foods.insert(food("Logged earlier", source = FoodSource.AFCD, lastUsedAt = 100))
        foods.insert(food("Logged later", source = FoodSource.OFF, lastUsedAt = 200))
        foods.insert(food("Created, not logged"))

        assertEquals(
            listOf("Logged later", "Logged earlier", "Created, not logged"),
            foods.recent().first().map { it.name },
        )
    }

    @Test
    fun `food is found by barcode`() = runTest {
        foods.insert(food("Weet-Bix", barcode = "9300652010374"))
        assertEquals("Weet-Bix", foods.getByBarcode("9300652010374")?.name)
        assertNull(foods.getByBarcode("0000000000000"))
    }

    @Test
    fun `diary returns one day's entries and sums its totals`() = runTest {
        diary.insert(entry(day, MealSlot.BREAKFAST, energyKj = 1200.0, protein = 20.0))
        diary.insert(entry(day, MealSlot.DINNER, energyKj = 2300.5, protein = 45.5))
        diary.insert(entry(day.minusDays(1), MealSlot.LUNCH, energyKj = 999.0, protein = 9.0))

        assertEquals(listOf(MealSlot.BREAKFAST, MealSlot.DINNER), diary.observeDay(day).first().map { it.mealSlot })

        val totals = diary.totalsFor(day)
        assertEquals(3500.5, totals.energyKj, 1e-9)
        assertEquals(65.5, totals.protein, 1e-9)
        assertEquals(2.0, totals.carbs, 1e-9)
        assertEquals(4.0, totals.fat, 1e-9)

        assertEquals(0.0, diary.totalsFor(day.plusDays(1)).energyKj, 1e-9)
    }

    @Test
    fun `deleting a food keeps the diary entry and its snapshot`() = runTest {
        val foodId = foods.insert(food("Gone"))
        val entryId = diary.insert(entry(day, MealSlot.LUNCH, energyKj = 500.0, protein = 5.0, foodId = foodId))

        foods.delete(foodId)

        val kept = diary.getById(entryId)
        assertNotNull(kept)
        assertNull(kept!!.foodId)
        assertEquals(500.0, kept.energyKj, 1e-9)
    }

    @Test
    fun `logging snapshots nutrients and editing quantity rescales them`() = runTest {
        val repo = DiaryRepository(diary, foods, db.recipeDao())
        val foodId = foods.insertWithServings(
            food("Bread"),
            listOf(ServingEntity(foodId = 0, label = "1 slice", grams = 40.0)),
        )
        val bread = foods.getById(foodId)!!
        val slice = foods.servingsFor(foodId).single()

        val entryId = repo.logFood(day, MealSlot.BREAKFAST, bread, slice, quantity = 2.0, now = 1234)
        val logged = diary.getById(entryId)!!
        assertEquals(80.0, logged.grams!!, 1e-9)
        assertEquals(800.0, logged.energyKj, 1e-9)
        assertEquals(8.0, logged.protein, 1e-9)
        assertEquals("1 slice", logged.servingLabel)
        assertEquals(1234L, foods.getById(foodId)!!.lastUsedAt)

        // Changing the food afterwards must not change what was logged.
        foods.update(bread.copy(energyKj = 9999.0))
        repo.updateQuantity(logged, newQuantity = 3.0)
        val edited = diary.getById(entryId)!!
        assertEquals(120.0, edited.grams!!, 1e-9)
        assertEquals(1200.0, edited.energyKj, 1e-9)
        assertEquals(12.0, edited.protein, 1e-9)
    }

    @Test
    fun `weighed entries use grams directly`() = runTest {
        val repo = DiaryRepository(diary, foods, db.recipeDao())
        val foodId = foods.insert(food("Rice"))
        val entryId = repo.logFood(day, MealSlot.DINNER, foods.getById(foodId)!!, serving = null, quantity = 250.0)
        val logged = diary.getById(entryId)!!
        assertEquals(250.0, logged.grams!!, 1e-9)
        assertEquals(2500.0, logged.energyKj, 1e-9)
        assertNull(logged.servingLabel)
    }

    @Test
    fun `the goal in force is the latest one on or before the date`() = runTest {
        goals.upsert(GoalEntity(effectiveFrom = day, energyKj = 8000.0, proteinG = 150.0))
        goals.upsert(GoalEntity(effectiveFrom = day.plusDays(10), energyKj = 7500.0, proteinG = 160.0))

        assertNull(goals.observeEffective(day.minusDays(1)).first())
        assertEquals(8000.0, goals.observeEffective(day.plusDays(9)).first()!!.energyKj, 1e-9)
        assertEquals(7500.0, goals.observeEffective(day.plusDays(10)).first()!!.energyKj, 1e-9)
        assertEquals(day, goals.observeEarliest().first()!!.effectiveFrom)
        assertEquals(7500.0, goals.latest()!!.energyKj, 1e-9)
    }

    @Test
    fun `saving a goal twice on one day replaces it`() = runTest {
        goals.upsert(GoalEntity(effectiveFrom = day, energyKj = 8000.0, proteinG = 150.0))
        goals.upsert(GoalEntity(effectiveFrom = day, energyKj = 7000.0, proteinG = 170.0, fatG = 60.0))

        val goal = goals.observeEffective(day).first()!!
        assertEquals(7000.0, goal.energyKj, 1e-9)
        assertEquals(170.0, goal.proteinG, 1e-9)
        assertEquals(60.0, goal.fatG!!, 1e-9)
    }
}
