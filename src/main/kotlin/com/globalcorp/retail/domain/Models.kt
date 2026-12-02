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

/** A shipping address. [line2] is an empty string, never null, when there is none. */
@Serializable
data class Address(
    val fullName: String,
    val line1: String,
    val line2: String = "",
    val city: String,
    val state: String,
    val postalCode: String,
    val country: String,
)

/** A fake card on file. Only the last four digits exist anywhere; there is no full card number. */
@Serializable
data class PaymentCard(
    val brand: String,
    val last4: String,
    val expMonth: Int,
    val expYear: Int,
    val holderName: String,
)

@Serializable
data class Profile(val shippingAddress: Address, val card: PaymentCard)

@Serializable
data class Order(
    val id: String,
    val orderNumber: String,
    val placedDate: LocalDate,
    val status: OrderStatus,
    val items: List<OrderItem>,
    val total: BigDecimal,
    /** Where the order ships. Null only for rows created before shipping addresses existed. */
    val shippingAddress: Address? = null,
)

/** Business outcome of placing an order. Failures are still HTTP 200 (see the API contract). */
@Serializable
data class OrderResult(val success: Boolean, val message: String, val order: Order?) {
    companion object {
        fun fail(message: String) = OrderResult(false, message, null)
    }
}

/** A newly generated customer; orders are oldest first and ship to the profile address. */
data class GeneratedCustomer(val orders: List<Order>, val profile: Profile)

fun List<OrderItem>.total(): BigDecimal = fold(BigDecimal.ZERO) { sum, item -> sum + item.lineTotal }
