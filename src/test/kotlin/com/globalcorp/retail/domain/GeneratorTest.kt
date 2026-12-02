package com.globalcorp.retail.domain

import com.globalcorp.retail.TEST_TODAY
import com.globalcorp.retail.testGenerator
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GeneratorTest {
    private val generator = testGenerator()
    private val users = listOf("a", "b", "c", "d", "e", "f", "g", "h", "jdoe", "zz-top")
    private val allOrders = users.flatMap { generator.generate(it).orders }

    @Test
    fun `always generates the same customer for the same username`() {
        assertEquals(generator.generate("jdoe"), testGenerator().generate("jdoe"))
    }

    @Test
    fun `generates different customers for different usernames`() {
        assertNotEquals(generator.generate("alice"), generator.generate("bob"))
    }

    @Test
    fun `gives every customer 3 to 10 orders within the last year, oldest first`() {
        for (user in users) {
            val dates = generator.generate(user).orders.map { it.placedDate }
            assertTrue(dates.size in 3..10, "$user has ${dates.size} orders")
            assertEquals(dates.sorted(), dates)
            assertTrue(dates.all { !it.isAfter(TEST_TODAY) && !it.isBefore(TEST_TODAY.minusDays(364)) })
        }
    }

    @Test
    fun `uses only catalog items, without duplicate lines, at catalog prices`() {
        for (order in allOrders) {
            assertTrue(order.items.isNotEmpty())
            assertEquals(order.items.size, order.items.map { it.sku }.distinct().size)
            for (item in order.items) {
                val product = Catalog.bySku.getValue(item.sku)
                assertEquals(product.name to product.price, item.name to item.unitPrice)
                assertTrue(item.quantity in 1..2)
            }
        }
    }

    @Test
    fun `totals each order from its lines`() {
        for (order in allOrders) assertEquals(order.items.total(), order.total)
    }

    @Test
    fun `derives status from order age`() {
        for (order in allOrders) {
            val age = ChronoUnit.DAYS.between(order.placedDate, TEST_TODAY)
            val expected = when {
                age < 3 -> setOf(OrderStatus.PROCESSING)
                age < 8 -> setOf(OrderStatus.SHIPPED)
                else -> setOf(OrderStatus.DELIVERED, OrderStatus.RETURNED)
            }
            assertTrue(order.status in expected, "age $age has status ${order.status}")
        }
    }

    @Test
    fun `generates the same profile for the same username and a different one for others`() {
        assertEquals(generator.profile("jdoe"), testGenerator().profile("jdoe"))
        assertEquals(generator.generate("jdoe").profile, generator.profile("jdoe"))
        assertEquals(users.size, users.map { generator.profile(it) }.distinct().size)
    }

    @Test
    fun `generates a complete US address and a card with only the last four digits`() {
        for (user in users) {
            val profile = generator.profile(user)
            val a = profile.shippingAddress
            assertTrue(listOf(a.fullName, a.line1, a.city, a.state).all { it.isNotBlank() })
            assertEquals("US", a.country)
            assertTrue(Regex("\\d{5}").matches(a.postalCode), a.postalCode)
            assertTrue(Regex("(Apt \\d+)?").matches(a.line2), a.line2)

            val c = profile.card
            assertTrue(c.brand in setOf("VISA", "MASTERCARD", "AMEX", "DISCOVER"))
            assertTrue(Regex("\\d{4}").matches(c.last4), c.last4)
            assertTrue(c.expMonth in 1..12)
            assertTrue(c.expYear > TEST_TODAY.year, "card for $user expires in ${c.expYear}")
            assertEquals(a.fullName.uppercase(), c.holderName)
            // The serialized profile can never contain a full card number.
            assertTrue(!Regex("\\d{12,}").containsMatchIn(RetailJson.encodeToString(Profile.serializer(), profile)))
        }
    }

    @Test
    fun `ships every generated order to the profile address`() {
        for (user in users) {
            val customer = generator.generate(user)
            assertTrue(customer.orders.all { it.shippingAddress == customer.profile.shippingAddress })
        }
    }

    @Test
    fun `uses unique UUID-shaped ids and order numbers`() {
        val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        assertTrue(allOrders.all { uuid.matches(it.id) })
        assertEquals(allOrders.size, allOrders.map { it.id }.distinct().size)
        for (user in users) {
            val numbers = generator.generate(user).orders.map { it.orderNumber }
            assertTrue(numbers.all { Regex("GC\\d{8}").matches(it) })
            assertEquals(numbers.size, numbers.distinct().size)
        }
    }
}
