package io.github.dismasau.alchemy101.data.afcd

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

/**
 * One generic food from the FSANZ Australian Food Composition Database. Values are per
 * 100 g, or per 100 ml when [isLiquid] (taken from AFCD's "liquids only" sheet).
 */
@Entity(tableName = "afcd_foods")
data class AfcdFoodEntity(
    @PrimaryKey val publicFoodKey: String,
    val name: String,
    val isLiquid: Boolean,
    val energyKj: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fibre: Double?,
    val sugar: Double?,
    val sodiumMg: Double?,
)

@Fts4(contentEntity = AfcdFoodEntity::class)
@Entity(tableName = "afcd_foods_fts")
data class AfcdFoodFtsEntity(val name: String)

@Dao
interface AfcdDao {
    /**
     * Full-text search. Names that start with [firstWord] come first, then shorter names,
     * because AFCD names run from general to specific ("Chicken, breast, lean, baked").
     */
    @Query(
        """
        SELECT f.* FROM afcd_foods f
        JOIN afcd_foods_fts ON afcd_foods_fts.rowid = f.rowid
        WHERE afcd_foods_fts MATCH :match
        ORDER BY (f.name LIKE :firstWord || '%') DESC, length(f.name), f.name
        LIMIT :limit
        """,
    )
    suspend fun search(match: String, firstWord: String, limit: Int = 50): List<AfcdFoodEntity>

    @Query("SELECT * FROM afcd_foods WHERE publicFoodKey = :key")
    suspend fun get(key: String): AfcdFoodEntity?

    @Query("SELECT COUNT(*) FROM afcd_foods")
    suspend fun count(): Int
}

/**
 * Read-only reference data, shipped as the asset [ASSET] and built by
 * tools/afcd/convert_afcd.py. It holds no user data, so it is simply replaced: to ship a
 * new AFCD release, regenerate the asset and raise [version].
 */
@Database(
    entities = [AfcdFoodEntity::class, AfcdFoodFtsEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AfcdDatabase : RoomDatabase() {
    abstract fun afcdDao(): AfcdDao

    companion object {
        const val NAME = "afcd.db"
        const val ASSET = "afcd.db"
        const val RELEASE = "Release 3"
    }
}
