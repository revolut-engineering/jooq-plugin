package com.revolut.jooq

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class GenerationContextTest {
    @Test
    fun clearsScopedContextAfterSuccess() {
        assertNull(FlywaySchemaVersionProvider.currentConfiguration())
        FlywaySchemaVersionProvider.withConfiguration("schema", "history") {
            SchemaPackageRenameGeneratorStrategy.withMapping(mapOf("schema" to "pkg")) {
                assertEquals("schema" to "history", FlywaySchemaVersionProvider.currentConfiguration())
                assertEquals(mapOf("schema" to "pkg"), SchemaPackageRenameGeneratorStrategy.schemaToPackageMapping.get())
            }
        }
        assertNull(FlywaySchemaVersionProvider.currentConfiguration())
        assertTrue(SchemaPackageRenameGeneratorStrategy.schemaToPackageMapping.get().isEmpty())
    }

    @Test
    fun restoresNestedContextAfterFailure() {
        FlywaySchemaVersionProvider.withConfiguration("outer", "history") {
            SchemaPackageRenameGeneratorStrategy.withMapping(mapOf("outer" to "pkg")) {
                assertThrows(IllegalStateException::class.java) {
                    FlywaySchemaVersionProvider.withConfiguration("inner", "other") {
                        SchemaPackageRenameGeneratorStrategy.withMapping(mapOf("inner" to "other")) {
                            throw IllegalStateException("fixture")
                        }
                    }
                }
                assertEquals("outer" to "history", FlywaySchemaVersionProvider.currentConfiguration())
                assertEquals(mapOf("outer" to "pkg"), SchemaPackageRenameGeneratorStrategy.schemaToPackageMapping.get())
            }
        }
        assertNull(FlywaySchemaVersionProvider.currentConfiguration())
        assertTrue(SchemaPackageRenameGeneratorStrategy.schemaToPackageMapping.get().isEmpty())
    }
}
