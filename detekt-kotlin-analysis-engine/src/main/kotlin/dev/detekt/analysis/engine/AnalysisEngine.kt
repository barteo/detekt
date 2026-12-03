package dev.detekt.analysis.engine

import com.intellij.openapi.Disposable
import java.util.ServiceLoader

/**
 * Builds the sessions detekt analyzes Kotlin code in: the PSI of the sources and the Kotlin Analysis API session that
 * rules resolve types with.
 *
 * detekt finds engines with the [ServiceLoader] pattern, so an engine registers its implementation in
 * `META-INF/services/dev.detekt.analysis.engine.AnalysisEngine`. By default, detekt uses [the engine][DEFAULT_ID]
 * built on the standalone Analysis API session in `dev.detekt:detekt-kotlin-analysis-engine-standalone`.
 *
 * An engine brings the implementation of the Analysis API that its sessions answer. A class path can hold only one
 * implementation of the Analysis API, so another engine usually replaces the default engine's artifact on the class
 * path, rather than sitting next to it.
 */
interface AnalysisEngine {

    /**
     * The name users select this engine by, with `--analysis-engine` or the [PROPERTY] system property.
     */
    val id: String

    /**
     * Opens a session that analyzes [module]. The session lives until [parentDisposable] is disposed.
     */
    fun openSession(parentDisposable: Disposable, module: AnalysisModule): AnalysisSession

    companion object {

        /**
         * The [id] of the engine built on the standalone session of the Kotlin Analysis API.
         */
        const val DEFAULT_ID: String = "standalone"

        /**
         * The system property that selects an engine when no id is passed to [load].
         */
        const val PROPERTY: String = "detekt.analysis.engine"

        /**
         * Loads the engine to analyze with from [classLoader].
         *
         * The engine is the one whose [id] is [id], or the [PROPERTY] system property when [id] is `null`. Without
         * either, it is the only engine on the class path, or the [default engine][DEFAULT_ID] if there are several.
         *
         * @throws IllegalStateException if no engine matches
         */
        @JvmStatic
        @JvmOverloads
        fun load(
            id: String? = null,
            classLoader: ClassLoader = AnalysisEngine::class.java.classLoader,
        ): AnalysisEngine {
            val engines = ServiceLoader.load(AnalysisEngine::class.java, classLoader).toList()
            return select(engines, id ?: System.getProperty(PROPERTY)?.takeIf(String::isNotBlank))
        }
    }
}

internal fun select(engines: List<AnalysisEngine>, id: String?): AnalysisEngine {
    val ids = engines.map(AnalysisEngine::id).sorted()
    if (id != null) {
        val matching = engines.filter { it.id == id }
        check(matching.isNotEmpty()) {
            if (engines.isEmpty()) {
                "Analysis engine '$id' was requested, but there is no analysis engine on the class path."
            } else {
                "Analysis engine '$id' was requested, but it is not on the class path. Available engines: " +
                    ids.joinToString() + "."
            }
        }
        check(matching.size == 1) { "There are ${matching.size} analysis engines named '$id' on the class path." }
        return matching.single()
    }
    check(engines.isNotEmpty()) {
        "There is no analysis engine on the class path. Add dev.detekt:detekt-kotlin-analysis-engine-standalone, " +
            "or another engine."
    }
    return engines.singleOrNull()
        ?: engines.singleOrNull { it.id == AnalysisEngine.DEFAULT_ID }
        ?: error(
            "There are several analysis engines on the class path (${ids.joinToString()}). Select one with " +
                "--analysis-engine or the ${AnalysisEngine.PROPERTY} system property."
        )
}
