@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package io.github.beacon.app.ui.components

import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.ui.icons.BeaconIcons

internal val LocalHeaderLayer = androidx.compose.runtime.staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
fun BeaconScaffold(
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    snackbar: androidx.compose.material3.SnackbarHostState? = null,
    glassHeader: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    // The IME overlays the window. Preserve page and navigation geometry while it opens or closes.
    Box(Modifier.fillMaxSize()) {
        if (miuix()) {
            val background = MaterialTheme.colorScheme.background
            val useGlass = glassHeader && glassEnabled()
            val layer = if (useGlass && blurEnabled()) top.yukonga.miuix.kmp.blur.rememberLayerBackdrop(backgroundColor = background) else null
            top.yukonga.miuix.kmp.basic.Scaffold(
                topBar = { androidx.compose.runtime.CompositionLocalProvider(LocalHeaderLayer provides layer, LocalGlassHeader provides useGlass) { topBar() } },
                containerColor = background, bottomBar = bottomBar,
                content = { padding ->
                    if (layer == null) content(padding)
                    else Box(Modifier.fillMaxSize().layerBackdrop(layer)) { content(padding) }
                },
            )
        } else
            androidx.compose.material3.Scaffold(
                topBar = topBar,
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = bottomBar,
                content = content,
            )
        if (snackbar != null)
            BeaconFeedbackHost(
                snackbar,
                Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 96.dp),
            )
    }
}

/** Single preference row: selected value at the right, choices in a focused popup. */
@Composable
fun BeaconDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    settingsRow: Boolean = false,
    itemLeading: (@Composable (Int) -> Unit)? = null,
    useSheet: Boolean = false,
    onSelected: (Int) -> Unit,
) {
    val cardRow = LocalBeaconPreferenceCard.current
    val insetRow = settingsRow || cardRow
    if (miuix()) {
        if (glassEnabled() && (useSheet || itemLeading != null || selectedIndex !in items.indices)) {
            var show by remember { mutableStateOf(false) }
            SettingsRow(title, items.getOrElse(selectedIndex) { BeaconUnknownValue }, icon ?: BeaconIcons.Settings,
                iconTint = MaterialTheme.colorScheme.onSurface, enabled = enabled && items.isNotEmpty(),
                selection = true, onClick = { show = true })
            top.yukonga.miuix.kmp.glass.GlassBottomSheet(
                onDismissRequest = { show = false }, show = show, backdrop = LocalOverlayLayer.current,
                title = title, progressiveBlur = blurEnabled(),
            ) { padding ->
                androidx.compose.foundation.lazy.LazyColumn(Modifier.navigationBarsPadding(), contentPadding = padding) {
                    items(items.size) { index ->
                        BeaconDropdownMenuItem({
                            BeaconSelectableRow(items[index], selectedIndex == index,
                                leading = itemLeading?.let { render -> { render(index) } })
                        }) {
                            show = false
                            if (enabled && index != selectedIndex) onSelected(index)
                        }
                    }
                }
            }
            return
        }
        if (glassEnabled()) {
            top.yukonga.miuix.kmp.glass.GlassDropdownPreference(
                onSelectedIndexChange = onSelected, items = items, selectedIndex = selectedIndex, title = title,
                backdrop = LocalOverlayLayer.current, enabled = enabled, showValue = false,
                summary = items[selectedIndex],
                modifier = Modifier.fillMaxWidth().heightIn(min = if (insetRow) BeaconUiMetrics.NavigationMinHeight else BeaconUiMetrics.FieldMinHeight),
                startAction = icon?.let { image -> { androidx.compose.material3.Icon(image, null, Modifier.padding(end = BeaconUiMetrics.Gap16)) } },
                insideMargin = PaddingValues(horizontal = if (insetRow) BeaconUiMetrics.CardInset else 0.dp,
                    vertical = if (insetRow) BeaconUiMetrics.NavigationVerticalInset else BeaconUiMetrics.FieldVerticalInset),
            )
            return
        }
        val entry = top.yukonga.miuix.kmp.basic.DropdownEntry(items.mapIndexed { index, label ->
            top.yukonga.miuix.kmp.basic.DropdownItem(text = label, selected = index == selectedIndex,
                enabled = enabled, onClick = { if (enabled) onSelected(index) },
                icon = itemLeading?.let { render -> { _: Modifier -> render(index) } })
        })
        top.yukonga.miuix.kmp.preference.WindowDropdownPreference(
            entry = entry, title = title,
            modifier = Modifier.fillMaxWidth().then(if (insetRow) Modifier else Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(BeaconUiMetrics.ActionRadius))).heightIn(min = if (insetRow) BeaconUiMetrics.NavigationMinHeight else BeaconUiMetrics.FieldMinHeight).semantics(mergeDescendants = true) { if (!enabled) disabled() },
            summary = items.getOrElse(selectedIndex) { BeaconUnknownValue },
            enabled = enabled, showValue = false, maxHeight = 360.dp,
            startAction = icon?.let { image -> {
                androidx.compose.material3.Icon(image, null,
                    if (insetRow) Modifier.padding(end = BeaconUiMetrics.Gap16) else Modifier)
            } },
            insideMargin = PaddingValues(horizontal = if (insetRow) BeaconUiMetrics.CardInset else 0.dp,
                vertical = if (insetRow) BeaconUiMetrics.NavigationVerticalInset else BeaconUiMetrics.FieldVerticalInset),
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        if (cardRow) {
            androidx.compose.material3.ListItem(
                headlineContent = { BeaconText(title) },
                supportingContent = { BeaconText(items.getOrElse(selectedIndex) { BeaconUnknownValue }) },
                leadingContent = icon?.let { image -> { androidx.compose.material3.Icon(image, null) } },
                trailingContent = { androidx.compose.material3.Icon(BeaconIcons.Select, null) },
                modifier = Modifier.fillMaxWidth().heightIn(min = BeaconUiMetrics.NavigationMinHeight).alpha(if (enabled) 1f else .38f)
                    .clip(preferenceRowShape()).clickable(enabled = enabled) { expanded = true },
                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            )
        } else if (settingsRow) {
            SettingsRow(
                title,
                items.getOrElse(selectedIndex) { BeaconUnknownValue },
                icon ?: BeaconIcons.Settings,
                iconTint = MaterialTheme.colorScheme.onSurface,
                enabled = enabled,
                selection = true,
                onClick = { expanded = true },
            )
        } else
            Row(
                Modifier.fillMaxWidth()
                    .alpha(if (enabled) 1f else .38f)
                    .clip(preferenceRowShape())
                    .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button) { expanded = true }
                    .heightIn(min = BeaconUiMetrics.FieldMinHeight)
                    .padding(vertical = BeaconUiMetrics.FieldVerticalInset),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12),
            ) {
                if (icon != null) androidx.compose.material3.Icon(icon, null, Modifier.size(20.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap2)) {
                    BeaconFittedText(title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge)
                    BeaconFittedText(items.getOrElse(selectedIndex) { BeaconUnknownValue }, Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Icon(BeaconIcons.Select,
                    stringResource(R.string.ui_expand_options_action), Modifier.size(18.dp))
            }
        BeaconDropdownMenu(expanded && enabled, { expanded = false }) {
            items.forEachIndexed { index, label ->
                BeaconMenuRow(selected = index == selectedIndex, onClick = {
                    expanded = false
                    onSelected(index)
                }) {
                    BeaconSelectableRow(label, index == selectedIndex,
                        leading = itemLeading?.let { render -> { render(index) } })
                }
            }
        }
    }
}
