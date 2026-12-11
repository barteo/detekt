// Probe prints what stock detekt-cli's Analysis API session resolves in a
// set of sources: for each name and call, the symbol it resolves to, its
// origin and where it is declared, and each file's diagnostics. It builds
// the session as stock detekt-cli, built from detekt's main
// (kc/bench/vs-stock.sh), does (one source module), or, with
// -Ddetekt.fragments=common=DIR;jvm=DIR:common, a source module per
// fragment as kc/bench/stock-mpp does. It shows the Analysis API's rules
// where kc should follow them (kc/detekt.md, Differences).
//
//	kotlinc -cp detekt-cli-<version>-all.jar -opt-in=org.jetbrains.kotlin.analysis.api.KaExperimentalApi -d out Probe.kt
//	java -cp out:detekt-cli-<version>-all.jar ProbeKt CLASSPATH JDK_HOME ROOT...
@file:OptIn(org.jetbrains.kotlin.analysis.api.KaExperimentalApi::class, org.jetbrains.kotlin.analysis.api.KaPlatformInterface::class)

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall
import org.jetbrains.kotlin.analysis.api.resolution.KaErrorCallInfo
import org.jetbrains.kotlin.analysis.api.resolution.KaSuccessCallInfo
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.psiUtil.startOffset
import kotlin.io.path.Path

fun main(args: Array<String>) {
    val classpath = args[0].split(':').filter { it.isNotEmpty() }.map { Path(it) }
    val jdkHome = Path(args[1])
    val roots = args.drop(2)
    val fragments = System.getProperty("detekt.fragments").orEmpty().split(';').filter { it.isNotBlank() }.map { f ->
        val (name, rest) = f.split('=', limit = 2)
        val parts = rest.split(':')
        Triple(name, parts[0], parts.drop(1))
    }
    val lvs = LanguageVersionSettingsImpl(
        LanguageVersion.LATEST_STABLE, ApiVersion.LATEST_STABLE,
        specificFeatures = if (fragments.isEmpty()) emptyMap() else mapOf(LanguageFeature.MultiPlatformProjects to LanguageFeature.State.ENABLED),
    )
    val disposable = Disposer.newDisposable()
    val modules = ArrayList<KaSourceModule>()
    buildStandaloneAnalysisAPISession(disposable) {
        buildKtModuleProvider {
            val target = JvmPlatforms.defaultJvmPlatform
            platform = target
            val jdk = buildKtSdkModule {
                addBinaryRootsFromJdkHome(jdkHome, isJre = false)
                platform = target
                libraryName = "jdk"
            }
            val deps = buildKtLibraryModule {
                platform = target
                addBinaryRoots(classpath)
                libraryName = "regularDependencies"
            }
            if (fragments.isEmpty()) {
                val m = buildKtSourceModule {
                    roots.forEach { addSourceRoot(Path(it)) }
                    platform = target
                    moduleName = "source"
                    addRegularDependency(jdk)
                    addRegularDependency(deps)
                    languageVersionSettings = lvs
                }
                modules += m
                addModule(m)
            } else {
                val byName = HashMap<String, KaSourceModule>()
                for ((name, root, refines) in fragments) {
                    val m = buildKtSourceModule {
                        addSourceRoot(Path(root))
                        platform = target
                        moduleName = name
                        addRegularDependency(jdk)
                        addRegularDependency(deps)
                        for (r in refines) addDependsOnDependency(byName.getValue(r))
                        languageVersionSettings = lvs
                    }
                    byName[name] = m
                    modules += m
                    addModule(m)
                }
            }
        }
    }
    val files = modules.flatMap { m -> m.psiRoots.filterIsInstance<KtFile>() }.sortedBy { it.virtualFilePath }
    for (file in files) {
        println("== ${file.virtualFilePath}")
        analyze(file) {
            for (d in file.collectDiagnostics(KaDiagnosticCheckerFilter.ONLY_COMMON_CHECKERS)) {
                println("  diag ${where(d.psi as? KtElement ?: file)} ${d.severity} ${d.factoryName}: ${d.defaultMessage.lines().first()}")
            }
        }
        file.accept(object : KtTreeVisitorVoid() {
            override fun visitCallExpression(expression: KtCallExpression) {
                super.visitCallExpression(expression)
                analyze(expression) {
                    val text = when (val info = expression.resolveToCall()) {
                        is KaSuccessCallInfo -> (info.call as? KaCallableMemberCall<*, *>)?.symbol?.let { describe(it) } ?: info.call.toString()
                        is KaErrorCallInfo -> "ERROR ${info.diagnostic.factoryName} candidates=${info.candidateCalls.size}"
                        null -> "null"
                    }
                    println("  call ${where(expression)} ${expression.calleeExpression?.text} -> $text : ${expression.expressionType}")
                }
            }

            override fun visitReferenceExpression(expression: org.jetbrains.kotlin.psi.KtReferenceExpression) {
                super.visitReferenceExpression(expression)
                if (expression !is KtNameReferenceExpression || expression.parent is KtCallExpression) return
                analyze(expression) {
                    val s = expression.mainReference.resolveToSymbol()
                    println("  name ${where(expression)} ${expression.text} -> ${s?.let { describe(it) } ?: "unresolved"}")
                }
            }
        })
    }
    Disposer.dispose(disposable)
    // The session leaves threads running.
    kotlin.system.exitProcess(0)
}

fun where(e: KtElement): String {
    val doc = e.containingFile.viewProvider.document
    val off = e.startOffset
    val line = doc?.getLineNumber(off) ?: -1
    val col = if (doc != null) off - doc.getLineStartOffset(line) + 1 else -1
    return "${e.containingFile.name}:${line + 1}:$col"
}

fun describe(s: KaSymbol): String {
    val psi = s.psi
    val at = (psi as? KtElement)?.let { where(it) } ?: psi?.containingFile?.name ?: "-"
    return "${s::class.simpleName} ${s.origin} @ $at"
}
