package com.globalcorp.retail.storage

import com.globalcorp.retail.TEST_TODAY
import com.globalcorp.retail.domain.Catalog
import com.globalcorp.retail.domain.OrderItem
import com.globalcorp.retail.testGenerator
import java.math.BigDecimal
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MemoryRepositoryTest {
    private val repo = MemoryRepository()
    private val generator = testGenerator()
    private val items = listOf(OrderItem("GC-1002", "4K Streaming Stick", 1, BigDecimal("49.99")))

    private fun concurrently(times: Int, action: () -> Unit) {
        val pool = Executors.newFixedThreadPool(16)
        val futures = List(times) { pool.submit(action) }
        futures.forEach { it.get() }
        pool.shutdown()
        pool.awaitTermination(10, TimeUnit.SECONDS)
    }

    @Test
    fun `generates once under concurrent first requests and never regenerates`() {
        concurrently(16) { repo.ensureCustomer("racer", generator) }
        val placed = repo.placeOrder("racer", items, TEST_TODAY)
        concurrently(16) { repo.ensureCustomer("racer", generator) }
        assertEquals(placed.id, repo.orders("racer").first().id)
    }

    @Test
    fun `records concurrent orders with unique numbers`() {
        repo.ensureCustomer("busy", generator)
        val before = repo.orders("busy").size
        concurrently(30) { repo.placeOrder("busy", items, TEST_TODAY) }
        val numbers = repo.orders("busy").map { it.orderNumber }
        assertEquals(before + 30, numbers.size)
        assertEquals(numbers.size, numbers.distinct().size)
    }

    @Test
    fun `lists same-day orders newest first`() {
        repo.ensureCustomer("order", generator)
        val first = repo.placeOrder("order", items, TEST_TODAY)
        val second = repo.placeOrder("order", items, TEST_TODAY)
        assertEquals(listOf(second.id, first.id), repo.orders("order").take(2).map { it.id })
    }

    @Test
    fun `stores exactly what the generator produces`() {
        repo.ensureCustomer("copy", generator)
        assertEquals(generator.generate("copy").orders.reversed(), repo.orders("copy"))
    }

    @Test
    fun `keeps the generated profile and records the address on placed orders`() {
        repo.ensureCustomer("profiled", generator)
        val profile = repo.profile("profiled", generator)
        assertEquals(generator.generate("profiled").profile, profile)
        val placed = repo.placeOrder("profiled", items, TEST_TODAY, profile.shippingAddress)
        assertEquals(profile.shippingAddress, repo.order("profiled", placed.id)!!.shippingAddress)
        concurrently(8) { repo.ensureCustomer("profiled", generator) }
        assertEquals(profile, repo.profile("profiled", generator))
    }

    @Test
    fun `treats reading an unknown customer as a programming error`() {
        assertFailsWith<IllegalStateException> { repo.orders("ghost") }
    }

    @Test
    fun `serves the built-in catalog`() {
        assertEquals(Catalog.products, repo.catalog())
    }
}
