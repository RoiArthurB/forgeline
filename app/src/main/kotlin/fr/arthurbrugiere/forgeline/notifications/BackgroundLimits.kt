package fr.arthurbrugiere.forgeline.notifications

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri

/**
 * What Android does to Forgeline's background inbox checks. While the app is battery optimized, Doze and
 * the app standby buckets can hold a periodic check back for hours, so notifications arrive in a burst the
 * next time the app is opened. A restricted app gets even fewer runs.
 */
data class BackgroundLimits(val batteryOptimized: Boolean, val restricted: Boolean) {
    val delaysChecks: Boolean get() = batteryOptimized || restricted

    companion object {
        fun of(context: Context): BackgroundLimits = BackgroundLimits(
            batteryOptimized = !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            restricted = context.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
        )
    }
}

/**
 * The screen that lifts [limits]: Android's own "let this app run in the background" prompt while the app is
 * only battery optimized, or the app's info page when its battery use is set to Restricted, which that prompt
 * does not undo. Null when nothing holds the checks back.
 */
@SuppressLint("BatteryLife")
fun liftBackgroundLimitsIntent(context: Context, limits: BackgroundLimits): Intent? {
    val app = "package:${context.packageName}".toUri()
    return when {
        limits.restricted -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        limits.batteryOptimized -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
        else -> null
    }
}
