package com.revolut.jooq

import org.flywaydb.core.api.MigrationVersion
import org.jooq.impl.DSL.*
import org.jooq.meta.SchemaDefinition
import org.jooq.meta.SchemaVersionProvider

class FlywaySchemaVersionProvider : SchemaVersionProvider {
    companion object {
        private val defaultSchemaName = ThreadLocal<String>()
        private val flywayTableName = ThreadLocal<String>()

        fun setup(defaultSchemaName: String, flywayTableName: String) {
            this.defaultSchemaName.set(defaultSchemaName)
            this.flywayTableName.set(flywayTableName)
        }
    }

    override fun version(schema: SchemaDefinition): String? {
        val versionField = field(name("version"), String::class.java)
        val successField = field(name("success"), Boolean::class.javaObjectType)
        val versions = schema.database.create()
                .select(versionField)
                .from(table(name(defaultSchemaName.get(), flywayTableName.get())))
                .where(successField.eq(true))
                .and(versionField.isNotNull)
                .fetch(versionField)
        return latestMigrationVersion(versions.filterNotNull())
    }
}

// Compare with Flyway's rules while retaining the original stored version text.
internal fun latestMigrationVersion(versions: Iterable<String>): String? =
    versions.maxByOrNull { MigrationVersion.fromVersion(it) }
