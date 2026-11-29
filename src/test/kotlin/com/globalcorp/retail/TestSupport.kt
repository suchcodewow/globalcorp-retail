package com.globalcorp.retail

import com.globalcorp.retail.domain.Generator
import java.time.LocalDate

/** A fixed "today" so generated data is identical on every run. */
val TEST_TODAY: LocalDate = LocalDate.of(2026, 11, 15)

fun testGenerator() = Generator(clock = { TEST_TODAY })
