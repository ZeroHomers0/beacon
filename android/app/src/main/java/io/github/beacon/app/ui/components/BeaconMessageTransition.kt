@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package io.github.beacon.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.domain.model.MessageKey

private val LocalSharedArticle = compositionLocalOf<SharedTransitionScope?> { null }
private val LocalArticlePage = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
internal fun Modifier.articleTitleTransition(message: IncomingMessage): Modifier {
    val scope = LocalSharedArticle.current ?: return this
    val page = LocalArticlePage.current ?: return this
    return with(scope) {
        sharedBounds(rememberSharedContentState(MessageKey(message.server, message.id)), page,
            boundsTransform = { _, _ -> tween(SETTINGS_NAVIGATION_DURATION_MS, easing = settingsNavigationEasing) })
    }
}

/** Header and content use the same seekable transition and retain their own page snapshots. */
@Composable
fun BeaconMessageTransition(
    transition: Transition<IncomingMessage?>,
    modifier: Modifier = Modifier,
    animateSize: Boolean = true,
    content: @Composable (IncomingMessage?) -> Unit,
) {
    val savedPages = rememberSaveableStateHolder()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    SharedTransitionLayout(modifier.fillMaxWidth()) {
    val shared = this
    transition.AnimatedContent(
        contentKey = { it?.let { message -> MessageKey(message.server, message.id) } },
        transitionSpec = {
            val forward = targetState != null
            val motion = tween<IntOffset>(SETTINGS_NAVIGATION_DURATION_MS, easing = settingsNavigationEasing)
            val entry = slideInHorizontally(motion) {
                direction * if (forward) it else -it / 4
            } + fadeIn(
                tween(SETTINGS_NAVIGATION_DURATION_MS, easing = settingsNavigationEasing),
                initialAlpha = if (forward) 1f else .9f,
            )
            val exit = slideOutHorizontally(motion) {
                direction * if (forward) -it / 4 else it
            } + fadeOut(
                tween(SETTINGS_NAVIGATION_DURATION_MS, easing = settingsNavigationEasing),
                targetAlpha = if (forward) .9f else 1f,
            )
            (entry togetherWith exit)
                .apply { targetContentZIndex = if (forward) 1f else -1f }
                .using(if (animateSize) SizeTransform(clip = true) { _, _ ->
                    tween(SETTINGS_NAVIGATION_DURATION_MS, easing = settingsNavigationEasing)
                } else null)
        },
    ) { message ->
        CompositionLocalProvider(LocalSharedArticle provides shared, LocalArticlePage provides this) {
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            if (message == null) savedPages.SaveableStateProvider("lists") { content(null) }
            else content(message)
        }
        }
    }
    }
}
