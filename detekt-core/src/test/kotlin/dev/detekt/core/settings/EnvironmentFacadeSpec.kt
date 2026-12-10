package dev.detekt.core.settings

import dev.detekt.core.createNullLoggingSpec
import dev.detekt.tooling.api.InvalidConfig
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

class EnvironmentFacadeSpec {

    @Test
    fun `analyzes with the selected engine`(@TempDir root: Path) {
        root.resolve("Test.kt").writeText("class Test")
        val spec = createNullLoggingSpec {
            project { inputPaths = listOf(root) }
            compiler { analysisEngine = "standalone" }
        }

        EnvironmentFacade(spec.projectSpec, spec.compilerSpec, spec.loggingSpec).use { environment ->
            assertThat(environment.ktFiles.map { it.name }).containsExactly("Test.kt")
        }
    }

    @Test
    fun `fails for an engine that is not on the classpath`(@TempDir root: Path) {
        val spec = createNullLoggingSpec {
            project { inputPaths = listOf(root) }
            compiler { analysisEngine = "missing" }
        }

        EnvironmentFacade(spec.projectSpec, spec.compilerSpec, spec.loggingSpec).use { environment ->
            assertThatExceptionOfType(InvalidConfig::class.java)
                .isThrownBy { environment.ktFiles }
                .withMessage(
                    "Analysis engine 'missing' was requested, but it is not on the class path. Available engines: " +
                        "standalone."
                )
        }
    }
}
