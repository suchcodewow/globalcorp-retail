package com.globalcorp.retail.domain

import com.globalcorp.retail.storage.RetailRepository
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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

    fun profile(username: String): Profile {
        repository.ensureCustomer(username, generator)
        return repository.profile(username, generator)
    }

    /**
     * [request] is the raw JSON body, `{"items": [{"sku": ..., "quantity": ...}]}`, or null if it
     * wasn't JSON. Validated here rather than by deserialization, because the contract wants a
     * friendly `success: false` for every bad cart, not a 400.
     */
    fun placeOrder(username: String, request: JsonElement?): OrderResult {
        val body = request as? JsonObject
        val lines = body?.get("items") as? JsonArray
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
        // An absent or null shippingAddress means "ship to the address on file".
        val given = when (val raw = body["shippingAddress"]) {
            null, JsonNull -> null
            else -> parseAddress(raw) ?: return OrderResult.fail(ADDRESS_INCOMPLETE)
        }
        repository.ensureCustomer(username, generator)
        val shipTo = given ?: repository.profile(username, generator).shippingAddress
        val order = repository.placeOrder(username, items, generator.today(), shipTo)
        return OrderResult(true, "Order ${order.orderNumber} placed.", order)
    }

    /** A trimmed, valid address, or null if any required field is missing, too long or not text. */
    private fun parseAddress(raw: JsonElement): Address? {
        val fields = raw as? JsonObject ?: return null
        fun text(name: String): String? {
            val value = fields[name]
            if (value == null || value is JsonNull) return ""
            return (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        }
        val address = Address(
            fullName = text("fullName") ?: return null,
            line1 = text("line1") ?: return null,
            line2 = text("line2") ?: return null,
            city = text("city") ?: return null,
            state = text("state") ?: return null,
            postalCode = text("postalCode") ?: return null,
            country = text("country") ?: return null,
        )
        val required = listOf(address.fullName, address.line1, address.city, address.state, address.postalCode, address.country)
        val all = required + address.line2
        return address.takeIf {
            required.none(String::isBlank) && all.none { it.length > MAX_FIELD } && it.postalCode.length in 3..10
        }
    }

    companion object {
        const val MAX_FIELD = 100
        const val ADDRESS_INCOMPLETE = "Enter a complete shipping address."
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
