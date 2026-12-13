import com.revolut.jooq.GenerationDiagnostics
import groovy.json.JsonSlurper
import spock.lang.Specification
import spock.lang.TempDir

class GenerationDiagnosticsSpec extends Specification {
    @TempDir File directory

    def "report records completed and failed stages without exception details"() {
        given:
        def file = new File(directory, "report.json")
        def diagnostics = new GenerationDiagnostics(file)

        when:
        diagnostics.measure(GenerationDiagnostics.Stage.MIGRATION) { "done" }
        diagnostics.measure(GenerationDiagnostics.Stage.GENERATION) {
            throw new IllegalStateException("sensitive fixture")
        }

        then:
        thrown(IllegalStateException)

        when:
        diagnostics.write(false)
        def report = new JsonSlurper().parse(file)

        then:
        !report.success
        report.stages*.stage == ["MIGRATION", "GENERATION"]
        report.stages*.success == [true, false]
        report.stages.every { it.elapsedMs >= 0 }
        !file.text.contains("sensitive fixture")
    }
}
