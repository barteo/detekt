package dev.detekt.analysis.engine.kc

import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.analysis.engine.AnalysisSession
import dev.detekt.analysis.engine.InMemorySourceFile
import dev.detekt.analysis.engine.ProjectServices
import io.github.barteo.kc.aa.KcFragment
import io.github.barteo.kc.aa.KcModuleConfig
import io.github.barteo.kc.aa.KcStandalone
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.psi.KtFile
import java.io.File
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

/**
 * The [AnalysisEngine] of kc's Analysis API ([kotlin-compiler-go](https://github.com/barteo/kotlin-compiler-go)'s
 * `kc-aa`): kc answers the Analysis API session from its own analysis of the sources.
 *
 * kc reads sources from disk, so the [in-memory sources][AnalysisModule.sourceFiles] of a session are written to a
 * directory of their own, which is deleted with the session.
 *
 * The `detekt.fragments` system property (`common=DIR;jvm=DIR:common`) gives the multiplatform fragments of a module
 * with sources on disk: each fragment's root and the fragments it refines, which kc checks as K2 checks each fragment.
 * Pass `-Xmulti-platform` with it, as the Gradle plugin does for multiplatform projects. Without it, the module is one
 * platform compilation.
 */
class KcAnalysisEngine : AnalysisEngine {

    override val id: String = ID

    override fun openSession(parentDisposable: Disposable, module: AnalysisModule): AnalysisSession {
        val languageVersionSettings = module.languageVersionSettings ?: LanguageVersionSettingsImpl.DEFAULT
        val inMemoryRoot = module.sourceFiles.takeIf { it.isNotEmpty() }?.let { writeSourceFiles(parentDisposable, it) }
        val fragments = if (module.sourceRoots.isNotEmpty() && inMemoryRoot == null) {
            KcFragment.parse(System.getProperty(FRAGMENTS_PROPERTY))
        } else {
            emptyList()
        }

        val session = KcStandalone.open(
            parentDisposable,
            KcModuleConfig(
                moduleName = module.moduleName,
                sourceRoots = module.sourceRoots.map(Path::toFile) + listOfNotNull(inMemoryRoot),
                javaSourceRoots = module.javaSourceRoots.map(Path::toFile),
                libraries = module.classpath.distinct().map(Path::toFile),
                friends = module.friendPaths.map(Path::toFile),
                jdkHome = module.jdkHome?.toFile(),
                jvmTarget = module.jvmTarget?.description,
                optIns = languageVersionSettings.getFlag(AnalysisFlags.optIn),
                languageVersionSettings = languageVersionSettings,
                fragments = fragments,
            ),
        )
        module.projectServices(SessionProjectServices(session))

        return KcAnalysisSession(session.project, session.ktFiles)
    }

    private companion object {
        const val ID = "kc"
        const val FRAGMENTS_PROPERTY = "detekt.fragments"
    }
}

private fun writeSourceFiles(parentDisposable: Disposable, sourceFiles: List<InMemorySourceFile>): File {
    val directory = createTempDirectory("detekt-kc").toFile().canonicalFile
    Disposer.register(parentDisposable) { directory.deleteRecursively() }
    sourceFiles.forEach { directory.toPath().resolve(it.name).writeText(it.content) }
    return directory
}

private class SessionProjectServices(private val session: KcStandalone.Session) : ProjectServices {
    override val project: Project
        get() = session.project

    override fun <T : Any> register(serviceInterface: Class<T>, implementation: T) {
        session.registerProjectService(serviceInterface, implementation)
    }

    override fun register(serviceClass: Class<*>) {
        session.registerProjectService(serviceClass)
    }
}

private class KcAnalysisSession(override val project: Project, override val ktFiles: List<KtFile>) : AnalysisSession
