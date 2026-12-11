package dev.detekt.test.utils

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.diagnostics.KaDiagnosticCheckerKind
import org.jetbrains.kotlin.analysis.api.diagnostics.KaSeverity
import org.jetbrains.kotlin.analysis.api.diagnostics.diagnostics
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.diagnostics.PsiDiagnosticUtils
import org.jetbrains.kotlin.psi.KtFile

/**
 * Throw an exception if the KtFile had any compilation error
 */
@OptIn(KaExperimentalApi::class)
internal fun KtFile.checkNoCompilationErrors() {
    val file = this
    val errors = analyze(file) {
        file.diagnostics()
            .withCheckers(KaDiagnosticCheckerKind.COMMON)
            .filter { it.severity == KaSeverity.ERROR }
            .map {
                val lineAndColumn = PsiDiagnosticUtils.offsetToLineAndColumn(
                    it.psi.containingFile.viewProvider.document,
                    it.psi.textOffset
                )
                "${it.severity.name} ${it.defaultMessage} (${it.psi.containingFile.name}:${lineAndColumn.line}:${lineAndColumn.column})"
            }
            .toList()
    }

    check(errors.isEmpty()) { errors.joinToString("\n") }
}
