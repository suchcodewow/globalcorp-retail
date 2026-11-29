package com.globalcorp.retail.domain

import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Random

/**
 * Generates a believable order history from a username. Deterministic: the same username and
 * "today" always produce the same orders (java.util.Random is specified to be stable).
 */
class Generator(
    private val clock: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
    private val catalog: List<Product> = Catalog.products,
) {
    fun today(): LocalDate = clock()

    fun generate(username: String): GeneratedCustomer {
        val rnd = Random(Seeds.forUser(username))
        val today = today()
        val usedNumbers = HashSet<String>()
        val orders = List(3 + rnd.nextInt(8)) {
            val items = mutableListOf<OrderItem>()
            repeat(1 + rnd.nextInt(3)) {
                val product = catalog[rnd.nextInt(catalog.size)]
                if (items.none { it.sku == product.sku }) {
                    items += OrderItem(product.sku, product.name, 1 + rnd.nextInt(2), product.price)
                }
            }
            val age = rnd.nextInt(365)
            val status = when {
                age < 3 -> OrderStatus.PROCESSING
                age < 8 -> OrderStatus.SHIPPED
                rnd.nextInt(12) == 0 -> OrderStatus.RETURNED
                else -> OrderStatus.DELIVERED
            }
            Order(
                id = uuid(rnd),
                orderNumber = orderNumber(rnd, usedNumbers),
                placedDate = today.minusDays(age.toLong()),
                status = status,
                items = items.toList(),
                total = items.total(),
            )
        }
        return GeneratedCustomer(orders.sortedBy { it.placedDate })
    }

    companion object {
        /** "GC" plus 8 digits, unique within [used] (which it updates). */
        fun orderNumber(rnd: Random, used: MutableSet<String>): String {
            while (true) {
                val number = "GC${10_000_000 + rnd.nextInt(89_999_999)}"
                if (used.add(number)) return number
            }
        }

        /** A UUID-formatted id from the seeded RNG, so ids are stable per username. */
        fun uuid(rnd: Random): String {
            val hex = ByteArray(16).also(rnd::nextBytes).joinToString("") { "%02x".format(it) }
            return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
                "${hex.substring(16, 20)}-${hex.substring(20)}"
        }
    }
}
