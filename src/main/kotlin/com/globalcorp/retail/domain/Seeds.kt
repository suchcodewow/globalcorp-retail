package com.globalcorp.retail.domain

import java.util.UUID

/**
 * Per-customer seeds, identical in every Globalcorp service: the most significant 64 bits of a
 * type-3 (MD5) UUID of "<domain>:<username>". MD5 only derives a stable demo seed; it is not
 * used for security.
 */
object Seeds {
    const val DOMAIN = "retail"

    fun forUser(username: String, domain: String = DOMAIN): Long =
        UUID.nameUUIDFromBytes("$domain:$username".toByteArray(Charsets.UTF_8)).mostSignificantBits
}
