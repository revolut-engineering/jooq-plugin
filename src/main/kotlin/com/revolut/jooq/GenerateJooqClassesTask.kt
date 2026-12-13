package com.revolut.jooq

import groovy.lang.Closure
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.Location.FILESYSTEM_PREFIX
import org.flywaydb.core.internal.configuration.ConfigUtils.DEFAULT_SCHEMA
import org.flywaydb.core.internal.configuration.ConfigUtils.TABLE
import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.tasks.*
import org.jooq.codegen.GenerationTool
import org.jooq.codegen.JavaGenerator
import org.jooq.meta.jaxb.*
import org.jooq.meta.jaxb.Target
import java.io.IOException
import java.net.URL
import java.net.URLClassLoader

@CacheableTask
open class GenerateJooqClassesTask : DefaultTask() {
    @Input
    var schemas = arrayOf("public")

    @Input
    var basePackageName = "org.jooq.generated"

    @Input
    var flywayProperties = emptyMap<String, String>()

    @Input
    var outputSchemaToDefault = emptySet<String>()

    @Input
    var schemaToPackageMapping = emptyMap<String, String>()

    @Input
    var excludeFlywayTable = false

    @Internal
    var generatorConfig = project.provider(this::prepareGeneratorConfig)
        private set

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    val inputDirectory = project.objects.fileCollection().from("src/main/resources/db/migration")

    @OutputDirectory
    val outputDirectory = project.objects.directoryProperty().convention(project.layout.buildDirectory.dir("generated-jooq"))

    @Internal
    fun getDb() = getExtension().db

    @Internal
    fun getJdbc() = getExtension().jdbc

    @Internal
    fun getImage() = getExtension().image

    @Input
    fun getJdbcSchema() = getJdbc().schema

    @Input
    fun getJdbcDriverClassName() = getJdbc().driverClassName

    @Input
    fun getJooqMetaName() = getJdbc().jooqMetaName

    @Input
    fun getJdbcUrlQueryParams() = getJdbc().urlQueryParams

    @Input
    fun getDbUsername() = getDb().username

    @Input
    fun getDbPassword() = getDb().password

    @Input
    fun getDbPort() = getDb().port

    @Input
    @Optional
    fun getDbHostOverride() = getDb().hostOverride

    @Input
    fun getImageRepository() = getImage().repository

    @Input
    fun getImageTag() = getImage().tag

    @Input
    fun getImageEnvVars() = getImage().envVars

    @Input
    fun getContainerName() = getImage().containerName

    @Input
    fun getReadinessProbeHost() = getImage().readinessProbeHost

    @Input
    fun getReadinessCommand() = getImage().getReadinessCommand()

    @Input
    fun getCleanedGeneratorConfig() = generatorConfig.get().apply {
        target.withDirectory("ignored")
    }

    private fun getExtension() = project.extensions.getByName("jooq") as JooqExtension


    @Suppress("unused")
    fun customizeGenerator(customizer: Action<Generator>) {
        generatorConfig = generatorConfig.map {
            customizer.execute(it)
            it
        }
    }

    @Suppress("unused")
    fun customizeGenerator(closure: Closure<Generator>) {
        generatorConfig = generatorConfig.map {
            closure.rehydrate(it, it, it).call(it)
            it
        }
    }

    @get:Optional
    @get:OutputFile
    val diagnosticsReport = project.objects.fileProperty()

    init {
        // Timings describe this execution, never a previous cached build.
        outputs.upToDateWhen { !diagnosticsReport.isPresent }
        outputs.doNotCacheIf("Execution diagnostics enabled") { diagnosticsReport.isPresent }
    }

    @TaskAction
    fun generateClasses() {
        val report = diagnosticsReport.orNull?.asFile?.let(::GenerationDiagnostics)
        if (report == null) {
            runGeneration(null)
            return
        }
        try {
            runGeneration(report)
        } catch (failure: Throwable) {
            try {
                report.write(false)
            } catch (reportFailure: Exception) {
                failure.addSuppressed(reportFailure)
            }
            throw failure
        }
        report.write(true)
    }

    private fun runGeneration(report: GenerationDiagnostics?) {
        fun <T> stage(stage: GenerationDiagnostics.Stage, operation: () -> T): T =
            if (report == null) operation() else report.measure(stage, operation)

        stage(GenerationDiagnostics.Stage.DATABASE_LIFECYCLE) {
        val image = getImage()
        val db = getDb()
        val jdbcAwareClassLoader = buildJdbcArtifactsAwareClassLoader()
        val docker = Docker(
            image.getImageName(),
            image.envVars,
            db.port to db.exposedPort,
            image.getReadinessCommand(),
            DatabaseHostResolver(db.hostOverride),
            image.containerName,
            project.gradle.startParameter.isOffline)
        docker.use {
            it.runInContainer {
                val host = this
                stage(GenerationDiagnostics.Stage.MIGRATION) {
                    migrateDb(jdbcAwareClassLoader, host)
                }
                stage(GenerationDiagnostics.Stage.GENERATION) {
                    generateJooqClasses(jdbcAwareClassLoader, host)
                }
            }
        }
        }
    }

    private fun migrateDb(jdbcAwareClassLoader: ClassLoader, dbHost: String) {
        val db = getDb()
        Flyway.configure(jdbcAwareClassLoader)
                .dataSource(db.getUrl(dbHost), db.username, db.password)
                .schemas(*schemas)
                .locations(*inputDirectory.map { "$FILESYSTEM_PREFIX${it.absolutePath}" }.toTypedArray())
                .defaultSchema(defaultFlywaySchema())
                .table(flywayTableName())
                .configuration(flywayProperties)
                .load()
                .migrate()
    }

    private fun defaultFlywaySchema() = flywayProperties[DEFAULT_SCHEMA] ?: schemas.first()

    private fun flywayTableName() = flywayProperties[TABLE] ?: "flyway_schema_history"

    private fun generateJooqClasses(jdbcAwareClassLoader: ClassLoader, dbHost: String) {
        project.delete(outputDirectory)
        val db = getDb()
        val jdbc = getJdbc()
        FlywaySchemaVersionProvider.setup(defaultFlywaySchema(), flywayTableName())
        SchemaPackageRenameGeneratorStrategy.schemaToPackageMapping.set(schemaToPackageMapping.toMap())
        val generator = generatorConfig.get()
        excludeFlywaySchemaIfNeeded(generator)
        val tool = GenerationTool()
        tool.setClassLoader(jdbcAwareClassLoader)
        tool.run(Configuration()
                .withLogging(Logging.DEBUG)
                .withJdbc(Jdbc()
                        .withDriver(jdbc.driverClassName)
                        .withUrl(db.getUrl(dbHost))
                        .withUser(db.username)
                        .withPassword(db.password))
                .withGenerator(generator))
    }

    private fun prepareGeneratorConfig(): Generator {
        return Generator()
                .withName(JavaGenerator::class.qualifiedName)
                .withStrategy(Strategy()
                        .withName(SchemaPackageRenameGeneratorStrategy::class.qualifiedName))
                .withDatabase(Database()
                        .withName(getJdbc().jooqMetaName)
                        .withSchemata(schemas.map(this::toSchemaMappingType))
                        .withSchemaVersionProvider(FlywaySchemaVersionProvider::class.qualifiedName)
                        .withIncludes(".*")
                        .withExcludes(""))
                .withTarget(Target()
                        .withPackageName(basePackageName)
                        .withDirectory(outputDirectory.asFile.get().toString())
                        .withClean(true))
                .withGenerate(Generate())
    }

    private fun toSchemaMappingType(schemaName: String): SchemaMappingType {
        return SchemaMappingType()
                .withInputSchema(schemaName)
                .withOutputSchemaToDefault(outputSchemaToDefault.contains(schemaName))
    }

    private fun excludeFlywaySchemaIfNeeded(generator: Generator) {
        if (excludeFlywayTable)
            generator.database.withExcludes(addFlywaySchemaHistoryToExcludes(generator.database.excludes))
    }

    private fun addFlywaySchemaHistoryToExcludes(currentExcludes: String?): String {
        return listOf(currentExcludes, flywayTableName())
                .filterNot(String?::isNullOrEmpty)
                .joinToString("|")
    }

    private fun buildJdbcArtifactsAwareClassLoader(): ClassLoader {
        return URLClassLoader(resolveJdbcArtifacts(), project.buildscript.classLoader)
    }

    @Throws(IOException::class)
    private fun resolveJdbcArtifacts(): Array<URL> {
        return project.configurations.getByName("jdbc").resolvedConfiguration.resolvedArtifacts.map {
            it.file.toURI().toURL()
        }.toTypedArray()
    }
}
