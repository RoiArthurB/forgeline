package fr.arthurbrugiere.forgeline.notifications

import android.app.ActivityManager
import android.app.Application
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BackgroundLimitsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val power = shadowOf(context.getSystemService(PowerManager::class.java))
    private val activity = shadowOf(context.getSystemService(ActivityManager::class.java))

    @Test
    fun a_battery_optimized_app_has_its_checks_delayed_and_is_sent_to_android_s_exemption_prompt() {
        power.setIgnoringBatteryOptimizations(context.packageName, false)
        activity.setBackgroundRestricted(false)

        val limits = BackgroundLimits.of(context)

        assertThat(limits).isEqualTo(BackgroundLimits(batteryOptimized = true, restricted = false))
        assertThat(limits.delaysChecks).isTrue()
        val intent = liftBackgroundLimitsIntent(context, limits)!!
        assertThat(intent.action).isEqualTo(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        assertThat(intent.data.toString()).isEqualTo("package:${context.packageName}")
    }

    @Test
    fun a_restricted_app_is_sent_to_its_info_page_since_the_prompt_does_not_lift_restricted() {
        power.setIgnoringBatteryOptimizations(context.packageName, false)
        activity.setBackgroundRestricted(true)

        val limits = BackgroundLimits.of(context)

        assertThat(limits.restricted).isTrue()
        val intent = liftBackgroundLimitsIntent(context, limits)!!
        assertThat(intent.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertThat(intent.data.toString()).isEqualTo("package:${context.packageName}")
    }

    @Test
    fun an_unrestricted_app_needs_nothing_lifted() {
        power.setIgnoringBatteryOptimizations(context.packageName, true)
        activity.setBackgroundRestricted(false)

        val limits = BackgroundLimits.of(context)

        assertThat(limits.delaysChecks).isFalse()
        assertThat(liftBackgroundLimitsIntent(context, limits)).isNull()
    }
}
