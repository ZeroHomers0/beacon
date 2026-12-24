package io.github.beacon.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.domain.policy.DisplayTime

@Composable
internal fun MessageCardFooter(
    message: IncomingMessage,
    busy: Boolean,
    selectionMode: Boolean,
    onFilterApplication: (() -> Unit)?,
    onFilterGroup: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = message.applicationName.trim()
        if (name.isNotEmpty()) SourceAvatar(name, message.applicationId, 24)
        FooterTags(Modifier.weight(1f)) {
            if (message.applicationId.isNotBlank() || message.applicationName.isNotBlank()) MessageFilterTag(
                label = message.applicationName.ifBlank { stringResource(R.string.message_application_short, message.applicationId.take(8)) },
                compact = true,
                enabled = message.applicationId.isNotBlank() && !busy && !selectionMode && onFilterApplication != null,
                onClick = { onFilterApplication?.invoke() },
            )
            if (message.group.isNotBlank()) MessageFilterTag(
                label = message.group,
                compact = true,
                enabled = !busy && !selectionMode && onFilterGroup != null,
                onClick = { onFilterGroup?.invoke() },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap4)) {
            // Keep the time aligned and the tag widths stable when a reminder is scheduled.
            if (!miuix()) Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                if (message.reminderPending) ReminderIcon()
            }
            BeaconText(
                when {
                    message.createdAtMs > 0 -> DisplayTime.clock(message.createdAtMs)
                    message.receivedAtMs > 0 -> "收于 " + DisplayTime.clock(message.receivedAtMs)
                    else -> stringResource(R.string.ui_unknown_label)
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = BeaconListText.MetadataSize, lineHeight = BeaconListText.MetadataLineHeight),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (miuix() && message.reminderPending) Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                ReminderIcon()
            }
        }
    }
}

@Composable
private fun ReminderIcon() {
    androidx.compose.material3.Icon(
        io.github.beacon.app.ui.icons.BeaconIcons.Messages,
        stringResource(R.string.msg_reminder_pending_label), Modifier.size(14.dp),
        tint = MaterialTheme.colorScheme.onSurface,
    )
}

/** Keep short labels at their natural width and give the remaining space to the longer label. */
@Composable
private fun FooterTags(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { children, constraints ->
        val gap = if (children.size > 1) 4.dp.roundToPx() else 0
        val available = (constraints.maxWidth - gap).coerceAtLeast(0)
        val widths = children.map { it.maxIntrinsicWidth(constraints.maxHeight) }.toMutableList()
        if (widths.size == 1) widths[0] = widths[0].coerceAtMost(available)
        else if (widths.size == 2 && widths.sum() > available) {
            val half = available / 2
            when {
                widths[0] <= half -> widths[1] = available - widths[0]
                widths[1] <= half -> widths[0] = available - widths[1]
                else -> { widths[0] = half; widths[1] = available - half }
            }
        }
        val placeables = children.mapIndexed { index, child ->
            child.measure(constraints.copy(minWidth = 0, maxWidth = widths[index], minHeight = 0))
        }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            var x = 0
            placeables.forEach { child ->
                child.placeRelative(x, (height - child.height) / 2)
                x += child.width + gap
            }
        }
    }
}

@Composable
internal fun SourceAvatar(name: String, id: String, size: Int) {
    val colors = MaterialTheme.colorScheme
    val (base, ink) = when (Math.floorMod(id.ifBlank { name }.hashCode(), 3)) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(Modifier.size(size.dp).background(androidx.compose.ui.graphics.lerp(colors.surface, base, .32f), CircleShape),
        contentAlignment = Alignment.Center) {
        BeaconText(name.takeIf { it.isNotBlank() }?.let { it.substring(0, it.offsetByCodePoints(0, 1)) }.orEmpty(),
            color = androidx.compose.ui.graphics.lerp(ink, colors.onSurface, .65f),
            style = if (size < 32) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium,
            maxLines = 1)
    }
}
