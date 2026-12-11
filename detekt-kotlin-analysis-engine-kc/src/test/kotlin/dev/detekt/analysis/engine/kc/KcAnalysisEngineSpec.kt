package dev.detekt.analysis.engine.kc

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.analysis.engine.InMemorySourceFile
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.analysis.api.expressions.returnType
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.toPath
import kotlin.io.path.writeText

class KcAnalysisEngineSpec {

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
    fun `is the engine on the class path`() {
        assertThat(AnalysisEngine.load()).isInstanceOf(KcAnalysisEngine::class.java)
        assertThat(AnalysisEngine.load("kc")).isInstanceOf(KcAnalysisEngine::class.java)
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

        val session = KcAnalysisEngine().openSession(disposable, module)

        assertThat(session.ktFiles.map { it.name }).containsExactlyInAnyOrder("Greeting.kt", "Main.kt")
        val property = session.ktFiles.single { it.name == "Main.kt" }.findDescendantOfType<KtProperty>()!!
        assertThat(analyze(property) { property.returnType.classId == KaStandardTypeClassIds.STRING }).isTrue()
    }

    @Test
    fun `deletes the in-memory sources with the session`() {
        val sessionDisposable = Disposer.newDisposable()
        Disposer.register(disposable, sessionDisposable)
        val module = AnalysisModule(
            moduleName = "source",
            sourceFiles = listOf(InMemorySourceFile("Main.kt", "val answer = 42")),
        )

        val file = KcAnalysisEngine().openSession(sessionDisposable, module).ktFiles.single()
        val directory = Path(file.virtualFile.path).parent
        assertThat(directory).exists()

        Disposer.dispose(sessionDisposable)

        assertThat(directory.exists()).isFalse()
    }

    @Test
    fun `registers project services`() {
        val greeter = Greeter()
        val module = AnalysisModule(moduleName = "empty") {
            register(Greeter::class.java, greeter)
            register(Counter::class.java)
        }

        val session = KcAnalysisEngine().openSession(disposable, module)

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
