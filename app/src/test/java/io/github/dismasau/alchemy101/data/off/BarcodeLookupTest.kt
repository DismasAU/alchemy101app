package io.github.dismasau.alchemy101.data.off

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.dismasau.alchemy101.data.afcd.AfcdDatabase
import io.github.dismasau.alchemy101.data.local.AppDatabase
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.repo.BarcodeLookup
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.domain.FoodSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BarcodeLookupTest {
    private lateinit var appDb: AppDatabase
    private lateinit var afcdDb: AfcdDatabase
    private lateinit var api: FakeOffApi
    private lateinit var repo: FoodRepository

    private val vegemite = "9300650018945"
    private val vegemiteBody =
        """
        {"status":1,"product":{"product_name":"Vegemite","brands":"Vegemite","product_quantity":380,
         "product_quantity_unit":"g","serving_quantity":5,
         "nutriments":{"energy-kj_100g":836.2,"proteins_100g":25.4,"carbohydrates_100g":19.9,"fat_100g":0.1}}}
        """

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        appDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        afcdDb = Room.inMemoryDatabaseBuilder(context, AfcdDatabase::class.java).allowMainThreadQueries().build()
        api = FakeOffApi()
        repo = FoodRepository(appDb.foodDao(), afcdDb.afcdDao(), api)
    }

    @After
    fun tearDown() {
        appDb.close()
        afcdDb.close()
    }

    @Test
    fun `a barcode in my foods is found without going online`() = runTest {
        val id = appDb.foodDao().insert(
            FoodEntity(name = "My bread", barcode = vegemite, energyKj = 1000.0, protein = 9.0, carbs = 40.0, fat = 3.0, createdAt = 1),
        )
        api.offline = true
        assertEquals(BarcodeLookup.Found(id), repo.lookupBarcode(vegemite))
        assertEquals(0, api.productCalls)
    }

    @Test
    fun `a product found online is saved unverified with its servings`() = runTest {
        api.products[vegemite] = vegemiteBody
        val found = repo.lookupBarcode(vegemite, now = 5) as BarcodeLookup.Found

        val food = appDb.foodDao().getById(found.foodId)!!
        assertEquals("Vegemite", food.name)
        assertEquals(vegemite, food.barcode)
        assertEquals(FoodSource.OFF, food.source)
        assertEquals(false, food.verified)
        assertEquals(836.2, food.energyKj, 1e-9)
        assertEquals(25.4, food.protein, 1e-9)
        assertNull(food.lastUsedAt)
        assertEquals(
            listOf("1 serving" to 5.0, "Whole pack" to 380.0),
            appDb.foodDao().servingsFor(food.id).map { it.label to it.grams },
        )
    }

    @Test
    fun `the second scan of a product is answered locally`() = runTest {
        api.products[vegemite] = vegemiteBody
        val first = repo.lookupBarcode(vegemite)
        api.offline = true
        assertEquals(first, repo.lookupBarcode(vegemite))
        assertEquals(1, api.productCalls)
    }

    @Test
    fun `an unknown barcode is not found`() = runTest {
        assertEquals(BarcodeLookup.NotFound(vegemite), repo.lookupBarcode(vegemite))

        // Invalid codes come back as 200 with status 0 rather than 404.
        api.products["96385074"] = """{"code":"96385074","status":0,"status_verbose":"no code or invalid code"}"""
        assertEquals(BarcodeLookup.NotFound("96385074"), repo.lookupBarcode("96385074"))
    }

    @Test
    fun `a listing without nutrition is incomplete and saves nothing`() = runTest {
        api.products[vegemite] = """{"status":1,"product":{"product_name":"Mystery","brands":"Acme","nutriments":{}}}"""
        assertEquals(BarcodeLookup.Incomplete(vegemite, "Mystery", "Acme"), repo.lookupBarcode(vegemite))
        assertNull(appDb.foodDao().getByBarcode(vegemite))
    }

    @Test
    fun `no connection is reported as unreachable`() = runTest {
        api.offline = true
        assertEquals(BarcodeLookup.Unreachable(vegemite), repo.lookupBarcode(vegemite))
    }

    @Test
    fun `a food I have checked wins over an unchecked one with the same barcode`() = runTest {
        api.products[vegemite] = vegemiteBody
        repo.lookupBarcode(vegemite)
        val mine = appDb.foodDao().insert(
            FoodEntity(name = "Vegemite (label)", barcode = vegemite, verified = true, energyKj = 798.0, protein = 25.9, carbs = 11.0, fat = 0.9, createdAt = 2),
        )
        assertEquals(BarcodeLookup.Found(mine), repo.lookupBarcode(vegemite))
    }

    @Test
    fun `online search tries Australian products first, then everywhere`() = runTest {
        val hit = """{"hits":[{"code":"$vegemite","product_name":"Vegemite","nutriments":{"energy-kj_100g":836.2}}]}"""
        api.searches["vegemite ${OpenFoodFacts.AUSTRALIA_FILTER}"] = hit
        assertEquals(listOf(vegemite), repo.searchOnline("Vegemite!")!!.map { it.barcode })
        assertEquals(1, api.queries.size)

        api.queries.clear()
        api.searches["tim tam"] = hit
        assertEquals(listOf(vegemite), repo.searchOnline("tim tam")!!.map { it.barcode })
        assertEquals(listOf("tim tam ${OpenFoodFacts.AUSTRALIA_FILTER}", "tim tam"), api.queries)
    }

    @Test
    fun `online search reports failure as null and skips blank queries`() = runTest {
        assertTrue(repo.searchOnline("  ")!!.isEmpty())
        assertTrue(api.queries.isEmpty())
        api.offline = true
        assertNull(repo.searchOnline("vegemite"))
    }

    @Test
    fun `picking the same online product twice keeps one food`() = runTest {
        api.products[vegemite] = vegemiteBody
        val product = (OffMapper.parse(vegemite, kotlinx.serialization.json.Json.parseToJsonElement(
            """{"product_name":"Vegemite","nutriments":{"energy-kj_100g":836.2}}""",
        ) as kotlinx.serialization.json.JsonObject) as OffParse.Complete).product
        val id = repo.importOff(product, now = 1)
        assertEquals(id, repo.importOff(product, now = 2))
    }
}
