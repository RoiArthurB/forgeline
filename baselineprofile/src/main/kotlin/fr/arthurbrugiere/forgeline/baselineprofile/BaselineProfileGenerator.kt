package fr.arthurbrugiere.forgeline.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Before
    fun tourLeftOutOfTheProfiles() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).openPastTour()

    @Test
    fun startup() = rule.collect(packageName = PACKAGE_NAME, includeInStartupProfile = true) {
        openPastTour()
    }

    @Test
    fun journeys() = rule.collect(packageName = PACKAGE_NAME) {
        openPastTour()
        browseTabs()
        readTrending()
        search("kotlin")
        discover()
    }
}
