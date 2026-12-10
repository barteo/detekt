package dev.detekt.analysis.engine

import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.LanguageVersionSettings
import java.nio.file.Path

/**
 * The module an [AnalysisEngine] opens a session for: its sources, and what they depend on.
 *
 * @property moduleName the name of the module.
 * @property sourceRoots Kotlin source files, and directories to look for them in.
 * @property sourceFiles Kotlin sources that are not on disk.
 * @property javaSourceRoots Java source files, and directories to look for them in, that the Kotlin sources use.
 * @property classpath the jars and class directories the module depends on.
 * @property friendPaths the jars and class directories whose internal declarations the module can see. They are on
 * [classpath] too.
 * @property jdkHome the JDK the module depends on, or `null` for none.
 * @property jvmTarget the JVM target the module is compiled for, or `null` for the engine's default.
 * @property languageVersionSettings the language settings the module is compiled with, or `null` for the engine's
 * default.
 * @property projectServices registers services in the session's project before the session is built.
 */
@Suppress("LongParameterList")
class AnalysisModule(
    val moduleName: String,
    val sourceRoots: List<Path> = emptyList(),
    val sourceFiles: List<InMemorySourceFile> = emptyList(),
    val javaSourceRoots: List<Path> = emptyList(),
    val classpath: List<Path> = emptyList(),
    val friendPaths: List<Path> = emptyList(),
    val jdkHome: Path? = null,
    val jvmTarget: JvmTarget? = null,
    val languageVersionSettings: LanguageVersionSettings? = null,
    val projectServices: ProjectServices.() -> Unit = {},
) {
    /**
     * Whether the module has no sources: its session only provides a project to create PSI in.
     */
    val hasNoSources: Boolean
        get() = sourceRoots.isEmpty() && sourceFiles.isEmpty() && javaSourceRoots.isEmpty()
}

/**
 * A Kotlin source file that is not on disk.
 *
 * @property name the file's name, such as `Test.kt`.
 * @property content the file's text.
 */
class InMemorySourceFile(val name: String, val content: String)
