package fr.arthurbrugiere.forgeline.notifications

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri

data class BackgroundLimits(val batteryOptimized: Boolean, val restricted: Boolean) {
    val delaysChecks: Boolean get() = batteryOptimized || restricted

    companion object {
        fun of(context: Context): BackgroundLimits = BackgroundLimits(
            batteryOptimized = !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            restricted = context.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
        )
    }
}

@SuppressLint("BatteryLife")
fun liftBackgroundLimitsIntent(context: Context, limits: BackgroundLimits): Intent? {
    val app = "package:${context.packageName}".toUri()
    return when {
        limits.restricted -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        limits.batteryOptimized -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
        else -> null
    }
}
