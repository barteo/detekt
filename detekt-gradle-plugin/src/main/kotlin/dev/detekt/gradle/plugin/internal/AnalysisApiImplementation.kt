package dev.detekt.gradle.plugin.internal

import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ModuleDependency

private const val KOTLIN_GROUP = "org.jetbrains.kotlin"

/**
 * The modules of the default Kotlin Analysis API implementation that detekt brings transitively. They are removed from
 * the detekt classpath when another implementation is declared in the `detektAnalysisApi` configuration. The Analysis
 * API surface modules, which detekt is compiled against, are not part of this list.
 */
internal val defaultAnalysisApiImplementationModules: List<String> = listOf(
    "kotlin-analysis-api-implementation",
    "kotlin-analysis-api-standalone-implementation",
    "kotlin-analysis-api-intellij-implementation-components",
    "kotlin-analysis-api-platform-interface",
    "kotlin-analysis-api-fir-diagnostics",
)

/**
 * Excludes the default Analysis API implementation modules from the dependencies of this configuration when
 * [analysisApi] has dependencies, so that its dependencies replace the default implementation.
 *
 * The excludes are added to each dependency of this configuration rather than to the configuration, so they don't
 * apply to the dependencies of [analysisApi]: a replacement may be published under the same coordinates as a default
 * module, for example a fork or another version of `kotlin-analysis-api-implementation`.
 */
internal fun Configuration.excludeDefaultAnalysisApiImplementationIfReplaced(analysisApi: Configuration) {
    withDependencies { dependencies ->
        if (analysisApi.allDependencies.isEmpty()) return@withDependencies

        dependencies.filterIsInstance<ModuleDependency>().forEach { dependency ->
            defaultAnalysisApiImplementationModules.forEach { module ->
                dependency.exclude(mapOf("group" to KOTLIN_GROUP, "module" to module))
            }
        }
    }
}
