package dev.detekt.core.settings

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.pom.PomModel
import com.intellij.pom.tree.TreeAspect
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.analysis.engine.AnalysisSession
import dev.detekt.core.parser.createCompilerConfiguration
import dev.detekt.parser.DetektPomModel
import dev.detekt.tooling.api.InvalidConfig
import dev.detekt.tooling.api.spec.CompilerSpec
import dev.detekt.tooling.api.spec.LoggingSpec
import dev.detekt.tooling.api.spec.ProjectSpec
import org.jetbrains.kotlin.cli.common.config.kotlinSourceRoots
import org.jetbrains.kotlin.cli.jvm.config.jvmClasspathRoots
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.friendPaths
import org.jetbrains.kotlin.config.jdkHome
import org.jetbrains.kotlin.config.jvmTarget
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.psi.KtFile
import java.io.OutputStream
import java.io.PrintStream
import kotlin.io.path.Path

interface EnvironmentAware {
    val languageVersionSettings: LanguageVersionSettings
    val ktFiles: List<KtFile>
}

internal class EnvironmentFacade(projectSpec: ProjectSpec, compilerSpec: CompilerSpec, loggingSpec: LoggingSpec) :
    AutoCloseable,
    EnvironmentAware {

    private val printStream = if (loggingSpec.debug) loggingSpec.errorChannel.asPrintStream() else NullPrintStream

    private val configuration: CompilerConfiguration = createCompilerConfiguration(
        projectSpec.inputPaths.toList(),
        compilerSpec.classpath,
        compilerSpec.apiVersion,
        compilerSpec.languageVersion,
        compilerSpec.jvmTarget,
        compilerSpec.jdkHome,
        compilerSpec.freeCompilerArgs,
        printStream,
    )

    private val disposable: Disposable = Disposer.newDisposable()

    override val languageVersionSettings: LanguageVersionSettings
        get() = configuration.languageVersionSettings

    // Opened on first use, in the analysis, whose errors detekt reports.
    private val session: AnalysisSession by lazy {
        loadEngine(compilerSpec.analysisEngine).openSession(
            disposable,
            AnalysisModule(
                moduleName = "source",
                sourceRoots = configuration.kotlinSourceRoots.map { Path(it.path) },
                classpath = configuration.jvmClasspathRoots.map { it.toPath() },
                friendPaths = configuration.friendPaths.map(::Path),
                jdkHome = configuration.jdkHome?.toPath(),
                jvmTarget = configuration.jvmTarget ?: JvmTarget.DEFAULT,
                languageVersionSettings = configuration.languageVersionSettings,
            ) {
                // Required for autocorrect support
                register(TreeAspect::class.java)
                register(PomModel::class.java, DetektPomModel(project))
            },
        )
    }

    override val ktFiles: List<KtFile>
        get() = session.ktFiles

    override fun close() {
        Disposer.dispose(disposable)
    }
}

// InvalidConfig takes no cause: its message, the engine's, says what is wrong.
@Suppress("SwallowedException")
private fun loadEngine(id: String?): AnalysisEngine =
    try {
        AnalysisEngine.load(id)
    } catch (e: IllegalStateException) {
        throw InvalidConfig(e.message.orEmpty())
    }

private object NullPrintStream : PrintStream(
    object : OutputStream() {
        override fun write(b: Int) {
            // no-op
        }
    }
)

private fun Appendable.asPrintStream(): PrintStream {
    val appendable = this
    return if (appendable is PrintStream) {
        appendable
    } else {
        PrintStream(
            object : OutputStream() {
                override fun write(b: Int) {
                    appendable.append(b.toChar())
                }
            }
        )
    }
}
