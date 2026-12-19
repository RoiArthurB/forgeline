pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "forgeline"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":baselineprofile")
include(":core:model")
include(":core:data")
include(":core:ui")
include(":core:forge")
include(":core:markdown")
include(":forge:common")
include(":forge:github")
include(":forge:forgejo")
include(":forge:gitlab")
include(":forge:tangled")
include(":forge:sourcehut")
include(":config-checks")
include(":core:testing")
include(":tools:trending")
include(":tools:benchmarks")
