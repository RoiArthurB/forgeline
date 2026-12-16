package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import fr.arthurbrugiere.forgeline.core.ui.soft.animationsEnabled
import fr.arthurbrugiere.forgeline.navigation.TopLevelDestination
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter

val LocalTabReselected = staticCompositionLocalOf<Flow<TopLevelDestination>> { emptyFlow() }

private const val GLIDE_FROM = 8

@Composable
fun ScrollToTopOnReselect(state: LazyListState, tab: TopLevelDestination) {
    val reselected = LocalTabReselected.current
    val animations = animationsEnabled()
    LaunchedEffect(state, reselected, tab, animations) {
        reselected.filter { it == tab }.collect {
            if (!animations) {
                state.scrollToItem(0)
            } else {
                if (state.firstVisibleItemIndex > GLIDE_FROM) state.scrollToItem(GLIDE_FROM)
                state.animateScrollToItem(0)
            }
        }
    }
}
