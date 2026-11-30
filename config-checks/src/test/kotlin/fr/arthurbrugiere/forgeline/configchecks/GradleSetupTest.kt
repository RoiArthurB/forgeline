package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GradleSetupTest {
    @Test
    fun gradle_ignores_host_java_installs_and_provisions_a_full_jdk() {
        assertThat(Repo.text("gradle.properties")).contains("org.gradle.java.installations.auto-detect=false")
        assertThat(Repo.text("gradle/gradle-daemon-jvm.properties")).contains("toolchainVersion=21")
    }

    @Test
    fun unit_tests_open_the_jdk_internals_robolectric_needs_for_android_16() {
        val conventions = Repo.text("build-logic/convention/src/main/kotlin/ProjectExtensions.kt")
        assertThat(conventions).contains("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
    }

    @Test
    fun the_apk_carries_no_dependency_block_only_google_can_read() {
        val app = Repo.text("app/build.gradle.kts")
        assertThat(app).containsMatch("""dependenciesInfo \{[^}]*includeInApk = false""")
    }

    @Test
    fun pure_kotlin_modules_run_their_tests_under_the_ci_unit_test_task() {
        assertThat(Repo.text(".github/workflows/ci.yml")).contains("./gradlew testDebugUnitTest")
        val jvmConvention = Repo.text("build-logic/convention/src/main/kotlin/JvmLibraryConventionPlugin.kt")
        assertThat(jvmConvention).contains("""tasks.register("testDebugUnitTest")""")
    }
}
