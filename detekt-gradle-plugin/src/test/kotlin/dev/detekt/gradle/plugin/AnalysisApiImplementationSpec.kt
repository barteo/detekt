package dev.detekt.gradle.plugin

import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.assertj.core.api.Assertions.assertThat
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipOutputStream

class AnalysisApiImplementationSpec {

    @TempDir
    lateinit var tempDir: File

    private val defaultImplementation = listOf(
        "org.jetbrains.kotlin:kotlin-analysis-api-implementation:$KOTLIN",
        "org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$KOTLIN",
        "org.jetbrains.kotlin:kotlin-analysis-api-intellij-implementation-components:$KOTLIN",
        "org.jetbrains.kotlin:kotlin-analysis-api-platform-interface:$KOTLIN",
        "org.jetbrains.kotlin:kotlin-analysis-api-fir-diagnostics:$KOTLIN",
    )

    private val surface = listOf(
        "org.jetbrains.kotlin:kotlin-analysis-api-surface:$KOTLIN",
        "org.jetbrains.kotlin:kotlin-analysis-api-standalone-surface:$KOTLIN",
    )

    @Test
    fun `resolves the default Analysis API implementation when no other is configured`() {
        val project = buildProject()

        assertThat(project.resolvedModules(CONFIGURATION_DETEKT))
            .containsExactlyInAnyOrderElementsOf(listOf(DETEKT_CLI) + defaultImplementation + surface)
        assertThat(project.detektClasspathFileNames())
            .contains("kotlin-analysis-api-implementation-$KOTLIN.jar")
            .contains("kotlin-analysis-api-standalone-implementation-$KOTLIN.jar")
    }

    @Test
    fun `replaces the default implementation with the one declared in the detekt extension`() {
        val project = buildProject()
        project.configure<DetektExtension> {
            dependencies {
                it.analysisApi.add(FORK)
            }
        }

        assertThat(project.resolvedModules(CONFIGURATION_DETEKT))
            .containsExactlyInAnyOrderElementsOf(listOf(DETEKT_CLI, FORK) + surface)
        assertThat(project.detektClasspathFileNames())
            .contains("analysis-api-fork-1.0.jar", "kotlin-analysis-api-surface-$KOTLIN.jar")
            .noneMatch { it.startsWith("kotlin-analysis-api-implementation") }
            .noneMatch { it.startsWith("kotlin-analysis-api-standalone-implementation") }
    }

    @Test
    fun `replaces the default implementation with another version declared in the detektAnalysisApi configuration`() {
        val project = buildProject()
        project.dependencies.add(
            CONFIGURATION_DETEKT_ANALYSIS_API,
            "org.jetbrains.kotlin:kotlin-analysis-api-implementation:$OTHER_KOTLIN"
        )
        project.dependencies.add(
            CONFIGURATION_DETEKT_ANALYSIS_API,
            "org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$OTHER_KOTLIN"
        )

        assertThat(project.resolvedModules(CONFIGURATION_DETEKT)).containsExactlyInAnyOrder(
            DETEKT_CLI,
            "org.jetbrains.kotlin:kotlin-analysis-api-implementation:$OTHER_KOTLIN",
            "org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$OTHER_KOTLIN",
            "org.jetbrains.kotlin:kotlin-analysis-api-intellij-implementation-components:$OTHER_KOTLIN",
            "org.jetbrains.kotlin:kotlin-analysis-api-platform-interface:$OTHER_KOTLIN",
            "org.jetbrains.kotlin:kotlin-analysis-api-fir-diagnostics:$OTHER_KOTLIN",
            "org.jetbrains.kotlin:kotlin-analysis-api-surface:$KOTLIN",
            "org.jetbrains.kotlin:kotlin-analysis-api-standalone-surface:$KOTLIN",
        )
    }

    @Test
    fun `keeps a detekt plugin from bringing the default implementation back`() {
        val project = buildProject()
        project.dependencies.add(CONFIGURATION_DETEKT_PLUGINS, PLUGIN)
        project.dependencies.add(CONFIGURATION_DETEKT_ANALYSIS_API, FORK)

        assertThat(project.resolvedModules(CONFIGURATION_DETEKT_PLUGINS))
            .containsExactlyInAnyOrderElementsOf(listOf(PLUGIN) + surface.take(1))
    }

    @Test
    fun `leaves a detekt plugin's dependencies unchanged when no other implementation is configured`() {
        val project = buildProject()
        project.dependencies.add(CONFIGURATION_DETEKT_PLUGINS, PLUGIN)

        assertThat(project.resolvedModules(CONFIGURATION_DETEKT_PLUGINS))
            .contains(PLUGIN, "org.jetbrains.kotlin:kotlin-analysis-api-implementation:$KOTLIN")
    }

    private fun buildProject(): Project {
        val repository = createRepository()
        val project = ProjectBuilder.builder().withProjectDir(File(tempDir, "project")).build()
        project.apply<DetektPlugin>()
        project.repositories.maven { it.url = repository.toURI() }
        project.configure<DetektExtension> { toolVersion.set(DETEKT_VERSION) }
        return project
    }

    private fun Project.resolvedModules(configuration: String): List<String> =
        configurations.getByName(configuration)
            .incoming
            .resolutionResult
            .allComponents
            .mapNotNull { it.id as? ModuleComponentIdentifier }
            .map { it.displayName }

    private fun Project.detektClasspathFileNames(): List<String> =
        (tasks.getByName(DetektPlugin.DETEKT_TASK_NAME) as Detekt).detektClasspath.files.map { it.name }

    /** Creates a Maven repository that mimics the published module graph of detekt and the Analysis API. */
    private fun createRepository(): File {
        val repository = File(tempDir, "repository")
        fun module(coordinates: String, vararg dependencies: Pair<String, String>) {
            val (group, name, version) = coordinates.split(":")
            val dir = File(repository, "${group.replace('.', '/')}/$name/$version").apply { mkdirs() }
            val dependencyXml = dependencies.joinToString("\n") { (dependency, scope) ->
                val (depGroup, depName, depVersion) = dependency.split(":")
                """
                    <dependency>
                      <groupId>$depGroup</groupId>
                      <artifactId>$depName</artifactId>
                      <version>$depVersion</version>
                      <scope>$scope</scope>
                    </dependency>
                """.trimIndent()
            }
            File(dir, "$name-$version.pom").writeText(
                """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <project xmlns="http://maven.apache.org/POM/4.0.0">
                      <modelVersion>4.0.0</modelVersion>
                      <groupId>$group</groupId>
                      <artifactId>$name</artifactId>
                      <version>$version</version>
                      <dependencies>
                    DEPENDENCIES
                      </dependencies>
                    </project>
                """.trimIndent().replace("DEPENDENCIES", dependencyXml)
            )
            ZipOutputStream(File(dir, "$name-$version.jar").outputStream()).use { it.finish() }
        }

        listOf(KOTLIN, OTHER_KOTLIN).forEach { version ->
            fun aa(name: String) = "org.jetbrains.kotlin:kotlin-analysis-api-$name:$version"
            module(aa("surface"))
            module(aa("standalone-surface"), aa("surface") to "compile")
            module(aa("platform-interface"), aa("surface") to "compile")
            module(aa("intellij-implementation-components"))
            module(aa("fir-diagnostics"), aa("surface") to "compile")
            module(
                aa("implementation"),
                aa("surface") to "compile",
                aa("platform-interface") to "compile",
                aa("intellij-implementation-components") to "compile",
                aa("fir-diagnostics") to "compile",
            )
            module(
                aa("standalone-implementation"),
                aa("standalone-surface") to "compile",
                aa("implementation") to "runtime",
            )
        }

        fun aa(name: String) = "org.jetbrains.kotlin:kotlin-analysis-api-$name:$KOTLIN"
        module(
            DETEKT_CLI,
            aa("surface") to "compile",
            aa("implementation") to "runtime",
            aa("standalone-surface") to "runtime",
            aa("standalone-implementation") to "runtime",
        )
        module(FORK, aa("surface") to "compile")
        module(PLUGIN, aa("surface") to "compile", aa("implementation") to "runtime")
        return repository
    }

    private companion object {
        const val KOTLIN = "2.5.0"
        const val OTHER_KOTLIN = "2.4.0"
        const val DETEKT_VERSION = "1.0.0-test"
        const val DETEKT_CLI = "dev.detekt:detekt-cli:$DETEKT_VERSION"
        const val FORK = "com.example:analysis-api-fork:1.0"
        const val PLUGIN = "com.example:detekt-plugin:1.0"
    }
}
