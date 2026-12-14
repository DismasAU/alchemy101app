package io.github.dismasau.alchemy101.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.Nutrients
import java.time.LocalDate

/**
 * Nutrients are per 100 g, or per 100 ml when [isLiquid]. Energy is stored in kJ only;
 * calories are derived for display. Foods in use are archived, never deleted.
 */
@Entity(tableName = "foods", indices = [Index("barcode"), Index("name")])
data class FoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val brand: String? = null,
    val barcode: String? = null,
    val source: FoodSource = FoodSource.CUSTOM,
    /** The id of this food in its source, e.g. the AFCD public food key. */
    val sourceRef: String? = null,
    val verified: Boolean = false,
    val isLiquid: Boolean = false,
    val energyKj: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fibre: Double? = null,
    val sugar: Double? = null,
    val sodiumMg: Double? = null,
    val archived: Boolean = false,
    val createdAt: Long,
    val lastUsedAt: Long? = null,
) {
    fun per100() = Nutrients(energyKj, protein, carbs, fat)
}

/** Full-text index over food names and brands, kept in sync by Room triggers. */
@Fts4(contentEntity = FoodEntity::class)
@Entity(tableName = "foods_fts")
data class FoodFtsEntity(
    val name: String,
    val brand: String?,
)

@Entity(
    tableName = "servings",
    foreignKeys = [
        ForeignKey(
            entity = FoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("foodId")],
)
data class ServingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val foodId: Long,
    /** For example "1 slice" or "1 cup". */
    val label: String,
    /** Grams, or ml for liquids. */
    val grams: Double,
)

/**
 * One logged item. The name, serving label, weight and nutrients are snapshots taken when
 * logging, so later edits to the food, serving or recipe never change history.
 */
@Entity(
    tableName = "diary_entries",
    foreignKeys = [
        ForeignKey(
            entity = FoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ServingEntity::class,
            parentColumns = ["id"],
            childColumns = ["servingId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("date"), Index("foodId"), Index("recipeId"), Index("servingId")],
)
data class DiaryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val mealSlot: MealSlot,
    val foodId: Long? = null,
    val recipeId: Long? = null,
    val servingId: Long? = null,
    /** Number of servings, or grams/ml when [servingLabel] is null. */
    val quantity: Double,
    /** Resolved weight. Null only for recipes logged by serving with no cooked weight. */
    val grams: Double?,
    val nameSnapshot: String,
    val servingLabel: String? = null,
    val isLiquid: Boolean = false,
    val energyKj: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val loggedAt: Long,
) {
    fun nutrients() = Nutrients(energyKj, protein, carbs, fat)
}

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val servingsYield: Double,
    /** Weight of the finished dish, so it can be logged by grams as well as by serving. */
    val cookedWeightGrams: Double? = null,
    val sourceUrl: String? = null,
    val notes: String? = null,
    val archived: Boolean = false,
    val createdAt: Long,
)

@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ServingEntity::class,
            parentColumns = ["id"],
            childColumns = ["servingId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("recipeId"), Index("foodId"), Index("servingId")],
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val foodId: Long,
    val servingId: Long? = null,
    val quantity: Double,
    val grams: Double,
    val position: Int = 0,
)

@Entity(tableName = "saved_meals")
data class SavedMealEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "saved_meal_items",
    foreignKeys = [
        ForeignKey(
            entity = SavedMealEntity::class,
            parentColumns = ["id"],
            childColumns = ["savedMealId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ServingEntity::class,
            parentColumns = ["id"],
            childColumns = ["servingId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("savedMealId"), Index("foodId"), Index("recipeId"), Index("servingId")],
)
data class SavedMealItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val savedMealId: Long,
    val foodId: Long? = null,
    val recipeId: Long? = null,
    val servingId: Long? = null,
    val quantity: Double,
    val grams: Double? = null,
    val position: Int = 0,
)

/** Daily targets that apply from [effectiveFrom] until a later goal replaces them. */
@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey val effectiveFrom: LocalDate,
    val energyKj: Double,
    val proteinG: Double,
    val carbsG: Double? = null,
    val fatG: Double? = null,
)

@Entity(tableName = "weight_entries", indices = [Index("date", unique = true)])
data class WeightEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val weightKg: Double,
    val waistCm: Double? = null,
    val chestCm: Double? = null,
    val hipsCm: Double? = null,
    val note: String? = null,
)

@Entity(tableName = "daily_steps")
data class DailyStepsEntity(
    @PrimaryKey val date: LocalDate,
    val steps: Int,
)

@Entity(tableName = "exercises", indices = [Index("date")])
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val type: String,
    val durationMin: Int,
    val estimatedBurnKj: Double? = null,
)
