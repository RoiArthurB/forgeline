plugins {
    alias(libs.plugins.forgeline.jvm.library)
}

// Tests that guard build, CI and test-suite invariants: each one exists because breaking it
// once caused a real bug. They read repository files, which are declared as inputs.
val repoRoot: File = rootDir
tasks.test {
    systemProperty("forgeline.repoRoot", repoRoot.absolutePath)
    inputs.files(
        fileTree(repoRoot) {
            include(".github/**", "site/index.html", "app/build.gradle.kts", "gradle.properties", "gradle/*.properties", "build-logic/convention/src/**", "tools/release/**", "docs/DISTRIBUTION.md")
            include("**/src/test/**/*.kt", "forge/forgejo/src/liveTest/**/LiveHttp.kt")
            include("app/src/main/**/*.kt", "core/ui/src/main/**/*.kt")
            exclude("**/build/**", ".gradle/**", "config-checks/**")
        },
    ).withPathSensitivity(PathSensitivity.RELATIVE)
}
