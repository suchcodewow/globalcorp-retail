package com.globalcorp.retail.storage

import com.globalcorp.retail.domain.Generator
import com.globalcorp.retail.domain.Order
import com.globalcorp.retail.domain.OrderItem
import com.globalcorp.retail.domain.Product
import java.time.LocalDate

/** Storage for the catalog and customers' orders. Implemented in memory and in PostgreSQL. */
interface RetailRepository {
    fun catalog(): List<Product>

    /** Creates the customer with generated history on first sight. Safe under concurrent calls. */
    fun ensureCustomer(username: String, generator: Generator)

    /** Newest first: latest placed date, then most recently recorded. */
    fun orders(username: String): List<Order>

    fun order(username: String, orderId: String): Order?

    fun placeOrder(username: String, items: List<OrderItem>, placedDate: LocalDate): Order

    /** False until the backing store is usable (in db mode: reachable, with the schema applied). */
    fun ready(): Boolean
}
