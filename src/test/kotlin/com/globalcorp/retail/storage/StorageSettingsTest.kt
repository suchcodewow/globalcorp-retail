package com.globalcorp.retail.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

class StorageSettingsTest {
    @Test
    fun `defaults to memory`() {
        val settings = StorageSettings.fromEnv(emptyMap())
        assertEquals(StorageMode.MEMORY, settings.mode)
        assertIs<MemoryRepository>(settings.createRepository())
    }

    @Test
    fun `accepts db aliases in any case`() {
        for (mode in listOf("db", "DB", " postgres ", "postgresql")) {
            assertEquals(StorageMode.DB, StorageSettings.fromEnv(mapOf("STORAGE_MODE" to mode)).mode)
        }
    }

    @Test
    fun `rejects an unknown mode`() {
        assertFailsWith<IllegalArgumentException> { StorageSettings.fromEnv(mapOf("STORAGE_MODE" to "redis")) }
    }

    @Test
    fun `builds the JDBC URL from libpq variables`() {
        val settings = StorageSettings.fromEnv(
            mapOf("STORAGE_MODE" to "db", "PGHOST" to "globalcorp-postgres", "PGPORT" to "5433",
                "PGDATABASE" to "shop", "PGUSER" to "retail", "PGPASSWORD" to "s3cret"),
        )
        assertEquals("jdbc:postgresql://globalcorp-postgres:5433/shop", settings.jdbcUrl)
        assertEquals("retail" to "s3cret", settings.user to settings.password)
    }

    @Test
    fun `defaults the libpq variables`() {
        assertEquals("jdbc:postgresql://localhost:5432/retail", StorageSettings.fromEnv(mapOf("STORAGE_MODE" to "db")).jdbcUrl)
    }

    @Test
    fun `parses a postgres URL with encoded credentials`() {
        val settings = StorageSettings.fromEnv(
            mapOf("STORAGE_MODE" to "db", "RETAIL_DB_CONNECTION" to "postgres://retail:p%40ss@db.example:6543/retail?sslmode=require"),
        )
        assertEquals("jdbc:postgresql://db.example:6543/retail?sslmode=require", settings.jdbcUrl)
        assertEquals("retail" to "p@ss", settings.user to settings.password)
    }

    @Test
    fun `passes a JDBC URL through`() {
        val url = "jdbc:postgresql://h:5432/retail"
        assertEquals(url, StorageSettings.fromEnv(mapOf("STORAGE_MODE" to "db", "RETAIL_DB_CONNECTION" to url)).jdbcUrl)
    }

    @Test
    fun `never prints the password`() {
        val settings = StorageSettings.fromEnv(mapOf("STORAGE_MODE" to "db", "PGPASSWORD" to "s3cret"))
        assertFalse("s3cret" in settings.toString())
    }
}
