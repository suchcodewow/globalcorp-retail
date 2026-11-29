package com.globalcorp.retail.storage

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.net.URI
import java.net.URLDecoder

enum class StorageMode(val label: String) { MEMORY("memory"), DB("db") }

/**
 * Storage selection from the environment: STORAGE_MODE=memory (default) or db (PostgreSQL).
 * The database is either RETAIL_DB_CONNECTION (a postgres:// or jdbc:postgresql:// URL) or the
 * standard libpq variables PGHOST, PGPORT, PGDATABASE, PGUSER and PGPASSWORD.
 */
data class StorageSettings(
    val mode: StorageMode,
    val jdbcUrl: String = "",
    val user: String? = null,
    val password: String? = null,
    val poolSize: Int = 5,
) {
    fun createRepository(): RetailRepository = when (mode) {
        StorageMode.MEMORY -> MemoryRepository()
        StorageMode.DB -> PostgresRepository(createDataSource())
    }

    fun createDataSource(): HikariDataSource = HikariDataSource(
        HikariConfig().also {
            it.jdbcUrl = jdbcUrl
            it.username = user
            it.password = password
            it.maximumPoolSize = poolSize
            it.minimumIdle = 1
            it.poolName = "retail"
            // Start even if PostgreSQL isn't up yet; /health/ready reports it until it is.
            it.initializationFailTimeout = -1
            it.connectionTimeout = 3_000
            it.validationTimeout = 2_000
        },
    )

    override fun toString() = "StorageSettings(mode=${mode.label}, jdbcUrl=$jdbcUrl, user=$user)" // never the password

    companion object {
        fun fromEnv(env: Map<String, String>): StorageSettings {
            val mode = when (val raw = env["STORAGE_MODE"]?.trim()?.lowercase().orEmpty().ifEmpty { "memory" }) {
                "memory" -> StorageMode.MEMORY
                "db", "postgres", "postgresql" -> StorageMode.DB
                else -> throw IllegalArgumentException("Unknown STORAGE_MODE \"$raw\". Use 'memory' or 'db'.")
            }
            val poolSize = env["RETAIL_DB_POOL_SIZE"]?.toIntOrNull()?.coerceIn(1, 50) ?: 5
            if (mode == StorageMode.MEMORY) return StorageSettings(mode, poolSize = poolSize)

            env["RETAIL_DB_CONNECTION"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return fromUrl(it, poolSize) }

            val host = env["PGHOST"] ?: "localhost"
            val port = env["PGPORT"] ?: "5432"
            val database = env["PGDATABASE"] ?: "retail"
            return StorageSettings(mode, "jdbc:postgresql://$host:$port/$database", env["PGUSER"], env["PGPASSWORD"], poolSize)
        }

        private fun fromUrl(url: String, poolSize: Int): StorageSettings {
            if (url.startsWith("jdbc:postgresql:")) return StorageSettings(StorageMode.DB, url, poolSize = poolSize)
            val uri = URI(url)
            require(uri.scheme == "postgres" || uri.scheme == "postgresql") {
                "RETAIL_DB_CONNECTION must be a postgres:// or jdbc:postgresql:// URL"
            }
            val (user, password) = uri.rawUserInfo?.split(":", limit = 2).orEmpty()
                .map { URLDecoder.decode(it, Charsets.UTF_8) }
                .let { it.getOrNull(0) to it.getOrNull(1) }
            val port = if (uri.port == -1) 5432 else uri.port
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            return StorageSettings(StorageMode.DB, "jdbc:postgresql://${uri.host}:$port${uri.rawPath}$query", user, password, poolSize)
        }
    }
}
