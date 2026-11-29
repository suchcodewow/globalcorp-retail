package com.globalcorp.retail.storage

import com.globalcorp.retail.domain.Generator
import com.globalcorp.retail.domain.Order
import com.globalcorp.retail.domain.OrderItem
import com.globalcorp.retail.domain.OrderStatus
import com.globalcorp.retail.domain.Product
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
            if (created) generator.generate(username).orders.forEach { insertOrder(conn, username, it) }
        }
    }

    override fun orders(username: String): List<Order> = loadOrders("WHERE o.username = ?", username)

    override fun order(username: String, orderId: String): Order? {
        // A malformed id would be a SQL error, not "not found".
        if (!UUID_PATTERN.matches(orderId)) return null
        return loadOrders("WHERE o.username = ? AND o.id = ?::uuid", username, orderId).firstOrNull()
    }

    override fun placeOrder(username: String, items: List<OrderItem>, placedDate: LocalDate): Order {
        repeat(MAX_ATTEMPTS - 1) {
            try {
                return tryPlaceOrder(username, items, placedDate)
            } catch (e: SQLException) {
                if (e.sqlState != UNIQUE_VIOLATION) throw e // retry only the rare order-number collision
            }
        }
        return tryPlaceOrder(username, items, placedDate)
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

    private fun tryPlaceOrder(username: String, items: List<OrderItem>, placedDate: LocalDate): Order {
        val order = Order(
            id = UUID.randomUUID().toString(),
            orderNumber = Generator.orderNumber(ThreadLocalRandom.current(), HashSet()),
            placedDate = placedDate,
            status = OrderStatus.PROCESSING,
            items = items.toList(),
            total = items.total(),
        )
        transaction { insertOrder(it, username, order) }
        return order
    }

    private fun insertOrder(conn: Connection, username: String, order: Order) {
        conn.prepareStatement(
            "INSERT INTO orders (id, username, order_number, placed_date, status, total) VALUES (?, ?, ?, ?, ?, ?)",
        ).use { ps ->
            ps.setObject(1, UUID.fromString(order.id))
            ps.setString(2, username)
            ps.setString(3, order.orderNumber)
            ps.setObject(4, order.placedDate)
            ps.setString(5, order.status.name)
            ps.setBigDecimal(6, order.total)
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

    private fun loadOrders(where: String, vararg binds: String): List<Order> = dataSource.connection.use { conn ->
        val sql = """
            SELECT o.id::text AS id, o.order_number, o.placed_date, o.status, o.total,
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
