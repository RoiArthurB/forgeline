plugins {
    alias(libs.plugins.forgeline.jvm.library)
}

dependencies {
    api(projects.core.model)
    implementation(libs.snakeyaml.engine)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.jsoup)

    testImplementation(libs.kotlinx.coroutines.test)
}
