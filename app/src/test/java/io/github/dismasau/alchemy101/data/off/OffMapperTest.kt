package io.github.dismasau.alchemy101.data.off

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OffMapperTest {
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    private fun complete(text: String, barcode: String = "9300650018945") =
        (OffMapper.parse(barcode, json(text)) as OffParse.Complete).product

    @Test
    fun `maps a product lookup to per 100 g values`() {
        val product = complete(
            """
            {"product_name":"Vegemite","product_name_en":"Vegemite","brands":"Vegemite, Bega",
             "quantity":"380g","product_quantity":380,"product_quantity_unit":"g",
             "serving_size":"5g","serving_quantity":5,"serving_quantity_unit":"g",
             "nutriments":{"energy-kj_100g":836.2,"energy-kcal_100g":191,"energy_100g":836,
               "proteins_100g":25.4,"carbohydrates_100g":19.9,"fat_100g":0.1,
               "fiber_100g":7.8,"sugars_100g":2.2,"sodium_100g":0.66,"salt_100g":1.65}}
            """,
        )
        assertEquals("9300650018945", product.barcode)
        assertEquals("Vegemite", product.name)
        assertEquals("Vegemite", product.brand)
        assertEquals(false, product.isLiquid)
        assertEquals(836.2, product.energyKj, 1e-9)
        assertEquals(25.4, product.protein, 1e-9)
        assertEquals(19.9, product.carbs, 1e-9)
        assertEquals(0.1, product.fat, 1e-9)
        assertEquals(7.8, product.fibre!!, 1e-9)
        assertEquals(2.2, product.sugar!!, 1e-9)
        assertEquals(660.0, product.sodiumMg!!, 1e-9)
        assertEquals(listOf(OffServing("1 serving", 5.0), OffServing("Whole pack", 380.0)), product.servings)
    }

    @Test
    fun `calories are converted to kJ when kJ is missing`() {
        val product = complete("""{"product_name":"Bar","nutriments":{"energy-kcal_100g":100}}""")
        assertEquals(418.4, product.energyKj, 1e-9)
        assertEquals(0.0, product.protein, 1e-9)
        assertNull(product.fibre)
        assertTrue(product.servings.isEmpty())
    }

    @Test
    fun `numbers sent as strings are read, and salt stands in for sodium`() {
        val product = complete(
            """
            {"product_name":"Soup","serving_quantity":"250","product_quantity":"500",
             "nutriments":{"energy_100g":"150","proteins_100g":"2,5","salt_100g":"1"}}
            """,
        )
        assertEquals(150.0, product.energyKj, 1e-9)
        assertEquals(2.5, product.protein, 1e-9)
        assertEquals(400.0, product.sodiumMg!!, 1e-9)
        assertEquals(listOf(OffServing("1 serving", 250.0), OffServing("Whole pack", 500.0)), product.servings)
    }

    @Test
    fun `drinks are per 100 ml`() {
        assertTrue(
            complete("""{"product_name":"Milk","product_quantity_unit":"ml","nutriments":{"energy-kj_100g":270}}""").isLiquid,
        )
        assertTrue(complete("""{"product_name":"Milk","quantity":"2 L","nutriments":{"energy-kj_100g":270}}""").isLiquid)
        assertTrue(complete("""{"product_name":"Cola","serving_size":"375ml","nutriments":{"energy-kj_100g":180}}""").isLiquid)
        assertEquals(
            false,
            complete("""{"product_name":"Lollies","quantity":"200 g","nutriments":{"energy-kj_100g":1400}}""").isLiquid,
        )
    }

    @Test
    fun `a single pack is not listed twice`() {
        val product = complete(
            """{"product_name":"Yoghurt","serving_quantity":170,"product_quantity":170,"nutriments":{"energy-kj_100g":380}}""",
        )
        assertEquals(listOf(OffServing("1 serving", 170.0)), product.servings)
    }

    @Test
    fun `a product without energy is incomplete but keeps its name`() {
        val parsed = OffMapper.parse("9300650018945", json("""{"product_name":"Mystery","brands":"Acme","nutriments":{}}"""))
        assertEquals(OffParse.Incomplete("Mystery", "Acme"), parsed)
        assertEquals(OffParse.Incomplete(null, null), OffMapper.parse("1", json("{}")))
    }

    @Test
    fun `a nameless product falls back to its brand, then its barcode`() {
        assertEquals("Acme", complete("""{"brands":"Acme","nutriments":{"energy-kj_100g":10}}""").name)
        assertEquals("Product 93", complete("""{"nutriments":{"energy-kj_100g":10}}""", barcode = "93").name)
    }

    @Test
    fun `search hits keep only loggable products and tidy brand tags`() {
        val hits = OffMapper.parseHits(
            json(
                """
                {"hits":[
                  {"code":"9300650018945","product_name":"Vegemite","brands":["xx:Mondelez International"],
                   "nutriments":{"energy-kj_100g":836.2,"proteins_100g":25.4}},
                  {"code":"111","product_name":"No nutrition","nutriments":{}},
                  {"product_name":"No code","nutriments":{"energy-kj_100g":1}}
                ],"count":3}
                """,
            ),
        )
        assertEquals(listOf("9300650018945"), hits.map { it.barcode })
        assertEquals("Mondelez International", hits.single().brand)
        assertTrue(OffMapper.parseHits(json("{}")).isEmpty())
    }
}
