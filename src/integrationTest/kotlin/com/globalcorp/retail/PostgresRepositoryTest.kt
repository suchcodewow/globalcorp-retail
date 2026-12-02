package com.globalcorp.retail

import com.globalcorp.retail.domain.Address
import com.globalcorp.retail.domain.Catalog
import com.globalcorp.retail.domain.OrderItem
import com.globalcorp.retail.storage.MemoryRepository
import com.globalcorp.retail.storage.PostgresRepository
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostgresRepositoryTest {
    private val repo = PostgresRepository(IntegrationDatabase.dataSource)
    private val generator = testGenerator()
    private val items = listOf(OrderItem("GC-1002", "4K Streaming Stick", 2, BigDecimal("49.99")))

    private fun newUser() = "it-${UUID.randomUUID().toString().take(12)}"

    private fun concurrently(times: Int, action: () -> Unit) {
        val pool = Executors.newFixedThreadPool(times)
        try {
            List(times) { pool.submit(action) }.forEach { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    @Test
    fun `serves exactly the catalog the Liquibase seed inserted, matching the Kotlin catalog`() {
        assertEquals(Catalog.products, repo.catalog())
    }

    @Test
    fun `stores exactly what the generator produces`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        assertEquals(generator.generate(user).orders.sortedBy { it.id }, repo.orders(user).sortedBy { it.id })
    }

    @Test
    fun `orders history the same way as the in-memory store`() {
        val user = newUser()
        val memory = MemoryRepository()
        for (store in listOf(memory, repo)) {
            store.ensureCustomer(user, generator)
            repeat(3) { store.placeOrder(user, items, TEST_TODAY) }
        }
        val strip = { orders: List<com.globalcorp.retail.domain.Order> -> orders.map { Triple(it.placedDate, it.total, it.items.map { i -> i.sku }) } }
        assertEquals(strip(memory.orders(user)), strip(repo.orders(user)))
    }

    @Test
    fun `creates a customer once under concurrent first requests`() {
        val user = newUser()
        concurrently(8) { repo.ensureCustomer(user, generator) }
        assertEquals(generator.generate(user).orders.size, repo.orders(user).size)
    }

    @Test
    fun `persists placed orders with items, newest first`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        val placed = repo.placeOrder(user, items, TEST_TODAY)
        assertEquals(placed, repo.orders(user).first())
        assertEquals(placed, repo.order(user, placed.id))
    }

    @Test
    fun `records concurrent orders with unique numbers`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        val before = repo.orders(user).size
        concurrently(20) { repo.placeOrder(user, items, TEST_TODAY) }
        val numbers = repo.orders(user).map { it.orderNumber }
        assertEquals(before + 20, numbers.size)
        assertEquals(numbers.size, numbers.distinct().size)
    }

    @ParameterizedTest(name = "returns null for the order id [{0}]")
    @ValueSource(strings = ["missing", "", "'; DROP TABLE orders; --", "6f1c3c1e-0000-4000-8000-000000000000"])
    fun `returns null for unknown or malformed ids`(badId: String) {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        assertNull(repo.order(user, badId))
    }

    @Test
    fun `never returns another customer's order`() {
        val owner = newUser()
        val intruder = newUser()
        listOf(owner, intruder).forEach { repo.ensureCustomer(it, generator) }
        assertNull(repo.order(intruder, repo.orders(owner).first().id))
    }

    @Test
    fun `keeps historic prices when the catalog price changes`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        val placed = repo.placeOrder(user, items, TEST_TODAY)
        try {
            IntegrationDatabase.execute("UPDATE products SET price = 59.99 WHERE sku = 'GC-1002'")
            assertEquals(BigDecimal("49.99"), repo.order(user, placed.id)!!.items.first().unitPrice)
        } finally {
            IntegrationDatabase.execute("UPDATE products SET price = 49.99 WHERE sku = 'GC-1002'")
        }
    }

    @Test
    fun `keeps order history readable after a product is removed from the catalog`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        val placed = repo.placeOrder(user, listOf(OrderItem("GC-4001", "Hardcover Notebook 3-Pack", 1, BigDecimal("18.75"))), TEST_TODAY)
        IntegrationDatabase.dataSource.connection.use { conn ->
            conn.autoCommit = false
            try {
                // Must not be blocked by order history (order_items.sku has no foreign key).
                conn.createStatement().use { it.execute("DELETE FROM products WHERE sku = 'GC-4001'") }
                assertEquals("Hardcover Notebook 3-Pack", repo.order(user, placed.id)!!.items.first().name)
            } finally {
                conn.rollback() // restore the catalog for other tests
                conn.autoCommit = true
            }
        }
    }

    @Test
    fun `stores the generated profile and returns it every time`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        assertEquals(generator.profile(user), repo.profile(user, generator))
        assertEquals(generator.profile(user), repo.profile(user, generator))
    }

    @Test
    fun `generates a profile lazily for a customer created before profiles existed`() {
        val user = newUser()
        IntegrationDatabase.execute("INSERT INTO customers (username) VALUES ('$user')")
        concurrently(4) { assertEquals(generator.profile(user), repo.profile(user, generator)) }
    }

    @Test
    fun `records the shipping address on a placed order and reads legacy rows as null`() {
        val user = newUser()
        repo.ensureCustomer(user, generator)
        val address = Address("Ada Lovelace", "1 Main St", "", "Austin", "TX", "73301", "US")
        val placed = repo.placeOrder(user, items, TEST_TODAY, address)
        assertEquals(address, repo.order(user, placed.id)!!.shippingAddress)

        val legacy = repo.placeOrder(user, items, TEST_TODAY)
        assertNull(repo.order(user, legacy.id)!!.shippingAddress)
    }

    @Test
    fun `is ready when the schema is applied`() {
        assertTrue(repo.ready())
    }
}
