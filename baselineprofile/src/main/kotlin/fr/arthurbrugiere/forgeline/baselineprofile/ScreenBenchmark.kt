package fr.arthurbrugiere.forgeline.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalMetricApi::class)
@RunWith(AndroidJUnit4::class)
class ScreenBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val markdown = listOf("Forgeline.readmePrepare", "Forgeline.markdownParse", "Forgeline.highlightFence", "Forgeline.tokenize")

    private val code = listOf("Forgeline.highlightFile", "Forgeline.tokenize", "Forgeline.splitLines")

    @Test
    fun longReadme() = measure(markdown) { readReadme("https://github.com/sindresorhus/awesome") }

    @Test
    fun readmeFullOfCode() = measure(markdown) { readReadme("https://github.com/Kotlin/kotlinx.coroutines") }

    @Test
    fun codebergReadme() = measure(markdown) { readReadme("https://codeberg.org/forgejo/forgejo") }

    @Test
    fun thousandLineFile() = measure(code) { readCode("https://github.com/python/cpython/blob/v3.13.0/Lib/functools.py") }

    @Test
    fun fourThousandLineFile() = measure(code) { readCode("https://github.com/python/cpython/blob/v3.13.0/Lib/typing.py") }

    @Test
    fun longIssue() = measure(markdown) { readConversation("https://github.com/flutter/flutter/issues/14330") }

    private fun measure(sections: List<String>, journey: MacrobenchmarkScope.() -> Unit) = rule.measureRepeated(
        packageName = PACKAGE_NAME,
        metrics = listOf<Metric>(FrameTimingMetric(), MemoryUsageMetric(MemoryUsageMetric.Mode.Max)) +
            sections.flatMap { listOf(TraceSectionMetric(it, TraceSectionMetric.Mode.Sum), TraceSectionMetric(it, TraceSectionMetric.Mode.Max)) },
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = null,
        iterations = 3,
        setupBlock = {
            if (iteration == 0) openPastTour()
            killProcess()
        },
    ) {
        journey()
    }
}
