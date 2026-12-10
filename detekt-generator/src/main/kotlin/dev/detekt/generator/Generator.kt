package dev.detekt.generator

import com.intellij.openapi.util.Disposer
import dev.detekt.analysis.engine.AnalysisEngine
import dev.detekt.analysis.engine.AnalysisModule
import dev.detekt.generator.collection.DetektCollector
import java.io.PrintStream
import java.nio.file.Path
import kotlin.time.measureTime

class Generator(
    private val inputPaths: List<Path>,
    documentationPath: Path?,
    configPath: Path?,
    private val outPrinter: PrintStream,
) {
    private val collector = DetektCollector()
    private val printer = DetektPrinter(documentationPath, configPath, outPrinter)

    fun execute() {
        val time = measureTime {
            val disposable = Disposer.newDisposable()
            try {
                AnalysisEngine.load()
                    .openSession(disposable, AnalysisModule(moduleName = "source", sourceRoots = inputPaths))
                    .ktFiles
                    .forEach(collector::visit)

                printer.print(collector.items)
            } finally {
                Disposer.dispose(disposable)
            }
        }

        outPrinter.println("\nGenerated all detekt documentation in $time.")
    }
}
