plugins {
    alias(libs.plugins.test.retry)
    alias(libs.plugins.forgeline.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(projects.forge.common)
    api(libs.ktor.client.core)
    implementation(projects.forge.forgejo)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.truth)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

testing {
    suites {
        register<JvmTestSuite>("liveTest") {
            useJUnit(libs.versions.junit)
            dependencies {
                implementation(project())
                implementation(libs.truth)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
            }
            targets.all {
                testTask.configure {
                    environment("GITLAB_LIVE_TOKEN", providers.environmentVariable("GITLAB_LIVE_TOKEN").getOrElse(""))
                    environment("GITLAB_LIVE_WRITES", providers.environmentVariable("GITLAB_LIVE_WRITES").getOrElse(""))
                    outputs.upToDateWhen { false }
                    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
                    extensions.configure<org.gradle.testretry.TestRetryTaskExtension> { maxRetries.set(2) }
                }
            }
        }
    }
}
