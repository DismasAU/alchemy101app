package io.github.dismasau.alchemy101.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.domain.NutritionMath
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface FoodDao {
    @Insert
    suspend fun insert(food: FoodEntity): Long

    @Update
    suspend fun update(food: FoodEntity)

    @Query("SELECT * FROM foods WHERE id = :id")
    suspend fun getById(id: Long): FoodEntity?

    @Query("SELECT * FROM foods WHERE id = :id")
    fun observeById(id: Long): Flow<FoodEntity?>

    /** Should two foods share a barcode, the one I have checked wins, then the newest. */
    @Query("SELECT * FROM foods WHERE barcode = :barcode AND archived = 0 ORDER BY verified DESC, id DESC LIMIT 1")
    suspend fun getByBarcode(barcode: String): FoodEntity?

    /**
     * Full-text search of my foods: my own and verified foods first, then most recently
     * used. [match] comes from SearchQuery.toMatch.
     */
    @Query(
        """
        SELECT f.* FROM foods f
        JOIN foods_fts ON foods_fts.rowid = f.id
        WHERE foods_fts MATCH :match AND f.archived = 0
        ORDER BY (f.verified = 1 OR f.source = 'CUSTOM') DESC,
                 f.lastUsedAt IS NULL,
                 f.lastUsedAt DESC,
                 f.name COLLATE NOCASE
        LIMIT :limit
        """,
    )
    fun search(match: String, limit: Int = 100): Flow<List<FoodEntity>>

    /** Shown before anything is typed: foods I have logged or created, latest first. */
    @Query(
        """
        SELECT * FROM foods
        WHERE archived = 0 AND (lastUsedAt IS NOT NULL OR source = 'CUSTOM')
        ORDER BY lastUsedAt IS NULL, lastUsedAt DESC, name COLLATE NOCASE
        LIMIT :limit
        """,
    )
    fun recent(limit: Int = 100): Flow<List<FoodEntity>>

    @Query("SELECT * FROM foods WHERE source = :source AND sourceRef = :sourceRef LIMIT 1")
    suspend fun getBySourceRef(source: FoodSource, sourceRef: String): FoodEntity?

    @Query("UPDATE foods SET lastUsedAt = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)

    @Query("UPDATE foods SET archived = 1 WHERE id = :id")
    suspend fun archive(id: Long)

    @Query("DELETE FROM foods WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insertServing(serving: ServingEntity): Long

    @Query("DELETE FROM servings WHERE id = :id")
    suspend fun deleteServing(id: Long)

    @Query("SELECT * FROM servings WHERE id = :id")
    suspend fun servingById(id: Long): ServingEntity?

    @Query("SELECT * FROM servings WHERE foodId = :foodId ORDER BY id")
    suspend fun servingsFor(foodId: Long): List<ServingEntity>

    @Query("SELECT * FROM servings WHERE foodId = :foodId ORDER BY id")
    fun observeServings(foodId: Long): Flow<List<ServingEntity>>

    @Transaction
    suspend fun insertWithServings(food: FoodEntity, servings: List<ServingEntity>): Long {
        val foodId = insert(food)
        servings.forEach { insertServing(it.copy(foodId = foodId)) }
        return foodId
    }
}

/** One meal on one day, summed up, for choosing a meal to copy. */
data class MealRecap(
    val date: LocalDate,
    val mealSlot: MealSlot,
    val items: Int,
    val energyKj: Double,
    val protein: Double,
    val names: String,
)

data class NutrientTotals(
    val energyKj: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
)

@Dao
interface DiaryDao {
    @Insert
    suspend fun insert(entry: DiaryEntryEntity): Long

    @Insert
    suspend fun insertAll(entries: List<DiaryEntryEntity>)

    @Update
    suspend fun update(entry: DiaryEntryEntity)

    @Query("DELETE FROM diary_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM diary_entries WHERE id IN (:ids)")
    suspend fun deleteAll(ids: List<Long>)

    /** The latest meals logged, other than the one at [date] and [slot] itself. */
    @Query(
        """
        SELECT date, mealSlot, COUNT(*) AS items, SUM(energyKj) AS energyKj, SUM(protein) AS protein,
               GROUP_CONCAT(nameSnapshot, ', ') AS names
        FROM diary_entries
        WHERE NOT (date = :date AND mealSlot = :slot)
        GROUP BY date, mealSlot
        ORDER BY date DESC,
                 CASE mealSlot WHEN 'BREAKFAST' THEN 0 WHEN 'LUNCH' THEN 1 WHEN 'DINNER' THEN 2 ELSE 3 END DESC
        LIMIT :limit
        """,
    )
    suspend fun recentMeals(date: LocalDate, slot: MealSlot, limit: Int = 40): List<MealRecap>

    @Query("SELECT * FROM diary_entries WHERE date = :date AND mealSlot = :slot ORDER BY loggedAt, id")
    suspend fun getMeal(date: LocalDate, slot: MealSlot): List<DiaryEntryEntity>

    @Query("SELECT * FROM diary_entries WHERE id = :id")
    suspend fun getById(id: Long): DiaryEntryEntity?

    @Query("SELECT * FROM diary_entries WHERE date = :date ORDER BY loggedAt, id")
    fun observeDay(date: LocalDate): Flow<List<DiaryEntryEntity>>

    @Query("SELECT * FROM diary_entries WHERE date = :date ORDER BY loggedAt, id")
    suspend fun getDay(date: LocalDate): List<DiaryEntryEntity>

    @Query(
        """
        SELECT COALESCE(SUM(energyKj), 0) AS energyKj,
               COALESCE(SUM(protein), 0) AS protein,
               COALESCE(SUM(carbs), 0) AS carbs,
               COALESCE(SUM(fat), 0) AS fat
        FROM diary_entries WHERE date = :date
        """,
    )
    suspend fun totalsFor(date: LocalDate): NutrientTotals
}

@Dao
interface GoalDao {
    @Upsert
    suspend fun upsert(goal: GoalEntity)

    /** The goal in force on [date]: the latest one that started on or before it. */
    @Query("SELECT * FROM goals WHERE effectiveFrom <= :date ORDER BY effectiveFrom DESC LIMIT 1")
    fun observeEffective(date: LocalDate): Flow<GoalEntity?>

    @Query("SELECT * FROM goals ORDER BY effectiveFrom ASC LIMIT 1")
    fun observeEarliest(): Flow<GoalEntity?>

    @Query("SELECT * FROM goals ORDER BY effectiveFrom DESC LIMIT 1")
    suspend fun latest(): GoalEntity?
}

/** A recipe with the nutrients of the whole dish, summed from its ingredients as they are now. */
data class RecipeSummary(
    @Embedded val recipe: RecipeEntity,
    val ingredientCount: Int,
    val totalEnergyKj: Double,
    val totalProtein: Double,
    val totalCarbs: Double,
    val totalFat: Double,
) {
    fun total() = Nutrients(totalEnergyKj, totalProtein, totalCarbs, totalFat)

    fun perServing() = NutritionMath.recipePerServing(total(), recipe.servingsYield)

    /** Weight of one serving, known only when the cooked weight was entered. */
    fun servingGrams(): Double? = recipe.cookedWeightGrams?.let { it / recipe.servingsYield }
}

/** One ingredient with the food it points to and the label of its serving, if it has one. */
data class IngredientDetail(
    @Embedded val ingredient: RecipeIngredientEntity,
    @Embedded(prefix = "food_") val food: FoodEntity,
    val servingLabel: String?,
)

/** Each recipe with whole-dish totals worked out from its ingredients' current values. */
private const val RECIPE_SUMMARY = """
        SELECT r.*, COUNT(i.id) AS ingredientCount,
               COALESCE(SUM(f.energyKj * i.grams / 100.0), 0) AS totalEnergyKj,
               COALESCE(SUM(f.protein * i.grams / 100.0), 0) AS totalProtein,
               COALESCE(SUM(f.carbs * i.grams / 100.0), 0) AS totalCarbs,
               COALESCE(SUM(f.fat * i.grams / 100.0), 0) AS totalFat
        FROM recipes r
        LEFT JOIN recipe_ingredients i ON i.recipeId = r.id
        LEFT JOIN foods f ON f.id = i.foodId
"""

@Dao
interface RecipeDao {
    @Insert
    suspend fun insert(recipe: RecipeEntity): Long

    @Update
    suspend fun update(recipe: RecipeEntity)

    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun getById(id: Long): RecipeEntity?

    /** Recipes in the diary or in a saved meal must stay readable, so they are archived. */
    @Query("UPDATE recipes SET archived = 1 WHERE id = :id")
    suspend fun archive(id: Long)

    @Query("$RECIPE_SUMMARY WHERE r.archived = 0 GROUP BY r.id ORDER BY r.name COLLATE NOCASE")
    fun observeSummaries(): Flow<List<RecipeSummary>>

    @Query("$RECIPE_SUMMARY WHERE r.id = :id GROUP BY r.id")
    fun observeSummary(id: Long): Flow<RecipeSummary?>

    @Query("$RECIPE_SUMMARY WHERE r.id = :id GROUP BY r.id")
    suspend fun summary(id: Long): RecipeSummary?

    @Query(
        """
        SELECT i.*,
               f.id AS food_id, f.name AS food_name, f.brand AS food_brand, f.barcode AS food_barcode,
               f.source AS food_source, f.sourceRef AS food_sourceRef, f.verified AS food_verified,
               f.isLiquid AS food_isLiquid, f.energyKj AS food_energyKj, f.protein AS food_protein,
               f.carbs AS food_carbs, f.fat AS food_fat, f.fibre AS food_fibre, f.sugar AS food_sugar,
               f.sodiumMg AS food_sodiumMg, f.archived AS food_archived, f.createdAt AS food_createdAt,
               f.lastUsedAt AS food_lastUsedAt,
               s.label AS servingLabel
        FROM recipe_ingredients i
        JOIN foods f ON f.id = i.foodId
        LEFT JOIN servings s ON s.id = i.servingId
        WHERE i.recipeId = :recipeId
        ORDER BY i.position, i.id
        """,
    )
    suspend fun ingredients(recipeId: Long): List<IngredientDetail>

    @Insert
    suspend fun insertIngredients(ingredients: List<RecipeIngredientEntity>)

    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun clearIngredients(recipeId: Long)

    /** Saves a recipe and replaces its ingredient list in one go. Returns the recipe id. */
    @Transaction
    suspend fun save(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>): Long {
        val id = if (recipe.id == 0L) insert(recipe) else recipe.id.also { update(recipe) }
        clearIngredients(id)
        insertIngredients(ingredients.mapIndexed { index, it -> it.copy(id = 0, recipeId = id, position = index) })
        return id
    }
}

data class SavedMealWithCount(
    @Embedded val meal: SavedMealEntity,
    val itemCount: Int,
)

@Dao
interface SavedMealDao {
    @Insert
    suspend fun insert(meal: SavedMealEntity): Long

    @Update
    suspend fun update(meal: SavedMealEntity)

    @Query("DELETE FROM saved_meals WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM saved_meals WHERE id = :id")
    suspend fun getById(id: Long): SavedMealEntity?

    /** Joined to the items so the list refreshes when a meal's contents change. */
    @Query(
        """
        SELECT m.*, COUNT(i.id) AS itemCount
        FROM saved_meals m LEFT JOIN saved_meal_items i ON i.savedMealId = m.id
        GROUP BY m.id
        ORDER BY m.name COLLATE NOCASE
        """,
    )
    fun observeAll(): Flow<List<SavedMealWithCount>>

    @Query("SELECT * FROM saved_meal_items WHERE savedMealId = :mealId ORDER BY position, id")
    suspend fun items(mealId: Long): List<SavedMealItemEntity>

    @Insert
    suspend fun insertItems(items: List<SavedMealItemEntity>)

    @Query("DELETE FROM saved_meal_items WHERE savedMealId = :mealId")
    suspend fun clearItems(mealId: Long)

    @Transaction
    suspend fun save(meal: SavedMealEntity, items: List<SavedMealItemEntity>): Long {
        val id = if (meal.id == 0L) insert(meal) else meal.id.also { update(meal) }
        clearItems(id)
        insertItems(items.mapIndexed { index, it -> it.copy(id = 0, savedMealId = id, position = index) })
        return id
    }
}
