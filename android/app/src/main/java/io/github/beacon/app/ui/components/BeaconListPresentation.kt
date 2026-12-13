@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.beacon.app.ui.components

import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.domain.model.ReceiveMode
import io.github.beacon.app.ui.icons.BeaconIcons
import io.github.beacon.app.ui.theme.LocalBeaconUiStyle

fun receiveModeTitle(mode: ReceiveMode): Int =
    when (mode) {
        ReceiveMode.POWER_SAVING -> R.string.ui_power_saving_mode
        ReceiveMode.REALTIME -> R.string.receive_mode_realtime
        ReceiveMode.RULES -> R.string.receive_mode_rules
    }

fun receiveModeIcon(mode: ReceiveMode) =
    when (mode) {
        ReceiveMode.POWER_SAVING -> BeaconIcons.PowerSaving
        ReceiveMode.REALTIME -> BeaconIcons.Realtime
        ReceiveMode.RULES -> BeaconIcons.ReceiveRules
    }

// Blue / green / orange from the approved preview, with its 0.9 saturation baked in.
private fun receiveModeFace(mode: ReceiveMode): Pair<Color, Color> = when (mode) {
    ReceiveMode.REALTIME -> Color(0xFF3F88EC) to Color(0xFF1F5DBE)
    ReceiveMode.POWER_SAVING -> Color(0xFF3BA976) to Color(0xFF1D7C52)
    ReceiveMode.RULES -> Color(0xFFEB9B4C) to Color(0xFFC16B29)
}

@Composable
fun receiveModeColor(mode: ReceiveMode): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val (top, bottom) = receiveModeFace(mode)
    return if (dark) lerp(top, Color.White, .25f) else bottom
}

/** Native pull gestures and indicators. */
@Composable
fun BeaconPullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier,
    indicatorPadding: PaddingValues = PaddingValues(0.dp),
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    if (LocalBeaconUiStyle.current == BeaconUiStyle.MIUIX) {
        top.yukonga.miuix.kmp.basic.PullToRefresh(
            isRefreshing = refreshing,
            onRefresh = { if (!refreshing) onRefresh() },
            pullToRefreshState = top.yukonga.miuix.kmp.basic.rememberPullToRefreshState(refreshThreshold = .25f),
            modifier = modifier,
            contentPadding = indicatorPadding,
            refreshTexts =
                listOf(
                    stringResource(R.string.ui_pull_to_refresh_hint),
                    stringResource(R.string.ui_release_to_refresh_hint),
                    stringResource(R.string.ui_refreshing_hint),
                    stringResource(R.string.ui_refreshed_hint),
                ),
            content = content,
        )
    } else {
        val state = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = modifier,
            state = state,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = state,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter).padding(indicatorPadding),
                )
            },
        ) {
            content()
        }
    }
}
