package io.github.beacon.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.beacon.app.ui.icons.BeaconIcons
import io.github.beacon.app.ui.theme.beaconSuccessColor

@Composable
fun SettingsOverviewCard(
    title: String,
    status: String,
    subtitle: String,
    healthy: Boolean,
    error: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tone = when {
        error -> scheme.error
        healthy -> beaconSuccessColor()
        else -> scheme.onSurfaceVariant
    }
    SettingsGroup(title, action) {
        Column(Modifier.fillMaxWidth().padding(BeaconUiMetrics.CardInset),
            verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                Box(Modifier.size(40.dp).background(tone.copy(alpha = .12f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(when {
                        error -> BeaconIcons.Warning
                        healthy -> BeaconIcons.Check
                        else -> BeaconIcons.Info
                    }, null, Modifier.size(24.dp), tint = tone)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap2)) {
                    BeaconFittedText(status, Modifier.fillMaxWidth(), color = tone,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    BeaconFittedText(subtitle, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant, inspectable = true, inspectTitle = title)
                }
            }
            content()
        }
    }
}

@Composable
fun SettingsOverviewField(title: String, value: String, error: Boolean = false, stackValue: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val stacked = stackValue || LocalDensity.current.fontScale > 1.3f || title.length > 14 || value.length > 32
    val text = value.lineSequence().filter { it.isNotBlank() }.joinToString(" · ").ifBlank { BeaconUnknownValue }
    val label: @Composable (Modifier) -> Unit = {
        BeaconText(title, it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    val detail: @Composable (Modifier) -> Unit = {
        BeaconFittedText(text, it, style = MaterialTheme.typography.bodyMedium.copy(
            textAlign = if (stacked) TextAlign.Start else TextAlign.End),
            color = if (error) colors.error else colors.onSurface,
            inspectable = true, inspectTitle = title, fullText = value)
    }
    if (stacked) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap2)) {
        label(Modifier)
        detail(Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
        label(Modifier.weight(.4f))
        detail(Modifier.weight(.6f))
    }
}
