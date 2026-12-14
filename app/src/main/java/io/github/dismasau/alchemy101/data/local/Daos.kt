package io.github.dismasau.alchemy101.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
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

    @Query("SELECT * FROM foods WHERE barcode = :barcode AND archived = 0 LIMIT 1")
    suspend fun getByBarcode(barcode: String): FoodEntity?

    /** My own and verified foods first, then most recently used. */
    @Query(
        """
        SELECT * FROM foods
        WHERE archived = 0
          AND (:query = '' OR name LIKE '%' || :query || '%' OR brand LIKE '%' || :query || '%')
        ORDER BY (verified = 1 OR source = 'CUSTOM') DESC,
                 lastUsedAt IS NULL,
                 lastUsedAt DESC,
                 name COLLATE NOCASE
        LIMIT :limit
        """,
    )
    fun search(query: String, limit: Int = 100): Flow<List<FoodEntity>>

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
