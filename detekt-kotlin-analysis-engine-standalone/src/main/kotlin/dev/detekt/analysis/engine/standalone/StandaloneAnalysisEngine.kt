package dev.detekt.analysis.engine.standalone

import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.testFramework.LightVirtualFile
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.analysis.engine.AnalysisSession
import dev.detekt.analysis.engine.ProjectServices
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneAnalysisAPISessionBuilder
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.project.structure.builder.KaModuleContainerBuilder
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtFile

/**
 * The default [AnalysisEngine]: the standalone session of the Kotlin Analysis API.
 */
class StandaloneAnalysisEngine : AnalysisEngine {

    override val id: String = AnalysisEngine.DEFAULT_ID

    override fun openSession(parentDisposable: Disposable, module: AnalysisModule): AnalysisSession {
        val session = buildStandaloneAnalysisAPISession(parentDisposable) {
            module.projectServices(BuilderProjectServices(this))

            buildKtModuleProvider {
                val targetPlatform = module.jvmTarget
                    ?.let(JvmPlatforms::jvmPlatformByTargetVersion)
                    ?: JvmPlatforms.defaultJvmPlatform
                platform = targetPlatform

                if (!module.hasNoSources) {
                    addSourceModule(module, targetPlatform)
                }
            }
        }

        val ktFiles = session.modulesWithFiles.values.flatten().filterIsInstance<KtFile>()
        return StandaloneAnalysisSession(session.project, ktFiles)
    }
}

private fun KaModuleContainerBuilder.addSourceModule(module: AnalysisModule, targetPlatform: TargetPlatform) {
    val jdk = module.jdkHome?.let { jdkHome ->
        buildKtSdkModule {
            addBinaryRootsFromJdkHome(jdkHome, isJre = false)
            platform = targetPlatform
            libraryName = "jdk"
        }
    }

    val friends = module.friendPaths.takeIf { it.isNotEmpty() }
        ?.let { paths ->
            buildKtLibraryModule {
                platform = targetPlatform
                addBinaryRoots(paths)
                libraryName = "friendDependencies"
            }
        }

    val dependencies = buildKtLibraryModule {
        platform = targetPlatform
        addBinaryRoots(module.classpath.distinct())
        libraryName = "regularDependencies"
    }

    addModule(
        buildKtSourceModule {
            addSourceRoots(module.sourceRoots)
            addSourceVirtualFiles(module.sourceFiles.map { LightVirtualFile(it.name, it.content) })
            addSourceRoots(module.javaSourceRoots)
            platform = targetPlatform
            moduleName = module.moduleName

            jdk?.let { addRegularDependency(it) }
            friends?.let {
                // Friend dependencies must also be declared as regular dependencies - https://github.com/JetBrains/kotlin/commit/69cfa0498a76f0c3eec39eb06b5de70a0d06e41a
                addFriendDependency(it)
                addRegularDependency(it)
            }
            addRegularDependency(dependencies)

            module.languageVersionSettings?.let { languageVersionSettings = it }
        }
    )
}

private class BuilderProjectServices(private val builder: StandaloneAnalysisAPISessionBuilder) : ProjectServices {
    override val project: Project
        get() = builder.project

    override fun <T : Any> register(serviceInterface: Class<T>, implementation: T) {
        builder.registerProjectService(serviceInterface, implementation)
    }

    override fun register(serviceClass: Class<*>) {
        builder.registerProjectService(serviceClass)
    }
}

private class StandaloneAnalysisSession(override val project: Project, override val ktFiles: List<KtFile>) :
    AnalysisSession
