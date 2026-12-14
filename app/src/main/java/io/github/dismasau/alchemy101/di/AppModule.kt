package io.github.dismasau.alchemy101.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.dismasau.alchemy101.data.afcd.AfcdDao
import io.github.dismasau.alchemy101.data.afcd.AfcdDatabase
import io.github.dismasau.alchemy101.data.local.AppDatabase
import io.github.dismasau.alchemy101.data.local.DiaryDao
import io.github.dismasau.alchemy101.data.local.FoodDao
import io.github.dismasau.alchemy101.data.local.GoalDao
import io.github.dismasau.alchemy101.data.local.RecipeDao
import io.github.dismasau.alchemy101.data.local.SavedMealDao
import javax.inject.Singleton

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()

    /** Copied from the bundled asset on first use, and again whenever its version rises. */
    @Provides
    @Singleton
    fun afcdDatabase(@ApplicationContext context: Context): AfcdDatabase =
        Room.databaseBuilder(context, AfcdDatabase::class.java, AfcdDatabase.NAME)
            .createFromAsset(AfcdDatabase.ASSET)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun afcdDao(db: AfcdDatabase): AfcdDao = db.afcdDao()

    @Provides
    fun foodDao(db: AppDatabase): FoodDao = db.foodDao()

    @Provides
    fun diaryDao(db: AppDatabase): DiaryDao = db.diaryDao()

    @Provides
    fun goalDao(db: AppDatabase): GoalDao = db.goalDao()

    @Provides
    fun recipeDao(db: AppDatabase): RecipeDao = db.recipeDao()

    @Provides
    fun savedMealDao(db: AppDatabase): SavedMealDao = db.savedMealDao()

    @Provides
    @Singleton
    fun settingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.settingsDataStore
}
