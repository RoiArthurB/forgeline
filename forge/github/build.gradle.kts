plugins {
    alias(libs.plugins.test.retry)
    alias(libs.plugins.forgeline.jvm.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.apollo)
}

dependencies {
    api(projects.forge.common)
    api(libs.ktor.client.core)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jsoup)
    implementation(libs.apollo.api)

    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

apollo {
    service("github") {
        packageName.set("fr.arthurbrugiere.forgeline.forge.github.graphql")
        mapScalarToKotlinString("DateTime")
        mapScalarToKotlinString("URI")
        mapScalarToKotlinString("HTML")
        mapScalarToKotlinString("GitObjectID")
        mapScalarToKotlinString("BigInt")
        mapScalarToKotlinString("Date")
    }
}

testing {
    suites {
        register<JvmTestSuite>("liveTest") {
            useJUnit(libs.versions.junit)
            dependencies {
                implementation(project())
                implementation(libs.truth)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
            }
            targets.all {
                testTask.configure {
                    environment("LIVE_TEST_PAT", providers.environmentVariable("LIVE_TEST_PAT").getOrElse(""))
                    environment("GITHUB_READ_TOKEN", providers.environmentVariable("GITHUB_READ_TOKEN").getOrElse(""))
                    environment("GITHUB_LIVE_WRITES", providers.environmentVariable("GITHUB_LIVE_WRITES").getOrElse(""))
                    outputs.upToDateWhen { false }
                    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
                    extensions.configure<org.gradle.testretry.TestRetryTaskExtension> { maxRetries.set(2) }
                }
            }
        }
    }
}
