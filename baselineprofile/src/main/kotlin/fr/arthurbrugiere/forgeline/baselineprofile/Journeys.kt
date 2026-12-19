package fr.arthurbrugiere.forgeline.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

const val PACKAGE_NAME = "fr.arthurbrugiere.forgeline"

private const val TIMEOUT_MS = 5_000L
private const val NETWORK_TIMEOUT_MS = 15_000L
private const val FLING_TRIES = 3
private const val BACK_PRESSES = 4
private const val SHORT_WAIT_MS = 1_000L

private fun MacrobenchmarkScope.flingList(direction: Direction, margin: Int = 0) {
    repeat(FLING_TRIES) {
        val list = device.findObject(By.scrollable(true)) ?: return
        try {
            if (margin > 0) list.setGestureMargin(margin)
            list.fling(direction)
            return
        } catch (_: StaleObjectException) {
            device.waitForIdle()
        }
    }
}

fun MacrobenchmarkScope.launch() {
    startActivityAndWait()
    check(device.wait(Until.hasObject(By.desc("Inbox")), TIMEOUT_MS)) { "Launched on something other than the tabs" }
}

fun MacrobenchmarkScope.openPastTour() {
    pressHome()
    startActivityAndWait()
    device.passTour()
}

fun UiDevice.openPastTour() {
    executeShellCommand("am start -W -n $PACKAGE_NAME/.MainActivity")
    passTour()
}

private fun UiDevice.passTour() {
    val tabs = By.desc("Inbox")
    val skip = By.text("Skip")
    wait({ it.hasObject(tabs) || it.hasObject(skip) }, NETWORK_TIMEOUT_MS)
    findObject(skip)?.click()
    check(wait(Until.hasObject(tabs), TIMEOUT_MS)) { "No tabs once past the tour" }
}

fun MacrobenchmarkScope.openTab(label: String) {
    check(device.wait(Until.hasObject(By.desc(label)), TIMEOUT_MS)) { "No \"$label\" tab on screen" }
    device.findObject(By.desc(label)).click()
    device.waitForIdle()
}

fun MacrobenchmarkScope.browseTabs() {
    openTab("Feed")
    openTab("Trending")
    openTab("You")
    openTab("Inbox")
}

fun MacrobenchmarkScope.readTrending() {
    openTab("Trending")
    if (!device.wait(Until.hasObject(By.descContains("today")), NETWORK_TIMEOUT_MS)) return
    flingList(Direction.DOWN, margin = device.displayWidth / 5)
    flingList(Direction.UP, margin = device.displayWidth / 5)
    device.findObject(By.descContains("today"))?.click() ?: return
    device.wait(Until.hasObject(By.text("README")), NETWORK_TIMEOUT_MS)
    flingList(Direction.DOWN)
    backToTabs()
}

fun MacrobenchmarkScope.search(query: String) {
    device.wait(Until.hasObject(By.desc("Search")), TIMEOUT_MS)
    device.findObject(By.desc("Search"))?.click() ?: return backToTabs()
    device.wait(Until.hasObject(By.clazz("android.widget.EditText")), TIMEOUT_MS)
    device.findObject(By.clazz("android.widget.EditText"))?.text = query
    device.pressEnter()
    device.wait(Until.hasObject(By.textContains("results")), NETWORK_TIMEOUT_MS)
    device.findObject(By.text("People"))?.click()
    device.waitForIdle()
    backToTabs()
}

fun MacrobenchmarkScope.backToTabs() {
    repeat(BACK_PRESSES) {
        if (device.wait(Until.hasObject(By.desc("Trending")), SHORT_WAIT_MS)) return
        device.pressBack()
        device.waitForIdle()
    }
    check(device.wait(Until.hasObject(By.desc("Trending")), TIMEOUT_MS)) { "Not back on the tabs" }
}

private fun MacrobenchmarkScope.visit(description: String, until: androidx.test.uiautomator.BySelector) {
    check(device.wait(Until.hasObject(By.desc(description)), TIMEOUT_MS)) { "No \"$description\" button on screen" }
    device.findObject(By.desc(description)).click()
    device.wait(Until.hasObject(until), NETWORK_TIMEOUT_MS)
    flingList(Direction.DOWN)
    backToTabs()
}

fun MacrobenchmarkScope.discover() {
    openTab("Trending")
    openTab("You")
    visit("Collections", By.text("Collections"))
    device.executeShellCommand("am start -a android.intent.action.VIEW -d https://github.com/topics/kotlin $PACKAGE_NAME")
    device.wait(Until.hasObject(By.textContains("repositories")), NETWORK_TIMEOUT_MS)
    flingList(Direction.DOWN, margin = device.displayWidth / 5)
    flingList(Direction.UP, margin = device.displayWidth / 5)
    backToTabs()
}

private const val CONTENT_TIMEOUT_MS = 30_000L
private const val READ_FLINGS = 3

fun MacrobenchmarkScope.openAddress(address: String) {
    device.executeShellCommand("am start -W -a android.intent.action.VIEW -d $address $PACKAGE_NAME")
}

fun MacrobenchmarkScope.read() {
    repeat(READ_FLINGS) { flingList(Direction.DOWN) }
    flingList(Direction.UP)
}

fun MacrobenchmarkScope.readReadme(address: String) {
    openAddress(address)
    check(device.wait(Until.hasObject(By.text("README")), CONTENT_TIMEOUT_MS)) { "No README for $address" }
    device.wait(Until.hasObject(By.scrollable(true)), CONTENT_TIMEOUT_MS)
    read()
}

fun MacrobenchmarkScope.readCode(address: String) {
    openAddress(address)
    check(device.wait(Until.hasObject(By.res("code-plain")), CONTENT_TIMEOUT_MS) || device.hasObject(By.res("code-highlighted"))) { "No file at $address" }
    device.wait(Until.hasObject(By.res("code-highlighted")), CONTENT_TIMEOUT_MS)
    read()
}

fun MacrobenchmarkScope.readConversation(address: String) {
    openAddress(address)
    check(device.wait(Until.hasObject(By.scrollable(true)), CONTENT_TIMEOUT_MS)) { "Nothing to read at $address" }
    device.waitForIdle()
    read()
}
