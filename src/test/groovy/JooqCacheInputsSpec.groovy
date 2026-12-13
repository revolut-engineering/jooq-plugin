import com.revolut.jooq.GenerateJooqClassesTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.testfixtures.ProjectBuilder
import spock.lang.Specification
import spock.lang.TempDir

class JooqCacheInputsSpec extends Specification {
    @TempDir File directory

    def "database name and JDBC artifacts are declared generation inputs"() {
        given:
        def project = ProjectBuilder.builder().withProjectDir(directory).build()
        project.pluginManager.apply("com.revolut.jooq-docker")
        def task = project.tasks.named("generateJooqClasses").get()
        def jar = new File(directory, "driver.jar")
        jar.text = "fixture"
        project.dependencies.add("jdbc", project.files(jar))

        expect:
        task instanceof GenerateJooqClassesTask
        GenerateJooqClassesTask.getMethod("getDbName").isAnnotationPresent(Input)
        GenerateJooqClassesTask.getMethod("getJdbcClasspath").isAnnotationPresent(Classpath)
        task.dbName == "postgres"
        task.jdbcClasspath.files.contains(jar)

        when:
        project.extensions.getByName("jooq").db.name = "other"

        then:
        task.dbName == "other"
    }
}
