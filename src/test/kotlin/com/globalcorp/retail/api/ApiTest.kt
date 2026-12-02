package com.globalcorp.retail.api

import com.globalcorp.retail.domain.RetailService
import com.globalcorp.retail.TEST_TODAY
import com.globalcorp.retail.storage.MemoryRepository
import com.globalcorp.retail.testGenerator
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HTTP tests in memory mode. JSON assertions pin the contract the UI relies on. */
class ApiTest {

    private fun api(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { retailApi(RetailService(MemoryRepository(), testGenerator()), "memory") }
        block()
    }

    private suspend fun HttpResponse.json(): JsonElement = Json.parseToJsonElement(bodyAsText())

    private suspend fun HttpClient.postJson(path: String, body: String) = post(path) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    @Test
    fun `lists products with contract fields and numeric prices`() = api {
        val response = client.get("/api/v1/products")
        assertEquals(HttpStatusCode.OK, response.status)
        val products = response.json().jsonArray
        assertEquals(12, products.size)
        assertEquals(
            Json.parseToJsonElement("""{"sku":"GC-1001","name":"Noise-Cancelling Headphones","category":"Electronics","icon":"headphones","price":249.99}"""),
            products.first(),
        )
        assertFalse(products.first().jsonObject.getValue("price").jsonPrimitive.isString)
    }

    @Test
    fun `lists orders with contract fields, ISO dates and numeric money`() = api {
        val order = client.get("/api/v1/users/api-user/orders").json().jsonArray.first().jsonObject
        assertEquals(setOf("id", "orderNumber", "placedDate", "status", "items", "total", "shippingAddress"), order.keys)
        assertTrue(Regex("\\d{4}-\\d{2}-\\d{2}").matches(order.getValue("placedDate").jsonPrimitive.content))
        assertFalse(order.getValue("total").jsonPrimitive.isString)
        assertEquals(setOf("sku", "name", "quantity", "unitPrice"), order.getValue("items").jsonArray.first().jsonObject.keys)
    }

    @Test
    fun `returns one order, and 404 problem+json for unknown ids`() = api {
        val id = client.get("/api/v1/users/api-user/orders").json().jsonArray.first().jsonObject.getValue("id").jsonPrimitive.content
        assertEquals(id, client.get("/api/v1/users/api-user/orders/$id").json().jsonObject.getValue("id").jsonPrimitive.content)

        val missing = client.get("/api/v1/users/api-user/orders/nope")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertEquals("application/problem+json", missing.contentType()?.withoutParameters().toString())
        assertEquals("Order not found", missing.json().jsonObject.getValue("title").jsonPrimitive.content)
    }

    @Test
    fun `places an order end to end`() = api {
        val response = client.postJson("/api/v1/users/buyer/orders", """{"items":[{"sku":"GC-2002","quantity":2}]}""")
        assertEquals(HttpStatusCode.OK, response.status)
        val result = response.json().jsonObject
        assertTrue(result.getValue("success").jsonPrimitive.boolean)
        val order = result.getValue("order").jsonObject
        assertEquals(108.0, order.getValue("total").jsonPrimitive.content.toDouble())

        val latest = client.get("/api/v1/users/buyer/orders").json().jsonArray.first().jsonObject
        assertEquals(order.getValue("orderNumber"), latest.getValue("orderNumber"))
    }

    @Test
    fun `serves the profile with the contract shape`() = api {
        val response = client.get("/api/v1/users/profile-user/profile")
        assertEquals(HttpStatusCode.OK, response.status)
        val profile = response.json().jsonObject
        assertEquals(listOf("shippingAddress", "card"), profile.keys.toList())
        assertEquals(
            listOf("fullName", "line1", "line2", "city", "state", "postalCode", "country"),
            profile.getValue("shippingAddress").jsonObject.keys.toList(),
        )
        val card = profile.getValue("card").jsonObject
        assertEquals(listOf("brand", "last4", "expMonth", "expYear", "holderName"), card.keys.toList())
        assertTrue(Regex("\\d{4}").matches(card.getValue("last4").jsonPrimitive.content))
        assertFalse(card.getValue("last4").jsonPrimitive.content.length > 4)
        assertTrue(card.getValue("expYear").jsonPrimitive.content.toInt() > TEST_TODAY.year)
        assertTrue(profile.getValue("shippingAddress").jsonObject.getValue("line2").jsonPrimitive.isString)
    }

    @Test
    fun `gives the same profile on every request and ships history to it`() = api {
        val first = client.get("/api/v1/users/profile-user/profile").bodyAsText()
        assertEquals(first, client.get("/api/v1/users/PROFILE-USER/profile").bodyAsText())
        val address = Json.parseToJsonElement(first).jsonObject.getValue("shippingAddress")
        val orders = client.get("/api/v1/users/profile-user/orders").json().jsonArray
        assertTrue(orders.all { it.jsonObject.getValue("shippingAddress") == address })
    }

    @Test
    fun `rejects an invalid username on the profile`() = api {
        assertEquals(HttpStatusCode.BadRequest, client.get("/api/v1/users/semi;colon/profile").status)
    }

    @Test
    fun `ships a new order to the profile address when none is given`() = api {
        val address = client.get("/api/v1/users/shipper/profile").json().jsonObject.getValue("shippingAddress")
        val order = client.postJson("/api/v1/users/shipper/orders", """{"items":[{"sku":"GC-2002","quantity":1}]}""")
            .json().jsonObject.getValue("order").jsonObject
        assertEquals(address, order.getValue("shippingAddress"))
    }

    @Test
    fun `ships a new order to the address in the request`() = api {
        val body = """{"items":[{"sku":"GC-2002","quantity":1}],"shippingAddress":{"fullName":" Ada Lovelace ","line1":"1 Main St","city":"London","state":"LN","postalCode":"N1 9GU","country":"GB"}}"""
        val order = client.postJson("/api/v1/users/shipper/orders", body).json().jsonObject.getValue("order").jsonObject
        assertEquals(
            Json.parseToJsonElement("""{"fullName":"Ada Lovelace","line1":"1 Main St","line2":"","city":"London","state":"LN","postalCode":"N1 9GU","country":"GB"}"""),
            order.getValue("shippingAddress"),
        )
        val stored = client.get("/api/v1/users/shipper/orders/${order.getValue("id").jsonPrimitive.content}").json().jsonObject
        assertEquals(order.getValue("shippingAddress"), stored.getValue("shippingAddress"))
    }

    @Test
    fun `answers an incomplete shipping address with 200 and success false`() = api {
        val body = """{"items":[{"sku":"GC-2002","quantity":1}],"shippingAddress":{"fullName":"","line1":"1 Main St","city":"London","state":"LN","postalCode":"N1 9GU","country":"GB"}}"""
        val response = client.postJson("/api/v1/users/shipper/orders", body)
        assertEquals(HttpStatusCode.OK, response.status)
        val result = response.json().jsonObject
        assertFalse(result.getValue("success").jsonPrimitive.boolean)
        assertEquals("Enter a complete shipping address.", result.getValue("message").jsonPrimitive.content)
    }

    @ParameterizedTest(name = "answers [{0}] with 200 and success false")
    @ValueSource(strings = ["", "not json", "[]", """{"items":"x"}""", """{"items":[{"sku":"NOPE","quantity":1}]}"""])
    fun `answers bad bodies with 200 and success false`(body: String) = api {
        val response = client.postJson("/api/v1/users/buyer/orders", body)
        assertEquals(HttpStatusCode.OK, response.status)
        val result = response.json().jsonObject
        assertFalse(result.getValue("success").jsonPrimitive.boolean)
        assertEquals(JsonPrimitive(null as String?), result["order"]) // present and null, per the contract
    }

    @Test
    fun `treats usernames case-insensitively and allows dots`() = api {
        val upper = client.get("/api/v1/users/CaseUser/orders").bodyAsText()
        assertEquals(upper, client.get("/api/v1/users/caseuser/orders").bodyAsText())
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/users/first.last/orders").status)
    }

    @ParameterizedTest(name = "rejects the username {0}")
    @ValueSource(strings = ["bad%20name", "semi;colon", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"])
    fun `rejects invalid usernames as problem+json`(name: String) = api {
        val response = client.get("/api/v1/users/$name/orders")
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("application/problem+json", response.contentType()?.withoutParameters().toString())
    }

    @Test
    fun `reports health and storage`() = api {
        assertEquals(HttpStatusCode.OK, client.get("/health/live").status)
        assertEquals(HttpStatusCode.OK, client.get("/health/ready").status)
        assertEquals(Json.parseToJsonElement("""{"service":"globalcorp-retail","storage":"memory"}"""), client.get("/").json())
    }

    @Test
    fun `reports not ready when storage is not ready`() = testApplication {
        val down = object : com.globalcorp.retail.storage.RetailRepository by MemoryRepository() {
            override fun ready() = false
        }
        application { retailApi(RetailService(down, testGenerator()), "db") }
        val response = client.get("/health/ready")
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("Unhealthy", response.json().jsonObject.getValue("status").jsonPrimitive.content)
    }

    @Test
    fun `lists orders as a JSON array`() = api {
        assertTrue(client.get("/api/v1/users/x/orders").json() is JsonArray)
    }
}
