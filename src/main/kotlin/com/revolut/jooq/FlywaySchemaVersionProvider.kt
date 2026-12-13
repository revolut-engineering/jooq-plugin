package com.revolut.jooq

import org.jooq.impl.DSL.*
import org.jooq.meta.SchemaDefinition
import org.jooq.meta.SchemaVersionProvider

class FlywaySchemaVersionProvider : SchemaVersionProvider {
    companion object {
        private val configuration = ThreadLocal<Pair<String, String>>()

        internal fun currentConfiguration(): Pair<String, String>? = configuration.get()

        internal fun <T> withConfiguration(schema: String, table: String, action: () -> T): T {
            val previous = configuration.get()
            setup(schema, table)
            try {
                return action()
            } finally {
                if (previous == null) configuration.remove() else configuration.set(previous)
            }
        }

        fun setup(defaultSchemaName: String, flywayTableName: String) {
            configuration.set(defaultSchemaName to flywayTableName)
        }
    }

    override fun version(schema: SchemaDefinition): String? {
        val (defaultSchemaName, flywayTableName) = checkNotNull(currentConfiguration()) {
            "Flyway schema configuration has not been initialized"
        }
        return schema.database.create()
                .select(max(field("version")).`as`("max_version"))
                .from(table(name(defaultSchemaName, flywayTableName)))
                .fetchSingle("max_version", String::class.java)
    }
}