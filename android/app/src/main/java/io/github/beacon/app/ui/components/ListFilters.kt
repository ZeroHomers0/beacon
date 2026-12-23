package io.github.beacon.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.beacon.app.ui.icons.BeaconIcons

@Composable
internal fun FilterHeading(title: String) {
    BeaconText(title, Modifier.padding(horizontal = BeaconUiMetrics.Gap12)
        .padding(top = BeaconUiMetrics.Gap12, bottom = BeaconUiMetrics.Gap4).semantics { heading() },
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun FilterChoice(label: String, active: Boolean, choose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (active) scheme.onSecondaryContainer else scheme.onSurface
    Row(Modifier.fillMaxWidth().padding(vertical = BeaconUiMetrics.Gap2)
        .clip(MaterialTheme.shapes.medium)
        .then(if (active) Modifier.background(scheme.secondaryContainer) else Modifier)
        .semantics { selected = active }
        .clickable(role = Role.RadioButton, onClick = choose)
        .heightIn(min = BeaconUiMetrics.ControlMinHeight)
        .padding(horizontal = BeaconUiMetrics.Gap12, vertical = BeaconUiMetrics.Gap8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
        BeaconText(label, Modifier.weight(1f), color = tint, style = MaterialTheme.typography.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Box(Modifier.size(BeaconUiMetrics.MessageCardActionIconSize)) {
            if (active) Icon(BeaconIcons.Check, null, tint = tint)
        }
    }
}

@Composable
internal fun FilterOptions(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(BeaconUiMetrics.FilterMenuWidth).padding(horizontal = BeaconUiMetrics.Gap8)
        .padding(bottom = BeaconUiMetrics.Gap8), content = content)
}

@Composable
internal fun FilterPill(
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    removable: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (active) scheme.onSecondaryContainer else scheme.onSurface
    Row(Modifier.clip(CircleShape)
        .background(if (active) scheme.secondaryContainer else scheme.surfaceContainerHigh)
        .then(if (removable) Modifier else Modifier.semantics { selected = active })
        .clickable(enabled = enabled, role = if (removable) Role.Button else Role.RadioButton,
            onClickLabel = if (removable) "移除筛选" else null, onClick = onClick)
        .heightIn(min = BeaconUiMetrics.FilterPillHeight).padding(horizontal = BeaconUiMetrics.Gap12, vertical = BeaconUiMetrics.Gap6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap6)) {
        BeaconText(label, Modifier.weight(1f, fill = false), color = tint,
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active) Icon(if (removable) BeaconIcons.Close else BeaconIcons.Check,
            null, Modifier.size(BeaconUiMetrics.IconSmall), tint = tint)
    }
}

internal class ActiveFilter(val label: String, val remove: () -> Unit)

@Composable
internal fun AppliedFilters(
    filters: List<ActiveFilter>,
    enabled: Boolean,
    summary: String? = null,
    clear: (() -> Unit)? = null,
) {
    if (filters.isEmpty() && summary == null) return
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
        if (summary != null) BeaconText(summary, style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant)
        if (filters.isNotEmpty()) FlowRow(Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8),
            verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
            filters.forEach { filter ->
                FilterPill(filter.label, active = true, enabled = enabled, removable = true, onClick = filter.remove)
            }
            if (filters.size > 1 && clear != null) Box(Modifier.clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = clear)
                .heightIn(min = BeaconUiMetrics.FilterPillHeight).padding(horizontal = BeaconUiMetrics.Gap8),
                contentAlignment = Alignment.Center) {
                BeaconText("清除全部", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
        }
    }
}
