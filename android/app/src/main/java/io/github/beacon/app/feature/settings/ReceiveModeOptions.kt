package io.github.beacon.app.feature.settings

import io.github.beacon.app.ui.components.BeaconUiMetrics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.ReceiveMode
import io.github.beacon.app.ui.components.*

/** All modes remain visible; selecting another mode retains the draft-discard safeguard. */
@Composable
internal fun ReceiveModeOptions(
    selected: ReceiveMode,
    enabled: Boolean,
    onSelect: (ReceiveMode) -> Unit,
) {
    SettingsGroup(stringResource(R.string.settings_receive_mode_section)) {
        val shape = preferenceRowShape()
        val miuixStyle = miuix()
        Layout(
            modifier = Modifier.fillMaxWidth().padding(BeaconUiMetrics.Gap4).selectableGroup(),
            content = {
                listOf(ReceiveMode.REALTIME, ReceiveMode.POWER_SAVING, ReceiveMode.RULES).forEach { mode ->
                    val active = mode == selected
                    val colors = MaterialTheme.colorScheme
                    val tone = receiveModeColor(mode)
                    val highlighted = active && !miuixStyle
                    val description = when (mode) {
                        ReceiveMode.REALTIME -> R.string.receive_mode_realtime_description
                        ReceiveMode.POWER_SAVING -> R.string.receive_mode_power_description
                        ReceiveMode.RULES -> R.string.receive_mode_rules_description
                    }
                    Row(
                        Modifier.fillMaxWidth().testTag("receive-mode-${mode.name}").heightIn(min = BeaconUiMetrics.ReceiveModeMinHeight)
                            .clip(shape)
                            .background(if (!active) Color.Transparent else if (miuixStyle)
                                colors.surfaceContainerHigh else colors.secondaryContainer)
                            .selectable(active, enabled = enabled, role = Role.RadioButton) { onSelect(mode) }
                            .alpha(if (enabled) 1f else .45f)
                            .padding(BeaconUiMetrics.CardInset),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12),
                    ) {
                        Box(Modifier.size(36.dp).background(tone.copy(alpha = .14f)
                            .compositeOver(colors.surface), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(receiveModeIcon(mode), null, Modifier.size(20.dp), tint = tone)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap4)) {
                            BeaconText(stringResource(receiveModeTitle(mode)), style = MaterialTheme.typography.titleSmall,
                                color = if (highlighted) colors.onSecondaryContainer else Color.Unspecified)
                            BeaconText(stringResource(description), style = MaterialTheme.typography.bodySmall,
                                color = if (highlighted) colors.onSecondaryContainer else colors.onSurfaceVariant)
                        }
                        if (miuixStyle) {
                            top.yukonga.miuix.kmp.basic.RadioButton(active, onClick = null, enabled = enabled,
                                modifier = Modifier.size(BeaconUiMetrics.IconMedium))
                        } else {
                            RadioButton(active, onClick = null, enabled = enabled,
                                modifier = Modifier.size(BeaconUiMetrics.IconMedium))
                        }
                    }
                }
            },
        ) { rows, constraints ->
            val width = constraints.maxWidth
            val gap = BeaconUiMetrics.Gap4.roundToPx()
            val height = rows.maxOf { it.minIntrinsicHeight(width) }
            val items = rows.map { it.measure(Constraints.fixed(width, height)) }
            layout(width, constraints.constrainHeight(items.size * height + (items.size - 1) * gap)) {
                items.forEachIndexed { index, row -> row.placeRelative(0, index * (height + gap)) }
            }
        }
    }
}
