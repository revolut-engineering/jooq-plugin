package com.revolut.jooq

import java.io.File
import java.util.concurrent.TimeUnit

internal class GenerationDiagnostics(private val report: File) {
    enum class Stage { DATABASE_LIFECYCLE, MIGRATION, GENERATION }
    private data class Entry(val stage: Stage, val success: Boolean, val elapsedMs: Long)
    private val entries = mutableListOf<Entry>()

    fun <T> measure(stage: Stage, operation: () -> T): T {
        val start = System.nanoTime()
        var success = false
        try {
            return operation().also { success = true }
        } finally {
            entries.add(Entry(stage, success,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)))
        }
    }

    fun write(success: Boolean) {
        // All serialized fields are enums, booleans or numbers; no exception,
        // SQL, credentials, connection strings or user-controlled text.
        val stages = entries.joinToString(",") {
            """{"stage":"${it.stage.name}","success":${it.success},"elapsedMs":${it.elapsedMs}}"""
        }
        report.parentFile?.mkdirs()
        report.writeText("""{"version":1,"success":$success,"stages":[$stages]}""" + "\n")
    }
}
