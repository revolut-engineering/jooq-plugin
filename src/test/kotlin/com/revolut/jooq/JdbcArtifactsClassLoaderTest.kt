package com.revolut.jooq

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URLClassLoader
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

class JdbcArtifactsClassLoaderTest {
    @TempDir
    lateinit var directory: File

    private fun fixtureJar(): File {
        val file = File(directory, "fixture.jar")
        JarOutputStream(file.outputStream()).use { jar ->
            for (name in listOf("first.txt", "second.txt")) {
                jar.putNextEntry(JarEntry(name))
                jar.write(name.toByteArray())
                jar.closeEntry()
            }
        }
        return file
    }

    @Test
    fun closesOnSuccess() {
        val urls = arrayOf(fixtureJar().toURI().toURL())
        lateinit var loader: URLClassLoader
        val value = withJdbcArtifactsClassLoader(urls, javaClass.classLoader) {
            loader = it
            assertNotNull(it.findResource("first.txt"))
            "generated"
        }
        assertEquals("generated", value)
        assertNull(loader.findResource("second.txt"))
    }

    @Test
    fun closesOnFailureAndPreservesException() {
        val urls = arrayOf(fixtureJar().toURI().toURL())
        lateinit var loader: URLClassLoader
        val failure = IllegalStateException("fixture")
        val actual = assertThrows(IllegalStateException::class.java) {
            withJdbcArtifactsClassLoader(urls, javaClass.classLoader) {
                loader = it
                assertNotNull(it.findResource("first.txt"))
                throw failure
            }
        }
        assertSame(failure, actual)
        assertNull(loader.findResource("second.txt"))
    }
}
