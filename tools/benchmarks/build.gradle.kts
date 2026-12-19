plugins {
    alias(libs.plugins.forgeline.jvm.library)
    alias(libs.plugins.jmh)
}

dependencies {
    jmh(projects.core.forge)
    jmh(projects.forge.github)
    jmh(projects.forge.forgejo)
    jmh(libs.ktor.client.mock)
    jmh(libs.kotlinx.coroutines.core)
    jmh(libs.jetbrains.markdown)
    jmh(libs.jmh.core)
    jmh(libs.jmh.generator)
}

sourceSets.named("jmh") {
    resources.srcDirs(
        file("../../forge/github/src/test/resources"),
        file("../../forge/forgejo/src/test/resources"),
        file("../../core/forge/src/test/resources"),
        file("../../core/markdown/src/test/resources"),
    )
}

jmh {
    jmhVersion = libs.versions.jmh
    fork = 1
    warmupIterations = 3
    warmup = "1s"
    iterations = 5
    timeOnIteration = "1s"
    benchmarkMode = listOf("avgt")
    timeUnit = "us"
    resultFormat = "JSON"
    includes = providers.gradleProperty("benchmarks").map { listOf(it) }.orElse(emptyList())
}
