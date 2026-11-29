package com.globalcorp.retail

import com.globalcorp.retail.domain.Generator
import com.globalcorp.retail.storage.StorageMode
import com.globalcorp.retail.storage.StorageSettings
import com.zaxxer.hikari.HikariDataSource
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.File
import java.time.LocalDate

val TEST_TODAY: LocalDate = LocalDate.of(2026, 11, 15)

fun testGenerator() = Generator(clock = { TEST_TODAY })

/**
 * One disposable PostgreSQL 17 for the whole suite (Testcontainers, so Docker is required).
 * The schema comes from the real Liquibase changelog SQL; its "--changeset" and "--rollback"
 * directives are plain comments to PostgreSQL.
 */
object IntegrationDatabase {
    private val container = PostgreSQLContainer("postgres:17-alpine")
        .withDatabaseName("retail_test")
        .withUsername("retail")
        .withPassword("retail-it")
        .also { it.start() }

    val settings = StorageSettings(StorageMode.DB, container.jdbcUrl, container.username, container.password, poolSize = 10)

    val dataSource: HikariDataSource = settings.createDataSource().also { ds ->
        val changes = File("db/changelog/changes").listFiles { f -> f.name.endsWith(".sql") }!!.sortedBy { it.name }
        check(changes.isNotEmpty()) { "No changelog SQL found; run from the repository root" }
        ds.connection.use { conn -> changes.forEach { file -> conn.createStatement().use { it.execute(file.readText()) } } }
    }

    fun execute(sql: String) {
        dataSource.connection.use { conn -> conn.createStatement().use { it.execute(sql) } }
    }
}
