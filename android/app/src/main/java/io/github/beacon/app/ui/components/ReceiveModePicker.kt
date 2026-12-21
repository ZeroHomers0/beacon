package io.github.beacon.app.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import top.yukonga.miuix.kmp.glass.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.ReceiveMode
import io.github.beacon.app.ui.icons.BeaconIcons
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.material.GlassShape

@Composable
internal fun ReceiveModeButton(
    mode: ReceiveMode,
    status: String,
    expanded: Boolean,
    onClick: () -> Unit,
    serverIssue: Boolean = false,
    paused: Boolean = false,
    connecting: Boolean = false,
) {
    val layer = LocalHeaderLayer.current
    val colors = MaterialTheme.colorScheme
    val background = if (layer == null) Modifier.background(colors.surfaceContainerHigh, CircleShape)
        else Modifier.glass(backdrop = layer, shape = GlassShape(BeaconUiMetrics.ReceiveModePillHeight / 2), tint = colors.surface.copy(alpha = .55f))
    val description = "接收模式 · ${stringResource(receiveModeTitle(mode))} · $status"
    val presses = remember { MutableInteractionSource() }
    val duration = if (rememberSystemAnimationsEnabled()) 200 else 0
    val arrow by animateFloatAsState(if (expanded) -90f else 90f, tween(duration), label = "接收模式箭头")
    val pressed by presses.collectIsPressedAsState()
    Box(
        Modifier.heightIn(min = BeaconUiMetrics.ControlMinHeight).clip(CircleShape)
            .glassPress(presses, enabled = glassEnabled() && duration > 0)
            // The default ripple is a 48dp circle over the 36dp pill, so the press tint is painted
            // on the pill itself instead of letting a mismatched shape flash through.
            .clickable(interactionSource = presses, indication = null,
                role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.then(background).heightIn(min = BeaconUiMetrics.ReceiveModePillHeight).padding(start = 10.dp, end = 6.dp)
                .then(
                    if (pressed) Modifier.background(colors.onSurface.copy(alpha = .08f), CircleShape)
                    else Modifier
                )
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(mode, transitionSpec = {
                (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 4 })
                    .togetherWith(fadeOut(tween(duration)))
            }, label = "接收模式") { current ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        Icon(receiveModeIcon(current), null, Modifier.size(18.dp),
                            tint = if (paused && !serverIssue) colors.onSurfaceVariant else receiveModeColor(current))
                        if (connecting && !serverIssue) Box(
                            Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp)
                                .size(9.dp).background(colors.surface, CircleShape).padding(1.dp)
                                .background(colors.primary, CircleShape).padding(2.dp)
                                .background(colors.surface, CircleShape)
                        )
                        if (serverIssue) Box(Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp)
                            .size(8.dp).background(colors.surface, CircleShape).padding(1.dp)
                            .background(colors.error, CircleShape))
                    }
                    val label = when (current) {
                        ReceiveMode.REALTIME -> "即时"
                        ReceiveMode.POWER_SAVING -> "省电"
                        ReceiveMode.RULES -> "规则"
                    }
                    BeaconText(label, Modifier.padding(start = BeaconUiMetrics.Gap6),
                        style = MaterialTheme.typography.labelLarge, color = colors.onSurface, maxLines = 1)
                }
            }
            Icon(BeaconIcons.Arrow, null, Modifier.size(18.dp).rotate(arrow),
                tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ReceiveModePicker(
    mode: ReceiveMode,
    status: String,
    intervalMinutes: Int,
    expanded: Boolean,
    enabled: Boolean,
    serverIssue: Boolean,
    paused: Boolean,
    onExpand: (Boolean) -> Unit,
    onSelect: (ReceiveMode) -> Unit,
    onSettings: (SettingsScreen) -> Unit,
    connecting: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Box {
        var anchorBounds by remember { mutableStateOf(Rect.Zero) }
        val themed = glassEnabled()
        val trigger: @Composable () -> Unit = {
            ReceiveModeButton(mode, status, expanded, { onExpand(!expanded) }, serverIssue, paused, connecting)
        }
        Box(Modifier.onGloballyPositioned {
            anchorBounds = it.boundsInWindow()
        }) { trigger() }
        val choices: @Composable ColumnScope.() -> Unit = {
            Column(Modifier.width(248.dp)) {
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .then(if (serverIssue) Modifier.clickable {
                        onExpand(false)
                        onSettings(SettingsScreen.CONNECTION)
                    } else Modifier).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BeaconText(if (serverIssue) "$status · 服务器配置" else status, Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (serverIssue) colors.error else colors.onSurfaceVariant)
                    if (serverIssue) Icon(BeaconIcons.Arrow, null, Modifier.size(18.dp), tint = colors.error)
                }
                Column(Modifier.selectableGroup()) {
                    for (item in listOf(ReceiveMode.REALTIME, ReceiveMode.POWER_SAVING, ReceiveMode.RULES)) {
                        val selected = mode == item
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .then(if (selected) Modifier.background(colors.surfaceContainerHigh) else Modifier)
                            .selectable(selected, enabled = enabled, role = Role.RadioButton) {
                                onExpand(false)
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onSelect(item)
                                }
                            }.heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                            Icon(receiveModeIcon(item), null, Modifier.size(20.dp), tint = receiveModeColor(item))
                            Column(Modifier.weight(1f)) {
                                BeaconText(stringResource(receiveModeTitle(item)),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface.copy(alpha = if (enabled) 1f else .45f))
                                val summary = when (item) {
                                    ReceiveMode.REALTIME -> stringResource(R.string.receive_mode_realtime_description)
                                    ReceiveMode.POWER_SAVING -> "每 $intervalMinutes 分钟同步一次"
                                    ReceiveMode.RULES -> stringResource(R.string.receive_mode_rules_description)
                                }
                                BeaconText(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            if (selected) Icon(BeaconIcons.Check, null, Modifier.size(18.dp), tint = colors.primary)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = colors.outlineVariant)
                BeaconDropdownMenuItem({
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                        Icon(BeaconIcons.Settings, null, Modifier.size(20.dp))
                        BeaconText("接收设置", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Icon(BeaconIcons.Arrow, null, Modifier.size(18.dp))
                    }
                }) {
                    onExpand(false)
                    onSettings(SettingsScreen.RECEPTION)
                }
            }
        }
        if (themed) {
            val layer = LocalOverlayLayer.current
            GlassMenuHost(expanded) { show ->
                GlassDropdownPopup(show, { onExpand(false) }, anchorBounds, layer,
                    sizing = GlassPopupSizing(maxHeight = 420.dp),
                    content = choices)
            }
        } else BeaconDropdownMenu(expanded, { onExpand(false) }, choices)
    }
}
