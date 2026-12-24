package io.github.beacon.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.beacon.app.ui.icons.BeaconIcons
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
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MessageSourceLabels(
            message, Modifier.weight(1f),
            onFilterApplication = onFilterApplication.takeUnless { busy || selectionMode },
            onFilterGroup = onFilterGroup.takeUnless { busy || selectionMode },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap2)) {
            // Keep the time aligned and the tag widths stable when a reminder is scheduled.
            Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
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

@Composable
internal fun MessageSourceLabels(
    message: IncomingMessage,
    modifier: Modifier = Modifier,
    onFilterApplication: (() -> Unit)? = null,
    onFilterGroup: (() -> Unit)? = null,
) {
    val name = message.applicationName.trim().ifBlank {
        if (message.applicationId.isBlank()) ""
        else stringResource(R.string.message_application_short, message.applicationId.take(8))
    }
    val group = message.group.trim()
    val groupText = group.trimStart('#', '＃').trimStart()
    val scheme = MaterialTheme.colorScheme
    val colors = beaconChoiceColors(selected = true)
    FooterTags(modifier) {
        if (name.isNotEmpty()) {
            val filter = onFilterApplication?.takeIf { message.applicationId.isNotBlank() }
            Row(Modifier.sourceAction(name, "筛选应用", filter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap4)) {
                Box(Modifier.size(20.dp).background(scheme.surfaceContainerHighest, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(BeaconIcons.Applications, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                }
                BeaconText(name, Modifier.weight(1f, fill = false), color = scheme.onSurface,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (group.isNotEmpty()) {
            val shape = beaconListTagShape()
            Row(Modifier.clip(shape).background(colors.container)
                .sourceAction(group, "筛选分组", onFilterGroup)
                .heightIn(min = BeaconUiMetrics.ListTagMinHeight)
                .padding(horizontal = BeaconUiMetrics.Gap6, vertical = BeaconUiMetrics.Gap2),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap2)) {
                val style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal)
                BeaconText("#", color = colors.content, style = style.copy(fontWeight = FontWeight.SemiBold))
                if (groupText.isNotEmpty()) BeaconText(groupText, Modifier.weight(1f, fill = false), color = colors.content, style = style,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun Modifier.sourceAction(label: String, action: String, filter: (() -> Unit)?): Modifier =
    semantics(mergeDescendants = true) { contentDescription = label }
        .then(if (filter == null) Modifier else Modifier.clickable(
            role = Role.Button, onClickLabel = action, onClick = filter))

/** Keep short labels at their natural width and give the remaining space to the longer label. */
@Composable
private fun FooterTags(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { children, constraints ->
        val gap = if (children.size > 1) 6.dp.roundToPx() else 0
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
        val rowHeight = children.mapIndexed { index, child ->
            child.minIntrinsicHeight(widths[index])
        }.maxOrNull()?.coerceAtMost(constraints.maxHeight) ?: 0
        val placeables = children.mapIndexed { index, child ->
            child.measure(constraints.copy(minWidth = 0, maxWidth = widths[index], minHeight = rowHeight))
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
