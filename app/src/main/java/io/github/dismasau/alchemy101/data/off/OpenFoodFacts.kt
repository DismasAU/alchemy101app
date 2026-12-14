package io.github.dismasau.alchemy101.data.off

import io.github.dismasau.alchemy101.BuildConfig
import io.github.dismasau.alchemy101.domain.NutritionMath
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

/**
 * Open Food Facts, read-only. Responses are taken as loose JSON because the database is
 * crowd-sourced: numbers arrive as numbers or strings, and any field can be missing.
 */
interface OffApi {
    @GET("api/v2/product/{barcode}")
    suspend fun product(@Path("barcode") barcode: String, @Query("fields") fields: String): Response<JsonObject>

    @GET
    suspend fun search(
        @Url url: String,
        @Query("q") query: String,
        @Query("page_size") pageSize: Int,
        @Query("fields") fields: String,
    ): JsonObject
}

object OpenFoodFacts {
    const val BASE_URL = "https://world.openfoodfacts.org/"
    const val SEARCH_URL = "https://search.openfoodfacts.org/search"

    /** Open Food Facts asks every app to identify itself. No personal details are sent. */
    val USER_AGENT = "Alchemy101/${BuildConfig.VERSION_NAME} (Android; personal app)"

    const val FIELDS = "code,product_name,product_name_en,generic_name,brands,quantity," +
        "product_quantity,product_quantity_unit,serving_size,serving_quantity," +
        "serving_quantity_unit,nutriments"

    /** Narrows a text search to products sold in Australia. */
    const val AUSTRALIA_FILTER = "countries:\"en:australia\""
}

data class OffServing(val label: String, val grams: Double)

/** A product with enough nutrition data to log. Nutrients are per 100 g or 100 ml. */
data class OffProduct(
    val barcode: String,
    val name: String,
    val brand: String?,
    val isLiquid: Boolean,
    val energyKj: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fibre: Double?,
    val sugar: Double?,
    val sodiumMg: Double?,
    val servings: List<OffServing>,
)

sealed interface OffParse {
    data class Complete(val product: OffProduct) : OffParse

    /** Listed, but without energy per 100 g: the label has to be typed in. */
    data class Incomplete(val name: String?, val brand: String?) : OffParse
}

object OffMapper {
    fun parse(barcode: String, product: JsonObject): OffParse {
        val name = sequenceOf("product_name_en", "product_name", "generic_name")
            .mapNotNull { product.text(it) }
            .firstOrNull()
        val brand = brand(product["brands"])
        val nutriments = product["nutriments"] as? JsonObject ?: JsonObject(emptyMap())

        // Labels here print kJ, so prefer it; fall back to calories, then to the combined
        // field, which Open Food Facts normalises to kJ.
        val energyKj = nutriments.number("energy-kj_100g")
            ?: nutriments.number("energy-kcal_100g")?.let(NutritionMath::kcalToKj)
            ?: nutriments.number("energy_100g")
            ?: return OffParse.Incomplete(name, brand)

        val isLiquid = isLiquid(product)
        return OffParse.Complete(
            OffProduct(
                barcode = barcode,
                name = name ?: brand ?: "Product $barcode",
                brand = brand,
                isLiquid = isLiquid,
                energyKj = energyKj,
                protein = nutriments.number("proteins_100g") ?: 0.0,
                carbs = nutriments.number("carbohydrates_100g") ?: 0.0,
                fat = nutriments.number("fat_100g") ?: 0.0,
                fibre = nutriments.number("fiber_100g"),
                sugar = nutriments.number("sugars_100g"),
                // Sodium is listed in grams; salt is 2.5 times sodium.
                sodiumMg = nutriments.number("sodium_100g")?.let { it * 1000 }
                    ?: nutriments.number("salt_100g")?.let { it / 2.5 * 1000 },
                servings = servings(product),
            ),
        )
    }

    /** Search hits that can be logged as they are; the rest are dropped. */
    fun parseHits(response: JsonObject): List<OffProduct> =
        (response["hits"] as? JsonArray).orEmpty().mapNotNull { hit ->
            val product = hit as? JsonObject ?: return@mapNotNull null
            val code = product.text("code") ?: return@mapNotNull null
            (parse(code, product) as? OffParse.Complete)?.product
        }

    private fun servings(product: JsonObject): List<OffServing> {
        val serving = product.number("serving_quantity")?.takeIf { it > 0 }
        val pack = product.number("product_quantity")?.takeIf { it > 0 && it != serving }
        return listOfNotNull(
            serving?.let { OffServing("1 serving", it) },
            pack?.let { OffServing("Whole pack", it) },
        )
    }

    private fun isLiquid(product: JsonObject): Boolean {
        val units = listOfNotNull(product.text("product_quantity_unit"), product.text("serving_quantity_unit"))
        if (units.isNotEmpty()) return units.any { it.lowercase() in LIQUID_UNITS }
        return listOfNotNull(product.text("quantity"), product.text("serving_size")).any { LIQUID_AMOUNT.containsMatchIn(it) }
    }

    /** Brands come as "Coles, Other" from product lookups and ["xx:Coles"] from search. */
    private fun brand(element: JsonElement?): String? {
        val first = when (element) {
            is JsonArray -> (element.firstOrNull() as? JsonPrimitive)?.content
            is JsonPrimitive -> element.content.substringBefore(',')
            else -> null
        }
        return first?.replace(LANGUAGE_PREFIX, "")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    private fun JsonObject.number(key: String): Double? =
        text(key)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

    private val LIQUID_UNITS = setOf("ml", "l", "cl", "dl")
    private val LIQUID_AMOUNT = Regex("""\d\s*(ml|cl|dl|l|litres?|liters?)\b""", RegexOption.IGNORE_CASE)
    private val LANGUAGE_PREFIX = Regex("""^[a-z]{2}:""")
}
