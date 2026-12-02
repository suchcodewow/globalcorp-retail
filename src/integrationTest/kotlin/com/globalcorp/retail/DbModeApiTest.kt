package com.globalcorp.retail

import com.globalcorp.retail.api.retailApi
import com.globalcorp.retail.domain.RetailService
import com.globalcorp.retail.storage.PostgresRepository
import com.globalcorp.retail.storage.StorageMode
import com.globalcorp.retail.storage.StorageSettings
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DbModeApiTest {
    @Test
    fun `serves the contract from PostgreSQL`() = testApplication {
        application { retailApi(RetailService(PostgresRepository(IntegrationDatabase.dataSource), testGenerator()), "db") }

        assertEquals("db", Json.parseToJsonElement(client.get("/").bodyAsText()).jsonObject.getValue("storage").jsonPrimitive.content)
        assertEquals(HttpStatusCode.OK, client.get("/health/ready").status)
        assertEquals(12, Json.parseToJsonElement(client.get("/api/v1/products").bodyAsText()).jsonArray.size)

        val placed = client.post("/api/v1/users/db-api-user/orders") {
            contentType(ContentType.Application.Json)
            setBody("""{"items":[{"sku":"GC-3002","quantity":3}]}""")
        }.bodyAsText().let { Json.parseToJsonElement(it).jsonObject }
        assertTrue(placed.getValue("success").jsonPrimitive.boolean, placed.toString())
        val id = placed.getValue("order").jsonObject.getValue("id").jsonPrimitive.content
        val order = Json.parseToJsonElement(client.get("/api/v1/users/db-api-user/orders/$id").bodyAsText()).jsonObject
        assertEquals(96.0, order.getValue("total").jsonPrimitive.content.toDouble())

        val profile = Json.parseToJsonElement(client.get("/api/v1/users/db-api-user/profile").bodyAsText()).jsonObject
        assertEquals(profile.getValue("shippingAddress"), order.getValue("shippingAddress"))
        assertEquals(4, profile.getValue("card").jsonObject.getValue("last4").jsonPrimitive.content.length)
    }

    @Test
    fun `is not ready when PostgreSQL is unreachable`() = testApplication {
        // Port 9 (discard) has nothing listening: the pool starts anyway and readiness says 503.
        val unreachable = StorageSettings(StorageMode.DB, "jdbc:postgresql://127.0.0.1:9/retail", "retail", "x").createDataSource()
        unreachable.use { ds ->
            application { retailApi(RetailService(PostgresRepository(ds), testGenerator()), "db") }
            assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/health/ready").status)
        }
    }
}
