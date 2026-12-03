package dev.detekt.gradle

import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.plugin.DetektPlugin
import dev.detekt.gradle.testkit.DslGradleRunner
import dev.detekt.gradle.testkit.ProjectLayout
import org.assertj.core.api.Assertions.assertThat
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.repositories
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper
import org.junit.jupiter.api.Test

class DetektAnalysisEngineSpec {

    @Test
    fun `selects no analysis engine by default`() {
        val project = runner { /* no-op */ }.buildProject()

        assertThat(project.argumentsOf("detektMain")).doesNotContain("--analysis-engine")
        assertThat(project.argumentsOf("detektBaselineMain"))
            .doesNotContain("--analysis-engine")
    }

    @Test
    fun `passes the analysis engine of the extension to the tasks`() {
        val project = runner {
            extensions.getByType(DetektExtension::class.java).analysisEngine.set("custom")
        }.buildProject()

        assertThat(project.argumentsOf("detektMain")).contains("--analysis-engine custom")
        assertThat(project.argumentsOf("detektBaselineMain"))
            .contains("--analysis-engine custom")
    }

    @Test
    fun `passes the analysis engine of a task`() {
        val project = runner {
            tasks.named("detektTest", Detekt::class.java) { it.analysisEngine.set("custom") }
        }.buildProject()

        assertThat(project.argumentsOf("detektTest")).contains("--analysis-engine custom")
        assertThat(project.argumentsOf("detektMain")).doesNotContain("--analysis-engine")
    }

    private fun runner(configure: Project.() -> Unit) =
        DslGradleRunner(
            projectLayout = ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1),
            buildFileName = "build.gradle.kts",
            projectScript = {
                apply<KotlinPluginWrapper>()
                apply<DetektPlugin>()
                repositories {
                    mavenCentral()
                }
                configure()
            },
        ).also(DslGradleRunner::setupProject)
}

private fun Project.argumentsOf(path: String): String =
    when (val task = tasks.getByPath(path)) {
        is Detekt -> task.arguments
        is DetektCreateBaselineTask -> task.arguments
        else -> error("$path is a ${task::class.java}, not a detekt task")
    }.joinToString(" ")
