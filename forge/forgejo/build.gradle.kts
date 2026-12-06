import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    alias(libs.plugins.test.retry)
    alias(libs.plugins.forgeline.jvm.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

dependencies {
    api(projects.forge.common)
    api(libs.ktor.client.core)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

val preparedSpec = layout.buildDirectory.file("spec/forgejo.json")

val prepareSpec = tasks.register("prepareSpec") {
    val source = layout.projectDirectory.file("spec/forgejo.swagger.json")
    val target = preparedSpec
    inputs.file(source)
    outputs.file(target)
    doLast {
        val tree = JsonSlurper().parse(source.asFile) as Map<*, *>
        fun dropEnums(node: Any?) {
            when (node) {
                is MutableMap<*, *> -> {
                    node.remove("enum")
                    node.values.forEach(::dropEnums)
                }
                is List<*> -> node.forEach(::dropEnums)
            }
        }
        dropEnums(tree["definitions"])
        target.get().asFile.apply { parentFile.mkdirs() }.writeText(JsonOutput.toJson(tree))
    }
}

val generatedApi = layout.buildDirectory.dir("generated/openapi")

tasks.named<GenerateTask>("openApiGenerate") {
    dependsOn(prepareSpec)
    generatorName.set("kotlin")
    inputSpec.set(preparedSpec)
    outputDir.set(generatedApi)
    packageName.set("fr.arthurbrugiere.forgeline.forge.forgejo.api")
    modelPackage.set("fr.arthurbrugiere.forgeline.forge.forgejo.api")
    globalProperties.set(mapOf("models" to "", "modelDocs" to "false", "modelTests" to "false"))
    typeMappings.set(mapOf("AnyType" to "JsonElement", "object" to "JsonElement"))
    importMappings.set(mapOf("JsonElement" to "kotlinx.serialization.json.JsonElement"))
    configOptions.set(
        mapOf(
            "library" to "jvm-ktor",
            "serializationLibrary" to "kotlinx_serialization",
            "dateLibrary" to "string",
            "modelMutable" to "false",
            "sourceFolder" to "src/main/kotlin",
        ),
    )
}

kotlin.sourceSets.named("main") { kotlin.srcDir(generatedApi.map { it.dir("src/main/kotlin") }) }

tasks.named("compileKotlin") { dependsOn("openApiGenerate") }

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
                    environment("CODEBERG_LIVE_TOKEN", providers.environmentVariable("CODEBERG_LIVE_TOKEN").getOrElse(""))
                    environment("CODEBERG_LIVE_WRITES", providers.environmentVariable("CODEBERG_LIVE_WRITES").getOrElse(""))
                    outputs.upToDateWhen { false }
                    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
                    extensions.configure<org.gradle.testretry.TestRetryTaskExtension> { maxRetries.set(2) }
                }
            }
        }
    }
}
