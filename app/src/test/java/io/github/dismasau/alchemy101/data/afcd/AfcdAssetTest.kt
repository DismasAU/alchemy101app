package io.github.dismasau.alchemy101.data.afcd

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.dismasau.alchemy101.data.local.AppDatabase
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.SearchQuery
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Opens the bundled afcd.db asset through Room, which fails if the asset built by
 * tools/afcd/convert_afcd.py does not match the AfcdDatabase entities.
 */
@RunWith(RobolectricTestRunner::class)
class AfcdAssetTest {
    private lateinit var afcdDb: AfcdDatabase
    private lateinit var appDb: AppDatabase
    private lateinit var afcd: AfcdDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        afcdDb = Room.databaseBuilder(context, AfcdDatabase::class.java, "afcd-test.db")
            .createFromAsset(AfcdDatabase.ASSET)
            .allowMainThreadQueries()
            .build()
        appDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        afcd = afcdDb.afcdDao()
    }

    @After
    fun tearDown() {
        afcdDb.close()
        appDb.close()
    }

    @Test
    fun `asset opens and holds the AFCD foods`() = runTest {
        assertTrue("expected over 1,500 foods", afcd.count() > 1500)
    }

    @Test
    fun `search matches every word as a prefix and ranks leading matches first`() = runTest {
        val results = afcd.search(SearchQuery.toMatch("chick brea")!!, "chick")
        assertTrue(results.isNotEmpty())
        assertTrue(results.all { "chicken" in it.name.lowercase() && "breast" in it.name.lowercase() })
        assertTrue(results.first().name.startsWith("Chicken"))

        // Raw lean chicken breast: plausible label values per 100 g.
        val raw = results.first { it.name == "Chicken, breast, lean flesh, raw" }
        assertEquals(412.0, raw.energyKj, 1e-9)
        assertEquals(22.5, raw.protein, 1e-9)
        assertEquals(false, raw.isLiquid)
    }

    @Test
    fun `liquids are stored per 100 ml`() = runTest {
        val milk = afcd.search(SearchQuery.toMatch("milk cow fluid")!!, "milk")
        assertTrue(milk.isNotEmpty())
        assertTrue(milk.all { it.isLiquid })
    }

    @Test
    fun `picking an AFCD food copies it into my foods once`() = runTest {
        val repo = FoodRepository(appDb.foodDao(), afcd, io.github.dismasau.alchemy101.data.off.FakeOffApi())
        val key = repo.searchAfcd("chicken breast raw").first().publicFoodKey

        val id = repo.importAfcd(key, now = 1)
        assertNotNull(id)
        assertEquals(id, repo.importAfcd(key, now = 2))

        val copied = appDb.foodDao().getById(id!!)!!
        assertEquals(FoodSource.AFCD, copied.source)
        assertEquals(key, copied.sourceRef)
        assertEquals(afcd.get(key)!!.energyKj, copied.energyKj, 1e-9)

        // Found by search, but kept out of the recent list until it is actually logged.
        assertEquals(listOf(id), repo.search("chicken raw").first().map { it.id })
        assertTrue(repo.search("").first().isEmpty())
    }
}
