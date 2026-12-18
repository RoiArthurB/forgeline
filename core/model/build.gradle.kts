plugins {
    alias(libs.plugins.forgeline.jvm.library)
}

dependencies {
    implementation(libs.snakeyaml.engine)
    implementation(libs.java.diff.utils)
}
