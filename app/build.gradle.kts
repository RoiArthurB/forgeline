plugins {
    alias(libs.plugins.forgeline.android.application)
    alias(libs.plugins.forgeline.android.compose)
    alias(libs.plugins.forgeline.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "fr.arthurbrugiere.forgeline"

    defaultConfig {
        applicationId = "fr.arthurbrugiere.forgeline"
        versionCode = providers.gradleProperty("forgeline.versionCode").get().toInt()
        versionName = providers.gradleProperty("forgeline.versionName").get()
        testInstrumentationRunner = "fr.arthurbrugiere.forgeline.HiltTestRunner"

        val githubClientId = providers.gradleProperty("forgeline.githubClientId").getOrElse("").trim()
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"$githubClientId\"")
        val codebergClientId = providers.gradleProperty("forgeline.codebergClientId").getOrElse("").trim()
        buildConfigField("String", "CODEBERG_CLIENT_ID", "\"$codebergClientId\"")
        val gitlabClientId = providers.gradleProperty("forgeline.gitlabClientId").getOrElse("").trim()
        buildConfigField("String", "GITLAB_CLIENT_ID", "\"$gitlabClientId\"")
        val giteaClientId = providers.gradleProperty("forgeline.giteaClientId").getOrElse("").trim()
        buildConfigField("String", "GITEA_CLIENT_ID", "\"$giteaClientId\"")
        val codebergTrendingUrl = providers.gradleProperty("forgeline.codebergTrendingUrl").getOrElse("").trim()
        buildConfigField("String", "CODEBERG_TRENDING_URL", "\"$codebergTrendingUrl\"")
        val gitlabTrendingUrl = providers.gradleProperty("forgeline.gitlabTrendingUrl").getOrElse("").trim()
        buildConfigField("String", "GITLAB_TRENDING_URL", "\"$gitlabTrendingUrl\"")
        val giteaTrendingUrl = providers.gradleProperty("forgeline.giteaTrendingUrl").getOrElse("").trim()
        buildConfigField("String", "GITEA_TRENDING_URL", "\"$giteaTrendingUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }

    val keystorePath = providers.environmentVariable("FORGELINE_KEYSTORE_PATH")
    if (keystorePath.isPresent) {
        signingConfigs {
            create("release") {
                storeFile = file(keystorePath.get())
                storePassword = providers.environmentVariable("FORGELINE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("FORGELINE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("FORGELINE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    packaging {
        jniLibs {
            keepDebugSymbols += setOf("**/libandroidx.graphics.path.so", "**/libdatastore_shared_counter.so", "**/libonig.so", "**/liboniguruma-binding.so")
            excludes += listOf("armeabi-v7a", "x86").flatMap { abi -> listOf("lib/$abi/libonig.so", "lib/$abi/liboniguruma-binding.so") }
        }
    }
}

tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("fastlane/metadata/android/en-US/images/icon.png")).optional().withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(projects.core.data)
    implementation(projects.core.ui)
    implementation(projects.core.markdown)
    implementation(projects.forge.github)
    implementation(projects.forge.forgejo)
    implementation(projects.forge.gitlab)
    implementation(projects.forge.tangled)
    implementation(projects.forge.sourcehut)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor3)
    implementation(libs.coil.svg)
    implementation(libs.coil.gif)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.work.runtime)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(projects.baselineprofile)

    testImplementation(projects.core.testing)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.ktor.client.mock)
    kspTest(libs.hilt.compiler)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(projects.core.testing)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}
