import com.android.build.api.dsl.TestExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.test")
        extensions.configure<TestExtension> {
            compileSdk {
                version = release(ForgelineSdk.COMPILE) {
                    minorApiLevel = ForgelineSdk.COMPILE_MINOR
                }
            }
            defaultConfig {
                minSdk = ForgelineSdk.MIN
                targetSdk = ForgelineSdk.TARGET
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            compileOptions {
                sourceCompatibility = JAVA_VERSION
                targetCompatibility = JAVA_VERSION
            }
        }
        configureKotlinCompile()
    }
}
