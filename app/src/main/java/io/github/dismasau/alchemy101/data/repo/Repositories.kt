package io.github.dismasau.alchemy101.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.dismasau.alchemy101.data.afcd.AfcdDao
import io.github.dismasau.alchemy101.data.afcd.AfcdFoodEntity
import io.github.dismasau.alchemy101.data.local.DiaryDao
import io.github.dismasau.alchemy101.data.local.DiaryEntryEntity
import io.github.dismasau.alchemy101.data.local.FoodDao
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.local.GoalDao
import io.github.dismasau.alchemy101.data.local.GoalEntity
import io.github.dismasau.alchemy101.data.local.IngredientDetail
import io.github.dismasau.alchemy101.data.local.MealRecap
import io.github.dismasau.alchemy101.data.local.RecipeDao
import io.github.dismasau.alchemy101.data.local.RecipeEntity
import io.github.dismasau.alchemy101.data.local.RecipeIngredientEntity
import io.github.dismasau.alchemy101.data.local.RecipeSummary
import io.github.dismasau.alchemy101.data.local.SavedMealDao
import io.github.dismasau.alchemy101.data.local.SavedMealEntity
import io.github.dismasau.alchemy101.data.local.SavedMealItemEntity
import io.github.dismasau.alchemy101.data.local.ServingEntity
import io.github.dismasau.alchemy101.data.off.OffApi
import io.github.dismasau.alchemy101.data.off.OffMapper
import io.github.dismasau.alchemy101.data.off.OffParse
import io.github.dismasau.alchemy101.data.off.OffProduct
import io.github.dismasau.alchemy101.data.off.OpenFoodFacts
import io.github.dismasau.alchemy101.domain.Barcode
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.domain.NutritionMath
import io.github.dismasau.alchemy101.domain.SearchQuery
import io.github.dismasau.alchemy101.domain.sum
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.coroutines.cancellation.CancellationException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** What a scanned barcode turned out to be. */
sealed interface BarcodeLookup {
    /** In my foods already, or just fetched from Open Food Facts and saved there. */
    data class Found(val foodId: Long) : BarcodeLookup

    /** Listed on Open Food Facts without usable nutrition: type it in from the label. */
    data class Incomplete(val barcode: String, val name: String?, val brand: String?) : BarcodeLookup

    data class NotFound(val barcode: String) : BarcodeLookup

    /** No connection, or Open Food Facts did not answer. */
    data class Unreachable(val barcode: String) : BarcodeLookup
}

@Singleton
class FoodRepository @Inject constructor(
    private val foodDao: FoodDao,
    private val afcdDao: AfcdDao,
    private val off: OffApi,
) {
    /**
     * Looks [barcode] up in my foods first, which works offline, then on Open Food Facts.
     * A product found online is saved to my foods, unverified, so the next scan is local.
     */
    suspend fun lookupBarcode(barcode: String, now: Long = System.currentTimeMillis()): BarcodeLookup {
        foodDao.getByBarcode(barcode)?.let { return BarcodeLookup.Found(it.id) }
        val response = try {
            off.product(barcode, OpenFoodFacts.FIELDS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return BarcodeLookup.Unreachable(barcode)
        }
        if (response.code() == 404) return BarcodeLookup.NotFound(barcode)
        val body = response.body() ?: return BarcodeLookup.Unreachable(barcode)
        val product = body["product"] as? JsonObject
        val found = (body["status"] as? JsonPrimitive)?.content == "1"
        if (!found || product == null) return BarcodeLookup.NotFound(barcode)
        return when (val parsed = OffMapper.parse(barcode, product)) {
            is OffParse.Complete -> BarcodeLookup.Found(importOff(parsed.product, now))
            is OffParse.Incomplete -> BarcodeLookup.Incomplete(barcode, parsed.name, parsed.brand)
        }
    }

    /**
     * Text search of Open Food Facts, Australian products first. Only runs when asked for,
     * never as-you-type. Null means it could not be reached.
     */
    suspend fun searchOnline(query: String): List<OffProduct>? {
        val words = SearchQuery.words(query).joinToString(" ")
        if (words.isBlank()) return emptyList()
        suspend fun run(q: String) = OffMapper.parseHits(off.search(OpenFoodFacts.SEARCH_URL, q, 30, OpenFoodFacts.FIELDS))
        return try {
            run("$words ${OpenFoodFacts.AUSTRALIA_FILTER}").ifEmpty { run(words) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Saves an Open Food Facts product to my foods, or returns the one already there. */
    suspend fun importOff(product: OffProduct, now: Long = System.currentTimeMillis()): Long {
        val barcode = Barcode.normalise(product.barcode) ?: product.barcode
        foodDao.getByBarcode(barcode)?.let { return it.id }
        return foodDao.insertWithServings(
            FoodEntity(
                name = product.name,
                brand = product.brand,
                barcode = barcode,
                source = FoodSource.OFF,
                sourceRef = barcode,
                // Crowd-sourced: stays unverified until checked against the label.
                verified = false,
                isLiquid = product.isLiquid,
                energyKj = product.energyKj,
                protein = product.protein,
                carbs = product.carbs,
                fat = product.fat,
                fibre = product.fibre,
                sugar = product.sugar,
                sodiumMg = product.sodiumMg,
                createdAt = now,
            ),
            product.servings.map { ServingEntity(foodId = 0, label = it.label, grams = it.grams) },
        )
    }

    /** My foods matching [query], or my recent foods when it is blank. */
    fun search(query: String): Flow<List<FoodEntity>> =
        SearchQuery.toMatch(query)?.let { foodDao.search(it) } ?: foodDao.recent()

    /** Generic Australian foods from the bundled AFCD database. */
    suspend fun searchAfcd(query: String): List<AfcdFoodEntity> {
        val match = SearchQuery.toMatch(query) ?: return emptyList()
        return afcdDao.search(match, SearchQuery.words(query).first())
    }

    /**
     * Copies an AFCD food into my foods the first time it is picked, and returns its id
     * there. Later picks reuse the same row.
     */
    suspend fun importAfcd(publicFoodKey: String, now: Long = System.currentTimeMillis()): Long? {
        foodDao.getBySourceRef(FoodSource.AFCD, publicFoodKey)?.let { return it.id }
        val afcd = afcdDao.get(publicFoodKey) ?: return null
        return foodDao.insert(
            FoodEntity(
                name = afcd.name,
                source = FoodSource.AFCD,
                sourceRef = afcd.publicFoodKey,
                isLiquid = afcd.isLiquid,
                energyKj = afcd.energyKj,
                protein = afcd.protein,
                carbs = afcd.carbs,
                fat = afcd.fat,
                fibre = afcd.fibre,
                sugar = afcd.sugar,
                sodiumMg = afcd.sodiumMg,
                createdAt = now,
            ),
        )
    }

    fun observeFood(id: Long): Flow<FoodEntity?> = foodDao.observeById(id)

    fun observeServings(foodId: Long): Flow<List<ServingEntity>> = foodDao.observeServings(foodId)

    suspend fun food(id: Long): FoodEntity? = foodDao.getById(id)

    suspend fun servings(foodId: Long): List<ServingEntity> = foodDao.servingsFor(foodId)

    suspend fun create(food: FoodEntity, servings: List<ServingEntity>): Long =
        foodDao.insertWithServings(food, servings)

    suspend fun update(food: FoodEntity) = foodDao.update(food)

    suspend fun addServing(foodId: Long, label: String, grams: Double): Long =
        foodDao.insertServing(ServingEntity(foodId = foodId, label = label, grams = grams))

    suspend fun deleteServing(id: Long) = foodDao.deleteServing(id)
}

/**
 * An amount of a food or recipe worked out against the data as it is now, ready to be
 * written to the diary as a snapshot.
 */
data class Portion(
    val foodId: Long? = null,
    val recipeId: Long? = null,
    val servingId: Long? = null,
    /** Number of servings, or grams/ml when [servingLabel] is null. */
    val quantity: Double,
    val grams: Double?,
    val name: String,
    val servingLabel: String? = null,
    val isLiquid: Boolean = false,
    val nutrients: Nutrients,
) {
    companion object {
        const val RECIPE_SERVING = "serving"

        /** [quantity] of [serving], or [quantity] grams/ml when [serving] is null. */
        fun ofFood(food: FoodEntity, serving: ServingEntity?, quantity: Double): Portion {
            val grams = NutritionMath.servingGrams(serving?.grams ?: 1.0, quantity)
            return Portion(
                foodId = food.id,
                servingId = serving?.id,
                quantity = quantity,
                grams = grams,
                name = listOfNotNull(food.name, food.brand?.takeIf { it.isNotBlank() }).joinToString(", "),
                servingLabel = serving?.label,
                isLiquid = food.isLiquid,
                nutrients = NutritionMath.forGrams(food.per100(), grams),
            )
        }

        /**
         * [quantity] servings of a recipe, or [quantity] grams of the finished dish when
         * [byWeight]. Null when asked for by weight and the recipe has no cooked weight.
         */
        fun ofRecipe(summary: RecipeSummary, byWeight: Boolean, quantity: Double): Portion? {
            val recipe = summary.recipe
            if (recipe.servingsYield <= 0) return null
            return if (byWeight) {
                val cooked = recipe.cookedWeightGrams?.takeIf { it > 0 } ?: return null
                Portion(
                    recipeId = recipe.id,
                    quantity = quantity,
                    grams = quantity,
                    name = recipe.name,
                    nutrients = NutritionMath.forGrams(NutritionMath.recipePer100g(summary.total(), cooked), quantity),
                )
            } else {
                Portion(
                    recipeId = recipe.id,
                    quantity = quantity,
                    grams = summary.servingGrams()?.let { it * quantity },
                    name = recipe.name,
                    servingLabel = RECIPE_SERVING,
                    nutrients = summary.perServing() * quantity,
                )
            }
        }
    }
}

@Singleton
class DiaryRepository @Inject constructor(
    private val diaryDao: DiaryDao,
    private val foodDao: FoodDao,
    private val recipeDao: RecipeDao,
) {
    fun observeDay(date: LocalDate): Flow<List<DiaryEntryEntity>> = diaryDao.observeDay(date)

    suspend fun day(date: LocalDate): List<DiaryEntryEntity> = diaryDao.getDay(date)

    /** Recent meals that could be copied into [slot] on [date], newest first. */
    suspend fun recentMeals(date: LocalDate, slot: MealSlot): List<MealRecap> = diaryDao.recentMeals(date, slot)

    /** Writes [portion] to the diary as a snapshot. */
    suspend fun log(date: LocalDate, slot: MealSlot, portion: Portion, now: Long = System.currentTimeMillis()): Long {
        val id = diaryDao.insert(
            DiaryEntryEntity(
                date = date,
                mealSlot = slot,
                foodId = portion.foodId,
                recipeId = portion.recipeId,
                servingId = portion.servingId,
                quantity = portion.quantity,
                grams = portion.grams,
                nameSnapshot = portion.name,
                servingLabel = portion.servingLabel,
                isLiquid = portion.isLiquid,
                energyKj = portion.nutrients.energyKj,
                protein = portion.nutrients.protein,
                carbs = portion.nutrients.carbs,
                fat = portion.nutrients.fat,
                loggedAt = now,
            ),
        )
        portion.foodId?.let { foodDao.touch(it, now) }
        return id
    }

    /**
     * Logs [quantity] of [serving], or [quantity] grams/ml when [serving] is null,
     * snapshotting the nutrients at this moment.
     */
    suspend fun logFood(
        date: LocalDate,
        slot: MealSlot,
        food: FoodEntity,
        serving: ServingEntity?,
        quantity: Double,
        now: Long = System.currentTimeMillis(),
    ): Long = log(date, slot, Portion.ofFood(food, serving, quantity), now)

    /** Logs servings of a recipe, or grams of it when [byWeight]. Null if that cannot be worked out. */
    suspend fun logRecipe(
        date: LocalDate,
        slot: MealSlot,
        recipeId: Long,
        byWeight: Boolean,
        quantity: Double,
        now: Long = System.currentTimeMillis(),
    ): Long? {
        val summary = recipeDao.summary(recipeId) ?: return null
        val portion = Portion.ofRecipe(summary, byWeight, quantity) ?: return null
        return log(date, slot, portion, now)
    }

    /** Copies one meal into [toSlot] on [toDate]. Returns the ids of the new entries. */
    suspend fun copyMeal(
        fromDate: LocalDate,
        fromSlot: MealSlot,
        toDate: LocalDate,
        toSlot: MealSlot,
        now: Long = System.currentTimeMillis(),
    ): List<Long> = diaryDao.getMeal(fromDate, fromSlot).map { log(toDate, toSlot, current(it), now) }

    /** Copies every meal of [fromDate] into the same meals on [toDate]. */
    suspend fun copyDay(fromDate: LocalDate, toDate: LocalDate, now: Long = System.currentTimeMillis()): List<Long> =
        diaryDao.getDay(fromDate).map { log(toDate, it.mealSlot, current(it), now) }

    /**
     * The same amount as [entry], worked out again from the food or recipe as it is now, so
     * a copy picks up corrections made since. Falls back to the old snapshot when the food
     * or recipe is gone.
     */
    private suspend fun current(entry: DiaryEntryEntity): Portion {
        val snapshot = Portion(
            foodId = entry.foodId,
            recipeId = entry.recipeId,
            servingId = entry.servingId,
            quantity = entry.quantity,
            grams = entry.grams,
            name = entry.nameSnapshot,
            servingLabel = entry.servingLabel,
            isLiquid = entry.isLiquid,
            nutrients = entry.nutrients(),
        )
        entry.foodId?.let { foodId ->
            val food = foodDao.getById(foodId) ?: return snapshot
            val serving = entry.servingId?.let { foodDao.servingById(it) }
            return if (serving != null) {
                Portion.ofFood(food, serving, entry.quantity)
            } else {
                Portion.ofFood(food, null, entry.grams ?: entry.quantity)
            }
        }
        entry.recipeId?.let { recipeId ->
            val summary = recipeDao.summary(recipeId) ?: return snapshot
            return Portion.ofRecipe(summary, byWeight = entry.servingLabel == null, entry.quantity) ?: snapshot
        }
        return snapshot
    }

    /** Changes an entry's quantity by rescaling its snapshot. */
    suspend fun updateQuantity(entry: DiaryEntryEntity, newQuantity: Double) {
        val scaled = NutritionMath.rescale(entry.nutrients(), entry.quantity, newQuantity)
        diaryDao.update(
            entry.copy(
                quantity = newQuantity,
                grams = entry.grams?.let { it * newQuantity / entry.quantity },
                energyKj = scaled.energyKj,
                protein = scaled.protein,
                carbs = scaled.carbs,
                fat = scaled.fat,
            ),
        )
    }

    suspend fun delete(id: Long) = diaryDao.delete(id)

    suspend fun deleteAll(ids: List<Long>) = diaryDao.deleteAll(ids)
}

@Singleton
class RecipeRepository @Inject constructor(private val recipeDao: RecipeDao) {
    fun observeRecipes(): Flow<List<RecipeSummary>> = recipeDao.observeSummaries()

    fun observe(id: Long): Flow<RecipeSummary?> = recipeDao.observeSummary(id)

    suspend fun recipe(id: Long): RecipeEntity? = recipeDao.getById(id)

    suspend fun ingredients(recipeId: Long): List<IngredientDetail> = recipeDao.ingredients(recipeId)

    suspend fun save(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>): Long =
        recipeDao.save(recipe, ingredients)

    /** Hides the recipe. Diary entries and saved meals that use it keep working. */
    suspend fun archive(id: Long) = recipeDao.archive(id)
}

/** One line of a saved meal with its amount worked out; [portion] is null if its food or recipe is gone. */
data class SavedMealLine(val item: SavedMealItemEntity, val portion: Portion?)

data class SavedMealSummary(val meal: SavedMealEntity, val itemCount: Int, val total: Nutrients)

@Singleton
class SavedMealRepository @Inject constructor(
    private val savedMealDao: SavedMealDao,
    private val foodDao: FoodDao,
    private val recipeDao: RecipeDao,
    private val diary: DiaryRepository,
) {
    fun observeMeals(): Flow<List<SavedMealSummary>> = savedMealDao.observeAll().map { meals ->
        meals.map { SavedMealSummary(it.meal, it.itemCount, lines(it.meal.id).mapNotNull { line -> line.portion?.nutrients }.sum()) }
    }

    suspend fun meal(id: Long): SavedMealEntity? = savedMealDao.getById(id)

    suspend fun lines(mealId: Long): List<SavedMealLine> =
        savedMealDao.items(mealId).map { SavedMealLine(it, portion(it)) }

    /** The item's amount against the food or recipe as it is now. */
    suspend fun portion(item: SavedMealItemEntity): Portion? {
        item.foodId?.let { foodId ->
            val food = foodDao.getById(foodId) ?: return null
            val serving = item.servingId?.let { foodDao.servingById(it) }
            return if (serving != null) {
                Portion.ofFood(food, serving, item.quantity)
            } else {
                Portion.ofFood(food, null, item.grams ?: item.quantity)
            }
        }
        item.recipeId?.let { recipeId ->
            val summary = recipeDao.summary(recipeId) ?: return null
            return Portion.ofRecipe(summary, byWeight = item.grams != null, item.quantity)
        }
        return null
    }

    /** Saves a meal from the diary as a named combination. Null when there is nothing to save. */
    suspend fun saveFromEntries(name: String, entries: List<DiaryEntryEntity>, now: Long = System.currentTimeMillis()): Long? {
        val items = entries.mapNotNull(::itemFor)
        if (items.isEmpty()) return null
        return savedMealDao.save(SavedMealEntity(name = name, createdAt = now), items)
    }

    suspend fun save(meal: SavedMealEntity, items: List<SavedMealItemEntity>): Long = savedMealDao.save(meal, items)

    suspend fun delete(id: Long) = savedMealDao.delete(id)

    /** Logs every item of the meal. Returns the ids of the new diary entries. */
    suspend fun log(mealId: Long, date: LocalDate, slot: MealSlot, now: Long = System.currentTimeMillis()): List<Long> =
        lines(mealId).mapNotNull { line -> line.portion?.let { diary.log(date, slot, it, now) } }

    companion object {
        fun itemFor(portion: Portion) = SavedMealItemEntity(
            savedMealId = 0,
            foodId = portion.foodId,
            recipeId = portion.recipeId,
            servingId = portion.servingId,
            quantity = portion.quantity,
            // For a recipe, a weight here means "this many grams" rather than servings.
            grams = if (portion.recipeId != null && portion.servingLabel != null) null else portion.grams,
        )

        /** Entries whose food or recipe has since gone cannot be re-logged, so they are left out. */
        fun itemFor(entry: DiaryEntryEntity): SavedMealItemEntity? {
            if (entry.foodId == null && entry.recipeId == null) return null
            return SavedMealItemEntity(
                savedMealId = 0,
                foodId = entry.foodId,
                recipeId = entry.recipeId,
                servingId = entry.servingId,
                quantity = entry.quantity,
                grams = if (entry.recipeId != null && entry.servingLabel != null) null else entry.grams,
            )
        }
    }
}

@Singleton
class GoalRepository @Inject constructor(private val goalDao: GoalDao) {
    /**
     * The goal for [date]. Days before the first goal was set use that first goal, so
     * back-filled days still show targets.
     */
    fun observeFor(date: LocalDate): Flow<GoalEntity?> =
        combine(goalDao.observeEffective(date), goalDao.observeEarliest()) { effective, earliest ->
            effective ?: earliest
        }

    suspend fun latest(): GoalEntity? = goalDao.latest()

    suspend fun save(goal: GoalEntity) = goalDao.upsert(goal)
}

@Singleton
class SettingsRepository @Inject constructor(private val dataStore: DataStore<Preferences>) {
    /** Calories by default; Australian labels use kJ, so the toggle is one tap away. */
    val energyUnit: Flow<EnergyUnit> = dataStore.data.map { prefs ->
        prefs[ENERGY_UNIT]?.let { runCatching { EnergyUnit.valueOf(it) }.getOrNull() } ?: EnergyUnit.KCAL
    }

    suspend fun setEnergyUnit(unit: EnergyUnit) {
        dataStore.edit { it[ENERGY_UNIT] = unit.name }
    }

    private companion object {
        val ENERGY_UNIT = stringPreferencesKey("energy_unit")
    }
}
