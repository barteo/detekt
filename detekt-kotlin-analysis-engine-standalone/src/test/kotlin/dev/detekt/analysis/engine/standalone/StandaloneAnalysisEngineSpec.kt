package dev.detekt.analysis.engine.standalone

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.analysis.engine.InMemorySourceFile
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.analysis.api.expressions.returnType
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.toPath
import kotlin.io.path.writeText

class StandaloneAnalysisEngineSpec {

    private lateinit var disposable: Disposable

    @BeforeEach
    fun createDisposable() {
        disposable = Disposer.newDisposable()
    }

    @AfterEach
    fun dispose() {
        Disposer.dispose(disposable)
    }

    @Test
    fun `is the default engine`() {
        assertThat(AnalysisEngine.load()).isInstanceOf(StandaloneAnalysisEngine::class.java)
        assertThat(StandaloneAnalysisEngine().id).isEqualTo(AnalysisEngine.DEFAULT_ID)
    }

    @Test
    fun `analyzes the sources on disk and in memory`(@TempDir root: Path) {
        root.resolve("Greeting.kt").writeText("class Greeting { fun text() = \"Hello\" }")
        val module = AnalysisModule(
            moduleName = "source",
            sourceRoots = listOf(root),
            sourceFiles = listOf(InMemorySourceFile("Main.kt", "val greeting = Greeting().text()")),
            jdkHome = Path(System.getProperty("java.home")),
            classpath = listOf(kotlinStdlib),
        )

        val session = StandaloneAnalysisEngine().openSession(disposable, module)

        assertThat(session.ktFiles.map { it.name }).containsExactlyInAnyOrder("Greeting.kt", "Main.kt")
        val property = session.ktFiles.single { it.name == "Main.kt" }.findDescendantOfType<KtProperty>()!!
        val type = analyze(property) { property.returnType.toString() }
        assertThat(type).isEqualTo("kotlin/String")
    }

    @Test
    fun `registers project services before it builds the session`() {
        val greeter = Greeter()
        val module = AnalysisModule(moduleName = "empty") {
            register(Greeter::class.java, greeter)
            register(Counter::class.java)
        }

        val session = StandaloneAnalysisEngine().openSession(disposable, module)

        assertThat(session.ktFiles).isEmpty()
        assertThat(session.project.getService(Greeter::class.java)).isSameAs(greeter)
        assertThat(session.project.getService(Counter::class.java)).isNotNull()
    }

    class Greeter

    class Counter

    private companion object {
        val kotlinStdlib: Path = CharRange::class.java.protectionDomain.codeSource.location.toURI().toPath()
    }
}
