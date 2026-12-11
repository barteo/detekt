package dev.detekt.gradle

import dev.detekt.gradle.plugin.getSupportedKotlinVersion
import dev.detekt.gradle.testkit.DslTestBuilder.Companion.kotlin
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class AnalysisApiImplementationSpec {

    private val kotlinVersion = getSupportedKotlinVersion()

    /** Prints each artifact on the classpath of the `detekt` task as `<component> | <file name>`. */
    private val printDetektClasspath = """
        tasks.register("printDetektClasspath") {
            val artifacts = configurations.getByName("detekt").incoming.artifacts.resolvedArtifacts
            doLast {
                artifacts.get().forEach { println("detektClasspath: " + it.id.componentIdentifier.displayName + " | " + it.file.name) }
            }
        }
    """.trimIndent()

    @Nested
    inner class `without another implementation` {
        private val gradleRunner = kotlin().withDetektConfig(printDetektClasspath).build()

        @Test
        fun `puts the default Analysis API implementation on the detekt classpath`() {
            val classpath = gradleRunner.runTasks("printDetektClasspath").detektClasspath()

            assertThat(classpath).contains(
                "org.jetbrains.kotlin:kotlin-analysis-api-implementation:$kotlinVersion | " +
                    "kotlin-analysis-api-implementation-$kotlinVersion.jar",
                "org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$kotlinVersion | " +
                    "kotlin-analysis-api-standalone-implementation-$kotlinVersion.jar",
                "org.jetbrains.kotlin:kotlin-analysis-api-surface:$kotlinVersion | " +
                    "kotlin-analysis-api-surface-$kotlinVersion.jar",
            )
        }
    }

    @Nested
    inner class `with another implementation declared in the detekt extension` {
        private val config = """
            detekt {
                dependencies {
                    analysisApi("org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$kotlinVersion")
                }
            }
        """.trimIndent()

        private val gradleRunner = kotlin().withDetektConfig(config).build()

        @Test
        fun `adds it to the detektAnalysisApi configuration`() {
            val result = gradleRunner.runTasks("dependencies", "--configuration", "detektAnalysisApi")

            assertThat(result.output)
                .contains("org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$kotlinVersion")
        }
    }

    @Nested
    inner class `with another implementation declared as files` {
        // The replacement is the default implementation, resolved separately and declared as plain jars. detekt has to
        // run on these jars alone, because the default implementation modules are removed from its classpath.
        private val config = """
            val analysisApiReplacement = configurations.create("analysisApiReplacement") {
                isCanBeConsumed = false
                attributes {
                    attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
                    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
                    attribute(
                        TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
                        objects.named(TargetJvmEnvironment.STANDARD_JVM),
                    )
                }
            }

            dependencies {
                analysisApiReplacement("org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:$kotlinVersion")
                detektAnalysisApi(files(analysisApiReplacement))
            }

            $printDetektClasspath
        """.trimIndent()

        private val gradleRunner = kotlin().withDetektConfig(config).build()

        @Test
        fun `replaces the default implementation modules on the detekt classpath`() {
            val classpath = gradleRunner.runTasks("printDetektClasspath").detektClasspath()

            assertThat(classpath)
                .noneMatch { it.startsWith("org.jetbrains.kotlin:kotlin-analysis-api-implementation:") }
                .noneMatch { it.startsWith("org.jetbrains.kotlin:kotlin-analysis-api-standalone-implementation:") }
                .noneMatch { it.startsWith("org.jetbrains.kotlin:kotlin-analysis-api-intellij-implementation-") }
                .noneMatch { it.startsWith("org.jetbrains.kotlin:kotlin-analysis-api-platform-interface:") }
                .noneMatch { it.startsWith("org.jetbrains.kotlin:kotlin-analysis-api-fir-diagnostics:") }
                .anyMatch { it.endsWith("| kotlin-analysis-api-implementation-$kotlinVersion.jar") }
                .anyMatch { it.endsWith("| kotlin-analysis-api-standalone-implementation-$kotlinVersion.jar") }
                .contains(
                    "org.jetbrains.kotlin:kotlin-analysis-api-surface:$kotlinVersion | " +
                        "kotlin-analysis-api-surface-$kotlinVersion.jar"
                )
        }

        @Test
        fun `runs detekt on the replacement`() {
            val result = gradleRunner.runDetektTask()

            assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        }
    }

    private fun BuildResult.detektClasspath(): List<String> =
        output.lines().filter { it.startsWith("detektClasspath: ") }.map { it.removePrefix("detektClasspath: ") }
}
