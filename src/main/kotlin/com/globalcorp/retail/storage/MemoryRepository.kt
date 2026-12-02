package com.globalcorp.retail.storage

import com.globalcorp.retail.domain.Address
import com.globalcorp.retail.domain.Catalog
import com.globalcorp.retail.domain.Generator
import com.globalcorp.retail.domain.Order
import com.globalcorp.retail.domain.OrderItem
import com.globalcorp.retail.domain.OrderStatus
import com.globalcorp.retail.domain.Product
import com.globalcorp.retail.domain.Profile
import com.globalcorp.retail.domain.total
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadLocalRandom

/** Process-local storage. Lost on restart, but regenerated identically from the username. */
class MemoryRepository : RetailRepository {

    private class Book(val orders: MutableList<Order>, val profile: Profile)

    private val books = ConcurrentHashMap<String, Book>()

    override fun catalog(): List<Product> = Catalog.products

    override fun ensureCustomer(username: String, generator: Generator) {
        // computeIfAbsent runs the generator once per user, even under concurrent first requests.
        books.computeIfAbsent(username) {
            val customer = generator.generate(it)
            Book(customer.orders.toMutableList(), customer.profile)
        }
    }

    override fun orders(username: String): List<Order> {
        val book = book(username)
        // Reversed insertion order, then a stable sort: newest date first, latest recorded first.
        return synchronized(book) { book.orders.asReversed().sortedByDescending { it.placedDate } }
    }

    override fun order(username: String, orderId: String): Order? {
        val book = book(username)
        return synchronized(book) { book.orders.firstOrNull { it.id == orderId } }
    }

    override fun profile(username: String, generator: Generator): Profile = book(username).profile

    override fun placeOrder(username: String, items: List<OrderItem>, placedDate: LocalDate, shippingAddress: Address?): Order {
        val book = book(username)
        return synchronized(book) {
            val used = book.orders.mapTo(HashSet()) { it.orderNumber }
            val order = Order(
                id = UUID.randomUUID().toString(),
                orderNumber = Generator.orderNumber(ThreadLocalRandom.current(), used),
                placedDate = placedDate,
                status = OrderStatus.PROCESSING,
                items = items.toList(),
                total = items.total(),
                shippingAddress = shippingAddress,
            )
            book.orders += order
            order
        }
    }

    override fun ready() = true

    private fun book(username: String): Book =
        books[username] ?: throw IllegalStateException("Customer \"$username\" has not been ensured")
}
