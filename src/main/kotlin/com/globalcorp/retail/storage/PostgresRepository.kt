package com.globalcorp.retail.storage

import com.globalcorp.retail.domain.Address
import com.globalcorp.retail.domain.Generator
import com.globalcorp.retail.domain.Order
import com.globalcorp.retail.domain.OrderItem
import com.globalcorp.retail.domain.OrderStatus
import com.globalcorp.retail.domain.PaymentCard
import com.globalcorp.retail.domain.Product
import com.globalcorp.retail.domain.Profile
import com.globalcorp.retail.domain.RetailJson
import com.globalcorp.retail.domain.total
import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import javax.sql.DataSource

/**
 * PostgreSQL storage with plain JDBC and parameterized SQL. The schema (and the products
 * reference data) is owned by the Liquibase changelog in db/changelog, applied by Harness
 * Database DevOps. This class never creates or alters tables.
 */
class PostgresRepository(private val dataSource: DataSource) : RetailRepository {

    override fun catalog(): List<Product> = dataSource.connection.use { conn ->
        conn.prepareStatement("SELECT sku, name, category, icon, price FROM products WHERE active ORDER BY sku").use { ps ->
            ps.executeQuery().use { rs ->
                rs.map { Product(getString("sku"), getString("name"), getString("category"), getString("icon"), getBigDecimal("price")) }
            }
        }
    }

    override fun ensureCustomer(username: String, generator: Generator) {
        // No in-process "known users" cache on purpose: a demo database reset must regenerate
        // customers immediately, without restarting pods.
        transaction { conn ->
            // ON CONFLICT DO NOTHING waits on a concurrent insert of the same key until that
            // transaction commits, then inserts nothing, so only one request generates the customer.
            val created = conn.prepareStatement(
                "INSERT INTO customers (username) VALUES (?) ON CONFLICT DO NOTHING RETURNING username",
            ).use { ps ->
                ps.setString(1, username)
                ps.executeQuery().use { it.next() }
            }
            if (created) {
                val customer = generator.generate(username)
                insertProfile(conn, username, customer.profile)
                customer.orders.forEach { insertOrder(conn, username, it) }
            }
        }
    }

    override fun profile(username: String, generator: Generator): Profile {
        loadProfile(username)?.let { return it }
        // A customer created before the profile tables existed: generate the profile now. A
        // concurrent request may win the insert, so read back whatever is stored.
        transaction { conn -> insertProfile(conn, username, generator.profile(username), ignoreConflict = true) }
        return checkNotNull(loadProfile(username)) { "Customer \"$username\" has not been ensured" }
    }

    override fun orders(username: String): List<Order> = loadOrders("WHERE o.username = ?", username)

    override fun order(username: String, orderId: String): Order? {
        // A malformed id would be a SQL error, not "not found".
        if (!UUID_PATTERN.matches(orderId)) return null
        return loadOrders("WHERE o.username = ? AND o.id = ?::uuid", username, orderId).firstOrNull()
    }

    override fun placeOrder(username: String, items: List<OrderItem>, placedDate: LocalDate, shippingAddress: Address?): Order {
        repeat(MAX_ATTEMPTS - 1) {
            try {
                return tryPlaceOrder(username, items, placedDate, shippingAddress)
            } catch (e: SQLException) {
                if (e.sqlState != UNIQUE_VIOLATION) throw e // retry only the rare order-number collision
            }
        }
        return tryPlaceOrder(username, items, placedDate, shippingAddress)
    }

    override fun ready(): Boolean = try {
        dataSource.connection.use { conn ->
            // Fails until the changelog is applied.
            conn.createStatement().use { it.executeQuery("SELECT 1 FROM customers LIMIT 1").close() }
        }
        true
    } catch (_: SQLException) {
        false
    }

    private fun tryPlaceOrder(username: String, items: List<OrderItem>, placedDate: LocalDate, shippingAddress: Address?): Order {
        val order = Order(
            id = UUID.randomUUID().toString(),
            orderNumber = Generator.orderNumber(ThreadLocalRandom.current(), HashSet()),
            placedDate = placedDate,
            status = OrderStatus.PROCESSING,
            items = items.toList(),
            total = items.total(),
            shippingAddress = shippingAddress,
        )
        transaction { insertOrder(it, username, order) }
        return order
    }

    private fun insertOrder(conn: Connection, username: String, order: Order) {
        conn.prepareStatement(
            "INSERT INTO orders (id, username, order_number, placed_date, status, total, ship_to) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)",
        ).use { ps ->
            ps.setObject(1, UUID.fromString(order.id))
            ps.setString(2, username)
            ps.setString(3, order.orderNumber)
            ps.setObject(4, order.placedDate)
            ps.setString(5, order.status.name)
            ps.setBigDecimal(6, order.total)
            ps.setString(7, order.shippingAddress?.let { RetailJson.encodeToString(Address.serializer(), it) })
            ps.executeUpdate()
        }
        conn.prepareStatement(
            "INSERT INTO order_items (order_id, line_no, sku, name, quantity, unit_price) VALUES (?, ?, ?, ?, ?, ?)",
        ).use { ps ->
            order.items.forEachIndexed { lineNo, item ->
                ps.setObject(1, UUID.fromString(order.id))
                ps.setInt(2, lineNo)
                ps.setString(3, item.sku)
                ps.setString(4, item.name)
                ps.setInt(5, item.quantity)
                ps.setBigDecimal(6, item.unitPrice)
                ps.addBatch()
            }
            ps.executeBatch()
        }
    }

    private fun insertProfile(conn: Connection, username: String, profile: Profile, ignoreConflict: Boolean = false) {
        val a = profile.shippingAddress
        val c = profile.card
        val conflict = if (ignoreConflict) " ON CONFLICT DO NOTHING" else ""
        conn.prepareStatement(
            """
            INSERT INTO customer_profiles (username, ship_full_name, ship_line1, ship_line2, ship_city, ship_state,
                ship_postal_code, ship_country, card_brand, card_last4, card_exp_month, card_exp_year, card_holder)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)$conflict
            """.trimIndent(),
        ).use { ps ->
            ps.setString(1, username)
            ps.setString(2, a.fullName)
            ps.setString(3, a.line1)
            ps.setString(4, a.line2)
            ps.setString(5, a.city)
            ps.setString(6, a.state)
            ps.setString(7, a.postalCode)
            ps.setString(8, a.country)
            ps.setString(9, c.brand)
            ps.setString(10, c.last4)
            ps.setInt(11, c.expMonth)
            ps.setInt(12, c.expYear)
            ps.setString(13, c.holderName)
            ps.executeUpdate()
        }
    }

    private fun loadProfile(username: String): Profile? = dataSource.connection.use { conn ->
        conn.prepareStatement(
            """
            SELECT ship_full_name, ship_line1, ship_line2, ship_city, ship_state, ship_postal_code, ship_country,
                   card_brand, card_last4, card_exp_month, card_exp_year, card_holder
            FROM customer_profiles WHERE username = ?
            """.trimIndent(),
        ).use { ps ->
            ps.setString(1, username)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                Profile(
                    Address(
                        rs.getString("ship_full_name"), rs.getString("ship_line1"), rs.getString("ship_line2"),
                        rs.getString("ship_city"), rs.getString("ship_state"), rs.getString("ship_postal_code"),
                        rs.getString("ship_country"),
                    ),
                    PaymentCard(
                        rs.getString("card_brand"), rs.getString("card_last4"), rs.getInt("card_exp_month"),
                        rs.getInt("card_exp_year"), rs.getString("card_holder"),
                    ),
                )
            }
        }
    }

    private fun loadOrders(where: String, vararg binds: String): List<Order> = dataSource.connection.use { conn ->
        val sql = """
            SELECT o.id::text AS id, o.order_number, o.placed_date, o.status, o.total, o.ship_to::text AS ship_to,
                   i.sku, i.name, i.quantity, i.unit_price
            FROM orders o JOIN order_items i ON i.order_id = o.id
            $where
            ORDER BY o.placed_date DESC, o.seq DESC, i.line_no
        """.trimIndent()
        conn.prepareStatement(sql).use { ps ->
            binds.forEachIndexed { i, value -> ps.setString(i + 1, value) }
            ps.executeQuery().use { rs ->
                val orders = mutableListOf<Order>()
                var current: Order? = null
                while (rs.next()) {
                    val id = rs.getString("id")
                    val item = OrderItem(rs.getString("sku"), rs.getString("name"), rs.getInt("quantity"), rs.getBigDecimal("unit_price"))
                    current = if (current?.id == id) {
                        current.copy(items = current.items + item)
                    } else {
                        current?.let(orders::add)
                        Order(
                            id = id,
                            orderNumber = rs.getString("order_number"),
                            placedDate = rs.getObject("placed_date", LocalDate::class.java),
                            status = OrderStatus.valueOf(rs.getString("status")),
                            items = listOf(item),
                            total = rs.getBigDecimal("total"),
                            shippingAddress = rs.getString("ship_to")?.let { RetailJson.decodeFromString(Address.serializer(), it) },
                        )
                    }
                }
                current?.let(orders::add)
                orders
            }
        }
    }

    private inline fun <T> transaction(block: (Connection) -> T): T = dataSource.connection.use { conn ->
        conn.autoCommit = false
        try {
            block(conn).also { conn.commit() }
        } catch (e: Throwable) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = true
        }
    }

    private inline fun <T> ResultSet.map(row: ResultSet.() -> T): List<T> {
        val out = mutableListOf<T>()
        while (next()) out += row()
        return out
    }

    private companion object {
        const val UNIQUE_VIOLATION = "23505"
        const val MAX_ATTEMPTS = 5
        val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    }
}
