package com.globalcorp.retail.domain

import com.globalcorp.retail.TEST_TODAY
import com.globalcorp.retail.storage.MemoryRepository
import com.globalcorp.retail.testGenerator
import kotlinx.serialization.json.Json
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RetailServiceTest {
    private val service = RetailService(MemoryRepository(), testGenerator())

    private fun place(json: String) = service.placeOrder("jdoe", Json.parseToJsonElement(json))

    @Test
    fun `places an order, totals it from catalog prices and lists it first`() {
        val result = place("""{"items":[{"sku":"GC-1002","quantity":2},{"sku":"GC-4001","quantity":1}]}""")

        assertTrue(result.success)
        val order = result.order!!
        assertEquals("Order ${order.orderNumber} placed.", result.message)
        assertEquals(OrderStatus.PROCESSING, order.status)
        assertEquals(TEST_TODAY, order.placedDate)
        assertEquals(BigDecimal("118.73"), order.total)
        assertEquals(order, service.orders("jdoe").first())
    }

    @Test
    fun `merges repeated lines for the same sku`() {
        val order = place("""{"items":[{"sku":"GC-1002","quantity":1},{"sku":"GC-1002","quantity":2}]}""").order!!
        assertEquals(listOf("GC-1002" to 3), order.items.map { it.sku to it.quantity })
    }

    @Test
    fun `keeps order numbers unique for a customer`() {
        repeat(25) { place("""{"items":[{"sku":"GC-1002","quantity":1}]}""") }
        val numbers = service.orders("jdoe").map { it.orderNumber }
        assertEquals(numbers.size, numbers.distinct().size)
    }

    @Test
    fun `treats a body that is not JSON as an empty cart`() {
        val result = service.placeOrder("jdoe", null)
        assertEquals(OrderResult.fail(RetailService.EMPTY_CART), result)
    }

    @ParameterizedTest(name = "rejects {0}")
    @MethodSource("badCarts")
    fun `rejects bad carts with a friendly message`(json: String, message: String) {
        assertEquals(OrderResult(false, message, null), place(json))
    }

    @Test
    fun `finds an order by id and returns null for unknown ids`() {
        val order = service.orders("jdoe").first()
        assertEquals(order, service.order("jdoe", order.id))
        assertNull(service.order("jdoe", "missing"))
    }

    @Test
    fun `keeps an existing customer's orders across requests`() {
        val placed = place("""{"items":[{"sku":"GC-3002","quantity":1}]}""").order!!
        assertEquals(placed.id, service.orders("jdoe").first().id)
    }

    @ParameterizedTest(name = "normalizes \"{0}\"")
    @MethodSource("usernames")
    fun `normalizes usernames`(raw: String?, expected: String?) {
        assertEquals(expected, RetailService.normalizeUsername(raw))
    }

    companion object {
        private const val EMPTY = RetailService.EMPTY_CART
        private const val UNAVAILABLE = RetailService.UNAVAILABLE
        private fun line(quantity: String, sku: String = "\"GC-1002\"") = """{"items":[{"sku":$sku,"quantity":$quantity}]}"""

        @JvmStatic
        fun badCarts() = listOf(
            Arguments.of("null", EMPTY),
            Arguments.of("{}", EMPTY),
            Arguments.of("""{"items":[]}""", EMPTY),
            Arguments.of("""{"items":"GC-1002"}""", EMPTY),
            Arguments.of("[1,2]", EMPTY),
            Arguments.of(line("1", sku = "\"NOPE\""), UNAVAILABLE),
            Arguments.of(line("1", sku = "1002"), UNAVAILABLE),
            Arguments.of(line("0"), UNAVAILABLE),
            Arguments.of(line("100"), UNAVAILABLE),
            Arguments.of(line("\"2\""), UNAVAILABLE),
            Arguments.of(line("1.5"), UNAVAILABLE),
            Arguments.of(line("true"), UNAVAILABLE),
            Arguments.of(line("null"), UNAVAILABLE),
            Arguments.of("""{"items":[{"sku":"GC-1002","quantity":60},{"sku":"GC-1002","quantity":60}]}""", UNAVAILABLE),
            Arguments.of("""{"items":["GC-1002"]}""", UNAVAILABLE),
            Arguments.of(
                """{"items":[${List(21) { """{"sku":"GC-1002","quantity":1}""" }.joinToString(",")}]}""",
                "Orders are limited to 20 different items.",
            ),
        )

        @JvmStatic
        fun usernames() = listOf(
            Arguments.of("JDoe", "jdoe"),
            Arguments.of("  a.b_c@d-e ", "a.b_c@d-e"),
            Arguments.of("bad name", null),
            Arguments.of("", null),
            Arguments.of(null, null),
            Arguments.of("semi;colon", null),
            Arguments.of("a".repeat(64), "a".repeat(64)),
            Arguments.of("a".repeat(65), null),
        )
    }
}
