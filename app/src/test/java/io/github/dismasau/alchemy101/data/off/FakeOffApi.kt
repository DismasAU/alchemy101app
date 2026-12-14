package io.github.dismasau.alchemy101.data.off

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response
import java.io.IOException

/** Stands in for Open Food Facts, so tests never touch the network. */
class FakeOffApi : OffApi {
    /** Raw response bodies by barcode; a missing barcode answers 404 as the real API does. */
    val products = mutableMapOf<String, String>()

    /** Raw search responses by query text. */
    val searches = mutableMapOf<String, String>()
    val queries = mutableListOf<String>()
    var offline = false
    var productCalls = 0

    override suspend fun product(barcode: String, fields: String): Response<JsonObject> {
        productCalls++
        if (offline) throw IOException("offline")
        val body = products[barcode]
            ?: return Response.error(404, """{"status":0}""".toResponseBody(null))
        return Response.success(Json.parseToJsonElement(body) as JsonObject)
    }

    override suspend fun search(url: String, query: String, pageSize: Int, fields: String): JsonObject {
        queries += query
        if (offline) throw IOException("offline")
        return Json.parseToJsonElement(searches[query] ?: """{"hits":[]}""") as JsonObject
    }
}
