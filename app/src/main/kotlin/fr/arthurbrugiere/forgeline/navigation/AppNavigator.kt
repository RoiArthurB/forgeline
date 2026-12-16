package fr.arthurbrugiere.forgeline.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.StartTab
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

@Stable
class AppNavigator(
    private val stacks: Map<TopLevelDestination, MutableList<NavKey>>,
    private val currentTabState: MutableState<TopLevelDestination>,
    private val homeState: MutableState<TopLevelDestination> = mutableStateOf(SIGNED_IN_HOME),
    private val settledState: MutableState<Boolean> = mutableStateOf(true),
) {
    val currentTab: TopLevelDestination get() = currentTabState.value

    val home: TopLevelDestination get() = homeState.value

    val settled: Boolean get() = settledState.value

    private val reselections = MutableSharedFlow<TopLevelDestination>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val reselected: SharedFlow<TopLevelDestination> = reselections

    fun settle(signedIn: Boolean, startTab: StartTab = StartTab.AUTOMATIC) {
        if (settled) return
        homeState.value = when (startTab) {
            StartTab.AUTOMATIC -> if (signedIn) SIGNED_IN_HOME else SIGNED_OUT_HOME
            StartTab.INBOX -> TopLevelDestination.INBOX
            StartTab.FEED -> TopLevelDestination.FEED
            StartTab.TRENDING -> TopLevelDestination.TRENDING
            StartTab.YOU -> TopLevelDestination.YOU
        }
        if (currentTab == SIGNED_IN_HOME && stacks.getValue(currentTab).size == 1) currentTabState.value = home
        settledState.value = true
    }

    private var afterSignIn: Pair<ForgeInstance, () -> Unit>? = null

    fun signIn(forge: ForgeInstance? = null, then: (() -> Unit)? = null) {
        afterSignIn = if (forge != null && then != null) forge to then else null
        navigate(SignInRoute(forge?.host))
    }

    fun signedIn(forge: ForgeInstance) {
        val pending = afterSignIn
        goBack()
        if (pending != null && pending.first.host == forge.host) pending.second()
    }

    val nothingOpened: Boolean get() = stacks.values.all { it.size == 1 }

    fun backStackOf(tab: TopLevelDestination): List<NavKey> = stacks.getValue(tab)

    fun visibleBackStacks(): List<TopLevelDestination> =
        if (currentTab == home) listOf(home) else listOf(home, currentTab)

    fun selectTab(tab: TopLevelDestination) {
        if (tab == currentTab) {
            val stack = stacks.getValue(tab)
            if (stack.size == 1) reselections.tryEmit(tab)
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
        } else {
            currentTabState.value = tab
        }
    }

    fun navigate(key: NavKey) {
        stacks.getValue(currentTab).add(key)
    }

    fun replaceCurrent(key: NavKey) {
        val stack = stacks.getValue(currentTab)
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack.add(key)
    }

    fun openLink(key: NavKey) {
        currentTabState.value = home
        navigate(key)
    }

    fun goBack() {
        val stack = stacks.getValue(currentTab)
        if (stack.lastOrNull() is SignInRoute) afterSignIn = null
        when {
            stack.size > 1 -> stack.removeAt(stack.lastIndex)
            currentTab != home -> currentTabState.value = home
        }
    }

    companion object {
        val SIGNED_IN_HOME = TopLevelDestination.INBOX
        val SIGNED_OUT_HOME = TopLevelDestination.TRENDING
    }
}

@Composable
fun rememberAppNavigator(settled: Boolean = false): AppNavigator {
    val stacks = TopLevelDestination.entries.associateWith { rememberNavBackStack(it.root) }
    val currentTab = rememberSaveable { mutableStateOf(AppNavigator.SIGNED_IN_HOME) }
    val home = rememberSaveable { mutableStateOf(AppNavigator.SIGNED_IN_HOME) }
    val settledState = rememberSaveable { mutableStateOf(settled) }
    return remember(stacks, currentTab, home, settledState) { AppNavigator(stacks, currentTab, home, settledState) }
}
