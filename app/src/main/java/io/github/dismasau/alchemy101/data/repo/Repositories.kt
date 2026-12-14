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
import io.github.dismasau.alchemy101.domain.NutritionMath
import io.github.dismasau.alchemy101.domain.SearchQuery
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

@Singleton
class DiaryRepository @Inject constructor(
    private val diaryDao: DiaryDao,
    private val foodDao: FoodDao,
) {
    fun observeDay(date: LocalDate): Flow<List<DiaryEntryEntity>> = diaryDao.observeDay(date)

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
    ): Long {
        val grams = NutritionMath.servingGrams(serving?.grams ?: 1.0, quantity)
        val nutrients = NutritionMath.forGrams(food.per100(), grams)
        val id = diaryDao.insert(
            DiaryEntryEntity(
                date = date,
                mealSlot = slot,
                foodId = food.id,
                servingId = serving?.id,
                quantity = quantity,
                grams = grams,
                nameSnapshot = listOfNotNull(food.name, food.brand?.takeIf { it.isNotBlank() })
                    .joinToString(", "),
                servingLabel = serving?.label,
                isLiquid = food.isLiquid,
                energyKj = nutrients.energyKj,
                protein = nutrients.protein,
                carbs = nutrients.carbs,
                fat = nutrients.fat,
                loggedAt = now,
            ),
        )
        foodDao.touch(food.id, now)
        return id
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
