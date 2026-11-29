@file:UseSerializers(MoneySerializer::class, IsoDateSerializer::class)

package com.globalcorp.retail.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.math.BigDecimal
import java.time.LocalDate

@Serializable
data class Product(
    val sku: String,
    val name: String,
    val category: String,
    val icon: String,
    val price: BigDecimal,
)

@Serializable
data class OrderItem(
    val sku: String,
    val name: String,
    val quantity: Int,
    val unitPrice: BigDecimal,
) {
    val lineTotal: BigDecimal get() = unitPrice * quantity.toBigDecimal()
}

enum class OrderStatus { PROCESSING, SHIPPED, DELIVERED, RETURNED }

@Serializable
data class Order(
    val id: String,
    val orderNumber: String,
    val placedDate: LocalDate,
    val status: OrderStatus,
    val items: List<OrderItem>,
    val total: BigDecimal,
)

/** Business outcome of placing an order. Failures are still HTTP 200 (see the API contract). */
@Serializable
data class OrderResult(val success: Boolean, val message: String, val order: Order?) {
    companion object {
        fun fail(message: String) = OrderResult(false, message, null)
    }
}

/** A newly generated customer; orders are oldest first. */
data class GeneratedCustomer(val orders: List<Order>)

fun List<OrderItem>.total(): BigDecimal = fold(BigDecimal.ZERO) { sum, item -> sum + item.lineTotal }
