plugins {
    alias(libs.plugins.forgeline.jvm.library)
}

dependencies {
    testImplementation(libs.kotlin.compiler)
}

val repoRoot: File = rootDir
tasks.test {
    systemProperty("forgeline.repoRoot", repoRoot.absolutePath)
    inputs.files(
        fileTree(repoRoot) {
            include(".github/**", "site/index.html", "app/build.gradle.kts", "gradle.properties", "gradle/*.properties", "build-logic/convention/src/**", "tools/release/**", "tools/reports/**", "docs/DISTRIBUTION.md")
            include("**/src/test/**/*.kt")
            include("app/src/main/**/*.kt", "core/ui/src/main/**/*.kt")
            exclude("**/build/**", ".gradle/**", "config-checks/**")
        },
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        fileTree(repoRoot) {
            include(listOf("kt", "kts", "xml", "yml", "toml", "properties", "pro", "graphql", "sh", "py", "js", "css", "html").map { "**/*.$it" })
            exclude("**/build/**", "**/.gradle/**", "**/.kotlin/**", "**/.idea/**", "**/.claude/**")
        },
    ).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("commented")
}
