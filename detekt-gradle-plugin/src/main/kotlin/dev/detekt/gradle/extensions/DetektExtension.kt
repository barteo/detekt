package dev.detekt.gradle.extensions

import org.gradle.api.Action
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested

@Suppress("ComplexInterface")
interface DetektExtension {

    val toolVersion: Property<String>

    val ignoreFailures: Property<Boolean>

    val failOnSeverity: Property<FailOnSeverity>

    val reportsDir: DirectoryProperty

    val source: ConfigurableFileCollection

    val baseline: RegularFileProperty

    val basePath: DirectoryProperty

    val config: ConfigurableFileCollection

    val debug: Property<Boolean>

    val parallel: Property<Boolean>

    val allRules: Property<Boolean>

    val buildUponDefaultConfig: Property<Boolean>

    val disableDefaultRuleSets: Property<Boolean>

    val autoCorrect: Property<Boolean>

    /**
     * The id of the analysis engine to analyze with. By default, the only engine on detekt's classpath, or
     * `standalone`, the Kotlin Analysis API's standalone session, if there are several.
     *
     * An engine other than the default one replaces `dev.detekt:detekt-kotlin-analysis-engine-standalone` in the
     * `detekt` configuration, as the engine's documentation describes.
     */
    val analysisEngine: Property<String>

    /**
     * List of Android build variants for which no detekt task should be created.
     *
     * This is a combination of build types and flavors, such as fooDebug or barRelease.
     */
    val ignoredVariants: ListProperty<String>

    /**
     * List of Android build types for which no detekt task should be created.
     */
    val ignoredBuildTypes: ListProperty<String>

    /**
     * List of Android build flavors for which no detekt task should be created
     */
    val ignoredFlavors: ListProperty<String>

    @get:Nested
    val dependencies: DetektDependencies

    fun dependencies(action: Action<in DetektDependencies>) {
        action.execute(dependencies)
    }
}
