package dev.detekt.gradle.extensions

import org.gradle.api.artifacts.dsl.Dependencies
import org.gradle.api.artifacts.dsl.DependencyCollector

interface DetektDependencies : Dependencies {
    val plugin: DependencyCollector

    /**
     * Another implementation of the Kotlin Analysis API to run detekt on, for example a fork or a build of another
     * Kotlin version. It is added to the `detektAnalysisApi` configuration.
     *
     * When at least one dependency is declared here, the default Analysis API implementation modules that detekt
     * brings (`org.jetbrains.kotlin:kotlin-analysis-api-implementation`,
     * `kotlin-analysis-api-standalone-implementation`, `kotlin-analysis-api-intellij-implementation-components`,
     * `kotlin-analysis-api-platform-interface` and `kotlin-analysis-api-fir-diagnostics`) are removed from the
     * detekt classpath and these dependencies are used instead. The Analysis API surface modules stay.
     *
     * The replacement must provide the classes of all the removed modules, directly or through its own dependencies,
     * and must be binary-compatible with the Analysis API surface version detekt was compiled against.
     */
    val analysisApi: DependencyCollector
}
