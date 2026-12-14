package io.github.dismasau.alchemy101.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.time.LocalDate

/**
 * The user's data. Never use destructive migrations here: every version bump adds a
 * Migration to [MIGRATIONS] and a schema JSON under app/schemas.
 */
@Database(
    entities = [
        FoodEntity::class,
        FoodFtsEntity::class,
        ServingEntity::class,
        DiaryEntryEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class,
        SavedMealEntity::class,
        SavedMealItemEntity::class,
        GoalEntity::class,
        WeightEntryEntity::class,
        DailyStepsEntity::class,
        ExerciseEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun foodDao(): FoodDao
    abstract fun diaryDao(): DiaryDao
    abstract fun goalDao(): GoalDao
    abstract fun recipeDao(): RecipeDao
    abstract fun savedMealDao(): SavedMealDao

    companion object {
        const val NAME = "alchemy.db"

        /** Add one Migration per schema version bump. */
        val MIGRATIONS: Array<androidx.room.migration.Migration> = emptyArray()
    }
}

class Converters {
    /** Dates are stored as ISO text (2026-12-14): readable in exports and sorts correctly. */
    @TypeConverter
    fun dateToString(date: LocalDate?): String? = date?.toString()

    @TypeConverter
    fun stringToDate(value: String?): LocalDate? = value?.let(LocalDate::parse)
}
