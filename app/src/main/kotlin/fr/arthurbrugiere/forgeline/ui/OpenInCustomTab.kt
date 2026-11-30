package fr.arthurbrugiere.forgeline.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import fr.arthurbrugiere.forgeline.R

@Composable
fun rememberLinkOpener(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { url -> openLink(context, url) } }
}

fun openLink(context: Context, url: String) {
    if (isWebPage(url)) return openInCustomTab(context, url)
    val scheme = url.toUri().scheme?.lowercase()
    if (scheme == null || scheme in UNSAFE_SCHEMES) {
        Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun rememberCustomTabOpener(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { url -> openInCustomTab(context, url) } }
}

fun openInCustomTab(context: Context, url: String) {
    if (!isWebPage(url)) return openLink(context, url)
    val intent = browserIntent(context, url)
    if (intent == null) {
        Toast.makeText(context, R.string.no_browser, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_browser, Toast.LENGTH_SHORT).show()
    }
}

fun browserIntent(context: Context, url: String): Intent? {
    val packageManager = context.packageManager
    val probe = Intent(Intent.ACTION_VIEW, "https://example.com/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val browsers = packageManager.queryIntentActivities(probe, 0)
        .map { it.activityInfo.packageName }
        .filter { it != context.packageName }
    val default = packageManager.resolveActivity(probe, 0)?.activityInfo?.packageName
    val browser = default?.takeIf { it in browsers } ?: browsers.firstOrNull() ?: return null
    return CustomTabsIntent.Builder().setShowTitle(true).build().intent.apply {
        data = url.toUri()
        setPackage(browser)
        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

private fun isWebPage(url: String): Boolean = url.toUri().scheme?.lowercase() in setOf("http", "https")

private val UNSAFE_SCHEMES = setOf("file", "content", "javascript", "vbscript", "data", "blob", "intent", "android-app", "about", "chrome", "jar")
