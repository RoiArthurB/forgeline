package fr.arthurbrugiere.forgeline.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/** Where a link written by anyone (a README, a comment, a profile) is sent once tapped. */
@RunWith(RobolectricTestRunner::class)
class LinkOpenerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun installApps() {
        val packages = shadowOf(context.packageManager)
        // A browser for every web page, and a mail app, like any real phone has.
        val browser = ComponentName("org.example.browser", "org.example.browser.Main")
        packages.addActivityIfNotPresent(browser)
        packages.addIntentFilterForActivity(
            browser,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("https")
                addDataScheme("http")
            },
        )
        val mail = ComponentName("org.example.mail", "org.example.mail.Compose")
        packages.addActivityIfNotPresent(mail)
        packages.addIntentFilterForActivity(mail, IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("mailto") })
    }

    private fun started(): Intent? = shadowOf(context).nextStartedActivity

    @Test
    fun a_web_page_opens_in_a_browser() {
        openInCustomTab(context, "https://example.com/docs")

        val intent = started()
        assertThat(intent?.`package`).isEqualTo("org.example.browser")
        assertThat(intent?.dataString).isEqualTo("https://example.com/docs")
    }

    @Test
    fun an_email_address_in_a_readme_goes_to_the_mail_app_not_a_browser() {
        openInCustomTab(context, "mailto:security@example.com")

        val intent = started()
        assertThat(intent?.dataString).isEqualTo("mailto:security@example.com")
        assertThat(intent?.`package`).isNull()
    }

    @Test
    fun a_link_into_the_phone_or_to_code_opens_nothing() {
        // Regression: a file:// link crashed the app, and the others were handed to the browser.
        listOf(
            "file:///data/data/fr.arthurbrugiere.forgeline/shared_prefs/intent_proof.xml",
            "content://com.example.provider/secrets",
            "javascript:alert(1)",
            "JavaScript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;end",
            "data:text/html,<script>alert(1)</script>",
        ).forEach { url ->
            openInCustomTab(context, url)
            openLink(context, url)
            assertThat(started()).isNull()
        }
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("No app on this phone opens that link")
    }
}
