package dev.detekt.test.utils

import com.intellij.openapi.util.Disposer
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.analysis.engine.InMemorySourceFile
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.psi.KtFile
import java.io.File
import java.lang.AutoCloseable
import java.nio.file.Path
import kotlin.io.path.Path

private val shouldCompileTestSnippets by lazy(LazyThreadSafetyMode.NONE) {
    System.getProperty("compile-test-snippets", "false")!!.toBoolean()
}

/**
 * The object to use the Kotlin Analysis API for code compilation.
 *
 * It analyzes code on the sessions of the [AnalysisEngine] that [AnalysisEngine.load] selects, which the
 * `detekt.analysis.engine` system property can name.
 */
class KotlinAnalysisApiEngine : AutoCloseable {
    private val engine = AnalysisEngine.load()
    private val disposable = Disposer.newDisposable()

    /**
     * Compiles a given code string using Kotlin's Analysis API.
     *
     * @throws IllegalStateException if the given code snippet does not compile
     */
    @Suppress("LongParameterList")
    fun compile(
        @Language("kotlin") code: String,
        dependencyCodes: List<String> = emptyList(),
        javaSourceRoots: List<Path> = emptyList(),
        jvmClasspathRoots: List<Path> =
            listOf(File(CharRange::class.java.protectionDomain.codeSource.location.path).toPath()),
        allowCompilationErrors: Boolean = shouldCompileTestSnippets,
        languageVersionSettings: LanguageVersionSettings = LanguageVersionSettingsImpl.DEFAULT,
    ): KtFile {
        val sourceFiles = listOf(InMemorySourceFile(FILE_NAME, code)) +
            dependencyCodes.mapIndexed { index, dependencyCode ->
                InMemorySourceFile("dependency_${index + 1}.kt", dependencyCode)
            }
        val session = engine.openSession(
            disposable,
            AnalysisModule(
                moduleName = "source",
                sourceFiles = sourceFiles,
                javaSourceRoots = javaSourceRoots,
                classpath = jvmClasspathRoots,
                jdkHome = Path(System.getProperty("java.home")),
                languageVersionSettings = languageVersionSettings,
            ),
        )

        return session.ktFiles.single { it.name == FILE_NAME }.also {
            if (!allowCompilationErrors) it.checkNoCompilationErrors()
        }
    }

    override fun close() {
        Disposer.dispose(disposable)
    }

    private companion object {
        const val FILE_NAME = "dummy.kt"
    }
}
