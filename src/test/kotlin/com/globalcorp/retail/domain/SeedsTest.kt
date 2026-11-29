package com.globalcorp.retail.domain

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.test.Test
import kotlin.test.assertEquals

class SeedsTest {
    // Reference values shared by every Globalcorp service:
    // UUID.nameUUIDFromBytes("<domain>:<user>").getMostSignificantBits()
    @ParameterizedTest
    @CsvSource(
        "jdoe, -5287352057812733822",
        "alice, 7159036336654596638",
        "webtester, 6662561961412409497",
    )
    fun `matches the shared derivation for retail`(username: String, expected: Long) {
        assertEquals(expected, Seeds.forUser(username))
    }

    @Test
    fun `matches the finance and insurance domains too`() {
        assertEquals(4513881073111416469, Seeds.forUser("jdoe", "finance"))
        assertEquals(-1381217435203715840, Seeds.forUser("jdoe", "insurance"))
    }
}
