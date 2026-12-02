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
        // The profile has its own seed, so adding it did not change any generated order.
        val profile = profile(username)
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
                shippingAddress = profile.shippingAddress,
            )
        }
        return GeneratedCustomer(orders.sortedBy { it.placedDate }, profile)
    }

    /** A believable shipping address and fake card. Deterministic per username and "today". */
    fun profile(username: String): Profile {
        val rnd = Random(Seeds.forUser(username, PROFILE_DOMAIN))
        val fullName = "${FIRST_NAMES[rnd.nextInt(FIRST_NAMES.size)]} ${LAST_NAMES[rnd.nextInt(LAST_NAMES.size)]}"
        val street = "${100 + rnd.nextInt(9900)} ${STREETS[rnd.nextInt(STREETS.size)]}"
        val line2 = if (rnd.nextInt(4) == 0) "Apt ${1 + rnd.nextInt(40)}" else ""
        val place = PLACES[rnd.nextInt(PLACES.size)]
        val postalCode = place.zipPrefix + "%02d".format(rnd.nextInt(100))
        val address = Address(fullName, street, line2, place.city, place.state, postalCode, "US")
        val card = PaymentCard(
            brand = BRANDS[rnd.nextInt(BRANDS.size)],
            last4 = "%04d".format(rnd.nextInt(10_000)),
            expMonth = 1 + rnd.nextInt(12),
            // Always at least next year, so the card is never expired.
            expYear = today().year + 1 + rnd.nextInt(5),
            holderName = fullName.uppercase(),
        )
        return Profile(address, card)
    }

    private class Place(val city: String, val state: String, val zipPrefix: String)

    companion object {
        const val PROFILE_DOMAIN = "retail-profile"

        private val FIRST_NAMES = listOf(
            "Olivia", "Liam", "Emma", "Noah", "Ava", "Elijah", "Sophia", "Lucas", "Isabella", "Mason", "Mia",
            "Ethan", "Amelia", "Logan", "Harper", "James", "Evelyn", "Benjamin", "Priya", "Mateo", "Grace", "Daniel",
        )
        private val LAST_NAMES = listOf(
            "Johnson", "Martinez", "Nguyen", "Patel", "Okafor", "Kim", "Garcia", "Brown", "Davis", "Wilson",
            "Anderson", "Thomas", "Moore", "Clark", "Lewis", "Walker", "Hall", "Young", "Allen", "Rivera",
        )
        private val STREETS = listOf(
            "Maple Street", "Oak Avenue", "Cedar Lane", "Pine Road", "Elm Court", "Lakeview Drive", "Willow Way",
            "Sunset Boulevard", "Hillcrest Road", "Birch Street", "River Road", "Park Avenue",
        )
        private val PLACES = listOf(
            Place("Springfield", "IL", "627"), Place("Portland", "OR", "972"), Place("Austin", "TX", "787"),
            Place("Denver", "CO", "802"), Place("Columbus", "OH", "432"), Place("Raleigh", "NC", "276"),
            Place("Madison", "WI", "537"), Place("Boise", "ID", "837"), Place("Savannah", "GA", "314"),
            Place("Albany", "NY", "122"), Place("Tucson", "AZ", "857"), Place("Burlington", "VT", "054"),
        )
        private val BRANDS = listOf("VISA", "MASTERCARD", "AMEX", "DISCOVER")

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
