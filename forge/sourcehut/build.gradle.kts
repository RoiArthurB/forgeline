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
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.apollo.api)

    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

apollo {
    service("gitsrht") {
        packageName.set("fr.arthurbrugiere.forgeline.forge.sourcehut.graphql")
        mapScalarToKotlinString("Time")
        mapScalarToKotlinString("Cursor")
        mapScalarToKotlinString("URL")
    }
    service("todosrht") {
        srcDir("src/main/todo-graphql")
        packageName.set("fr.arthurbrugiere.forgeline.forge.sourcehut.todo")
        mapScalarToKotlinString("Time")
        mapScalarToKotlinString("Cursor")
        mapScalarToKotlinString("URL")
        mapScalarToKotlinString("Upload")
    }
    service("buildssrht") {
        srcDir("src/main/builds-graphql")
        packageName.set("fr.arthurbrugiere.forgeline.forge.sourcehut.builds")
        mapScalarToKotlinString("Time")
        mapScalarToKotlinString("Cursor")
        mapScalarToKotlinString("Binary")
        mapScalarToKotlinString("File")
    }
    service("listssrht") {
        srcDir("src/main/lists-graphql")
        packageName.set("fr.arthurbrugiere.forgeline.forge.sourcehut.lists")
        mapScalarToKotlinString("Time")
        mapScalarToKotlinString("Cursor")
        mapScalarToKotlinString("URL")
        mapScalarToKotlinString("Upload")
        mapScalarToKotlinString("ConfirmationToken")
    }
    service("metasrht") {
        srcDir("src/main/meta-graphql")
        packageName.set("fr.arthurbrugiere.forgeline.forge.sourcehut.meta")
        mapScalarToKotlinString("Time")
        mapScalarToKotlinString("Cursor")
        mapScalarToKotlinString("URL")
        mapScalarToKotlinString("Upload")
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
            }
            targets.all {
                testTask.configure {
                    environment("SOURCEHUT_LIVE_TOKEN", providers.environmentVariable("SOURCEHUT_LIVE_TOKEN").getOrElse(""))
                    outputs.upToDateWhen { false }
                    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
                    extensions.configure<org.gradle.testretry.TestRetryTaskExtension> { maxRetries.set(2) }
                }
            }
        }
    }
}
