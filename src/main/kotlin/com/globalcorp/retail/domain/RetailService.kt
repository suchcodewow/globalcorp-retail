package com.globalcorp.retail.domain

import com.globalcorp.retail.storage.RetailRepository
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Business rules. Storage-agnostic: identical in memory and PostgreSQL modes. */
class RetailService(private val repository: RetailRepository, private val generator: Generator) {

    fun catalog(): List<Product> = repository.catalog()

    fun ready(): Boolean = repository.ready()

    fun orders(username: String): List<Order> {
        repository.ensureCustomer(username, generator)
        return repository.orders(username)
    }

    fun order(username: String, orderId: String): Order? {
        repository.ensureCustomer(username, generator)
        return repository.order(username, orderId)
    }

    /**
     * [request] is the raw JSON body, `{"items": [{"sku": ..., "quantity": ...}]}`, or null if it
     * wasn't JSON. Validated here rather than by deserialization, because the contract wants a
     * friendly `success: false` for every bad cart, not a 400.
     */
    fun placeOrder(username: String, request: JsonElement?): OrderResult {
        val lines = (request as? JsonObject)?.get("items") as? JsonArray
        if (lines.isNullOrEmpty()) return OrderResult.fail(EMPTY_CART)
        if (lines.size > MAX_LINES) return OrderResult.fail("Orders are limited to $MAX_LINES different items.")

        val bySku = catalog().associateBy { it.sku }
        val quantities = LinkedHashMap<Product, Int>()
        for (line in lines) {
            val fields = line as? JsonObject
            val sku = (fields?.get("sku") as? JsonPrimitive)?.takeIf { it.isString }?.content
            val product = sku?.let(bySku::get)
            val quantity = (fields?.get("quantity") as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            if (product == null || quantity == null || quantity !in 1..MAX_QUANTITY) return OrderResult.fail(UNAVAILABLE)
            quantities.merge(product, quantity, Int::plus)
        }
        if (quantities.values.any { it > MAX_QUANTITY }) return OrderResult.fail(UNAVAILABLE)

        val items = quantities.map { (product, quantity) -> OrderItem(product.sku, product.name, quantity, product.price) }
        repository.ensureCustomer(username, generator)
        val order = repository.placeOrder(username, items, generator.today())
        return OrderResult(true, "Order ${order.orderNumber} placed.", order)
    }

    companion object {
        const val MAX_LINES = 20
        const val MAX_QUANTITY = 99
        const val EMPTY_CART = "Your cart is empty."
        const val UNAVAILABLE = "One or more items are unavailable."
        private val USERNAME = Regex("[a-z0-9._@-]{1,64}")

        /** Lower-cases and validates a username from the URL; null if invalid. */
        fun normalizeUsername(raw: String?): String? =
            raw?.trim()?.lowercase()?.takeIf(USERNAME::matches)
    }
}
