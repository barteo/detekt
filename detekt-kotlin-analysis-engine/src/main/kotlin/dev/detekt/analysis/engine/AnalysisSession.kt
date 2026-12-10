package dev.detekt.analysis.engine

import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.psi.KtFile

/**
 * A session an [AnalysisEngine] opened: the PSI of a module's sources, which the Kotlin Analysis API can analyze.
 */
interface AnalysisSession {

    /**
     * The project the session's PSI belongs to.
     */
    val project: Project

    /**
     * The Kotlin files of the module's sources.
     */
    val ktFiles: List<KtFile>
}
