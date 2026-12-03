package dev.detekt.analysis.engine

import com.intellij.openapi.Disposable
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalStateException
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class AnalysisEngineSpec {

    @Nested
    inner class `selecting an engine` {

        private val default = FakeEngine(AnalysisEngine.DEFAULT_ID)
        private val other = FakeEngine("other")

        @Test
        fun `selects the engine with the requested id`() {
            assertThat(select(listOf(default, other), "other")).isSameAs(other)
        }

        @Test
        fun `selects the only engine without an id`() {
            assertThat(select(listOf(other), null)).isSameAs(other)
        }

        @Test
        fun `selects the default engine among several without an id`() {
            assertThat(select(listOf(other, default), null)).isSameAs(default)
        }

        @Test
        fun `fails for an id that no engine has`() {
            assertThatIllegalStateException()
                .isThrownBy { select(listOf(other, default), "missing") }
                .withMessage(
                    "Analysis engine 'missing' was requested, but it is not on the class path. Available engines: " +
                        "other, standalone."
                )
        }

        @Test
        fun `fails for an id without engines`() {
            assertThatIllegalStateException()
                .isThrownBy { select(emptyList(), "missing") }
                .withMessage(
                    "Analysis engine 'missing' was requested, but there is no analysis engine on the class path."
                )
        }

        @Test
        fun `fails for an id that several engines have`() {
            assertThatIllegalStateException()
                .isThrownBy { select(listOf(other, FakeEngine("other")), "other") }
                .withMessage("There are 2 analysis engines named 'other' on the class path.")
        }

        @Test
        fun `fails without engines`() {
            assertThatIllegalStateException()
                .isThrownBy { select(emptyList(), null) }
                .withMessageStartingWith("There is no analysis engine on the class path.")
        }

        @Test
        fun `fails for several engines without the default one and without an id`() {
            assertThatIllegalStateException()
                .isThrownBy { select(listOf(other, FakeEngine("third")), null) }
                .withMessage(
                    "There are several analysis engines on the class path (other, third). Select one with " +
                        "--analysis-engine or the detekt.analysis.engine system property."
                )
        }
    }

    @Nested
    inner class `loading an engine` {

        @Test
        fun `loads the engines registered as services`() {
            assertThat(AnalysisEngine.load("other")).isInstanceOf(OtherEngine::class.java)
            assertThat(AnalysisEngine.load()).isInstanceOf(DefaultEngine::class.java)
        }

        @Test
        fun `loads the engine the system property selects`() {
            val previous = System.setProperty(AnalysisEngine.PROPERTY, "other")
            try {
                assertThat(AnalysisEngine.load()).isInstanceOf(OtherEngine::class.java)
                assertThat(AnalysisEngine.load(AnalysisEngine.DEFAULT_ID)).isInstanceOf(DefaultEngine::class.java)
            } finally {
                if (previous == null) {
                    System.clearProperty(AnalysisEngine.PROPERTY)
                } else {
                    System.setProperty(AnalysisEngine.PROPERTY, previous)
                }
            }
        }
    }
}

open class FakeEngine(override val id: String) : AnalysisEngine {
    override fun openSession(parentDisposable: Disposable, module: AnalysisModule): AnalysisSession =
        throw UnsupportedOperationException()
}

class DefaultEngine : FakeEngine(AnalysisEngine.DEFAULT_ID)

class OtherEngine : FakeEngine("other")
