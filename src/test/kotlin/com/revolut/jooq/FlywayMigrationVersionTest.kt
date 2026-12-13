package com.revolut.jooq

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FlywayMigrationVersionTest {
    @Test
    fun comparesNumericVersions() {
        assertEquals("10", latestMigrationVersion(listOf("1", "10", "9", "2")))
    }

    @Test
    fun comparesMultipartVersions() {
        assertEquals("1.10", latestMigrationVersion(listOf("1.9", "1.10", "1.2")))
    }

    @Test
    fun supportsUnderscoreVersionsAndPreservesStoredText() {
        assertEquals("02_10", latestMigrationVersion(listOf("02_9", "02_10")))
    }

    @Test
    fun emptyHistoryHasNoVersion() {
        assertNull(latestMigrationVersion(emptyList()))
    }
}
