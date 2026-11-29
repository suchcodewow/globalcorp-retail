package com.globalcorp.retail.domain

import java.math.BigDecimal

/**
 * The Globalcorp store. In db mode the same rows come from the products table, which the
 * Liquibase changelog seeds (db/changelog/changes/002-seed-catalog.sql); an integration test
 * keeps the two in sync.
 */
object Catalog {
    private fun product(sku: String, name: String, category: String, icon: String, price: String) =
        Product(sku, name, category, icon, BigDecimal(price))

    val products: List<Product> = listOf(
        product("GC-1001", "Noise-Cancelling Headphones", "Electronics", "headphones", "249.99"),
        product("GC-1002", "4K Streaming Stick", "Electronics", "tv", "49.99"),
        product("GC-1003", "Smart Watch Series 5", "Electronics", "smartwatch", "329.00"),
        product("GC-1004", "Wireless Charging Pad", "Electronics", "battery-charging", "29.99"),
        product("GC-2001", "Cast Iron Skillet 12\"", "Home & Kitchen", "fire", "39.95"),
        product("GC-2002", "Pour-Over Coffee Set", "Home & Kitchen", "cup-hot", "54.00"),
        product("GC-2003", "Linen Sheet Set (Queen)", "Home & Kitchen", "house-heart", "119.00"),
        product("GC-3001", "Trail Running Shoes", "Outdoors", "person-walking", "134.50"),
        product("GC-3002", "Insulated Water Bottle", "Outdoors", "droplet", "32.00"),
        product("GC-3003", "Two-Person Tent", "Outdoors", "tree", "219.00"),
        product("GC-4001", "Hardcover Notebook 3-Pack", "Office", "journal-bookmark", "18.75"),
        product("GC-4002", "Ergonomic Desk Chair", "Office", "person-workspace", "289.00"),
    )

    val bySku: Map<String, Product> = products.associateBy { it.sku }
}
