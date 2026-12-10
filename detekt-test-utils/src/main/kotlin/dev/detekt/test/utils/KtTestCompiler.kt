package dev.detekt.test.utils

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.pom.PomModel
import com.intellij.pom.tree.TreeAspect
import com.intellij.psi.util.PsiUtilCore
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.parser.DetektPomModel
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * Test compiler extends kt compiler and adds ability to compile from text content.
 */
internal object KtTestCompiler {
    val project: Project = createProject()
    private val psiFileFactory = KtPsiFactory(project, markGenerated = false)

    fun createKtFile(@Language("kotlin") content: String, path: Path): KtFile =
        psiFileFactory.createPhysicalFile(path.name, StringUtil.convertLineSeparators(content))

    fun compile(path: Path): KtFile {
        require(path.isRegularFile()) { "Given path '$path' should be a regular file!" }

        val virtualFile = requireNotNull(VirtualFileManager.getInstance().findFileByNioPath(path)) {
            "$path cannot be retrieved as a VirtualFile"
        }

        return requireNotNull(PsiUtilCore.getPsiFile(project, virtualFile) as? KtFile) {
            "$path is not a Kotlin file"
        }
    }
}

/** An IntelliJ project for PSI: that of a session without sources, which lasts as long as the JVM. */
private fun createProject(): Project =
    AnalysisEngine.load().openSession(
        Disposer.newDisposable(),
        AnalysisModule(moduleName = "test") {
            // Required for autocorrect support
            register(TreeAspect::class.java)
            register(PomModel::class.java, DetektPomModel(project))
        },
    ).project
